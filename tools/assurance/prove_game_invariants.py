"""Explicit mathematical proof obligations, not a formal translation of Kotlin/Android.

Install requirements.txt into an isolated Python directory. Run with --out <directory>.
Each obligation writes replayable SMT-LIB plus a Z3 proof when UNSAT; unknown is a failure.
"""
import argparse
import hashlib
import json
from pathlib import Path
import z3


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--out', type=Path, required=True)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    z3.set_param(proof=True)
    obligations = []

    def solve(name, premises, negated_claim, expected='unsat', scope='mathematical model'):
        solver = z3.Solver()
        solver.set(timeout=10000)
        solver.add(*premises, negated_claim)
        smt = solver.to_smt2()
        smt_file = args.out/(name+'.smt2')
        smt_file.write_text(smt, encoding='utf-8', newline='\n')
        result = str(solver.check())
        record = dict(name=name, expected=expected, result=result, scope=scope,
                      smtSha256=hashlib.sha256(smt_file.read_bytes()).hexdigest())
        if result == 'unsat':
            proof = str(solver.proof())
            proof_file = args.out/(name+'.proof.txt')
            proof_file.write_text(proof, encoding='utf-8', newline='\n')
            record['proofSha256'] = hashlib.sha256(proof_file.read_bytes()).hexdigest()
        elif result == 'sat':
            record['counterexample'] = str(solver.model())
        else:
            record['reasonUnknown'] = solver.reason_unknown()
        # Replay the serialized obligation in a new solver; a printed proof is not the only evidence.
        replay = z3.Solver()
        replay.set(timeout=10000)
        replay.add(z3.parse_smt2_file(str(smt_file)))
        record['replayResult'] = str(replay.check())
        obligations.append(record)
        if result != expected or record['replayResult'] != expected:
            raise AssertionError(record)

    e, E, m, M = z3.Ints('prefix_error full_error prefix_mismatches full_mismatches')
    t = z3.Real('threshold')
    denominator = z3.RealVal(256*3*255)
    solve('pruning_never_rejects_a_matching_anchor',
          [0 <= e, e <= E, E <= 256*3*255, 0 <= m, m <= M, M <= 256,
           z3.RealVal('0.90') <= t, t <= 1],
          z3.And(z3.Or(1-e/denominator < t, (256-m)/z3.RealVal(256) < t),
                 1-E/denominator >= t, (256-M)/z3.RealVal(256) >= t),
          scope='Exact integer errors and rational scores; IEEE-754 boundary equivalence is tested separately.')

    b, s, x = z3.Reals('best second candidate')
    maximum = lambda a, c: z3.If(a > c, a, c)
    minimum = lambda a, c: z3.If(a < c, a, c)
    new_best = z3.If(x > b, x, b)
    new_second = z3.If(x > b, b, maximum(s, x))
    oracle_best = maximum(maximum(b, s), x)
    # Median of three is an independent order-statistic oracle for the second-highest score.
    oracle_second = b+s+x-minimum(minimum(b, s), x)-oracle_best
    solve('top_two_inductive_update_preserves_order_statistics', [-1 <= s, s <= b, b <= 1, 0 <= x, x <= 1],
          z3.Or(new_best != oracle_best, new_second != oracle_second),
          scope='One induction step for finite non-NaN scores; initial sentinels -1 are included.')

    n = z3.BitVec('first_rgb_pixel', 32)
    original = (z3.BitVecVal(1, 32)*31+n)*31+31
    colliding = (z3.BitVecVal(1, 32)*31+n+1)*31
    solve('java_array_hash_collision_family', [z3.ULE(n, 0xfffffe)], original != colliding,
          scope='Java signed-int hash arithmetic is modeled exactly as 32-bit modular bit-vectors.')
    solve('hash_equality_is_not_visual_equality', [n == 0], original == colliding, expected='sat',
          scope='Concrete unequal prefix arrays [0,31] and [1,0]; identical suffixes preserve the collision.')

    captured, issued, now, start = z3.Ints('captured issued now session_start')
    lease, budget = z3.Ints('lease budget')
    expiry = minimum(minimum(now+minimum(250, lease), captured+200), start+budget)
    solve('local_command_deadline_cannot_outlive_frame_or_budget',
          [0 <= captured, captured <= issued, issued <= now, 0 <= start, start <= now,
           now <= 2**63-1-60000, 250 <= lease, lease <= 3000, 1000 <= budget, budget <= 60000, expiry > now],
          z3.Or(expiry > captured+200, expiry > start+budget, expiry-now > 250),
          scope='Nonnegative monotonic clock with 60000ms Long headroom; platform clock and scheduling are assumptions.')

    report = dict(z3Version=z3.get_version_string(), mathematicalProofs=sum(o['result']=='unsat' for o in obligations),
                  confirmedCounterexamples=sum(o['result']=='sat' for o in obligations), obligations=obligations,
                  kotlinWholeProgramVerified=False, androidSchedulingVerified=False, allInvariantsVerified=False)
    (args.out/'proof-report.json').write_text(json.dumps(report, indent=2)+'\n', encoding='utf-8', newline='\n')
    print(json.dumps({k:v for k,v in report.items() if k!='obligations'}))


if __name__ == '__main__':
    main()
