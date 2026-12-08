package com.wangzan101.mika.core.cap.phone.game

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.util.UUID

data class GameTestActionResult(val status: String, val eventsSent: Int = 0, val released: Boolean = true,
                                val modelCalls: Int = 0)
interface GameTestHost {
    suspend fun open(): String
    suspend fun freeze(snapshot: JsonObject): JsonObject = snapshot
    suspend fun applicability(snapshot: JsonObject): String? = null
    suspend fun valid(): Boolean
    suspend fun observe(): GameTestObservation
    suspend fun visual(check: GameCheck, observation: GameTestObservation): GameCheckResult
    suspend fun perform(step: GameTestStep): GameTestActionResult
    suspend fun save(report: GameTestReport)
    suspend fun checkpoint(progress: GameTestProgress) {}
}

/** A persisted plan is authoritative. Models cannot alter assertions, variables or reset rules at runtime. */
class GameTestRunner(private val host: GameTestHost,
                     private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
                     private val pause: suspend (Long) -> Unit = { delay(it) }) {
    suspend fun run(case: GameTestCase, rounds: Int, snapshot: JsonObject,
                    options: GameTestRunOptions = GameTestRunOptions()): GameTestReport {
        case.validate(); require(rounds in 1..10 && (rounds == 1 || case.resetEachRound && case.reset.isNotEmpty())) { "repeat_requires_reset" }
        options.validate()
        val modelBudget = GameTestModelBudget(options)
        var takeovers = 0
        val start = clock(); val wall = System.currentTimeMillis(); val runId = UUID.randomUUID().toString()
        var frozen = snapshot; var configHash = testHash(snapshot.toString())
        val events = mutableListOf<GameTestEvent>(); val results = mutableListOf<GameTestRound>()
        var outcome = GameTestOutcome.Error; var reason = "execution_not_started"
        var currentRound = 1; var currentStep = "prepare"
        fun report() = GameTestReport(runId, case.id, case.profileId, wall,
            (clock() - start).coerceAtLeast(0), outcome, reason, rounds, results.toList(), events.toList(),
            configHash, frozen, modelCalls = maxOf(modelBudget.used, events.sumOf { it.modelCalls }), eventsSent = events.sumOf { it.eventsSent })
        suspend fun event(phase: String, status: String, checks: List<GameCheckResult> = emptyList(), input: GameTestActionResult? = null, elapsed: Long = 0, recovered: Boolean = false) {
            check(events.size < 2500) { "report_limit" }
            events += GameTestEvent(currentRound, currentStep, phase, clock() - start, status, checks,
                input?.eventsSent ?: 0, input?.modelCalls ?: checks.sumOf { it.modelCalls }, elapsed, recovered)
            host.checkpoint(GameTestProgress(runId, case.id, case.profileId, wall, currentRound, currentStep, phase, status,
                (clock() - start).coerceAtLeast(0), configHash))
        }
        suspend fun observation(): GameTestObservation {
            var last = host.observe()
            repeat(case.retryObservation) {
                if (last.frameStatus == "frame_available" || last.poco?.let { it.complete && it.bound && it.status == "available" } == true) return last
                if (!host.valid()) throw TestAbort(GameTestOutcome.Error, "target_changed")
                event("observation_retry", last.poco?.status ?: last.frameStatus)
                pause(150); last = host.observe()
            }
            return last
        }
        suspend fun checkOne(c: GameCheck, phase: String): GameCheckResult {
            val at = clock(); var result: GameCheckResult; var calls = 0
            do {
                currentCoroutineContext().ensureActive()
                if (!host.valid()) throw TestAbort(GameTestOutcome.Error, "target_changed")
                val observed = observation()
                if (c.kind == GameCheckKind.Visual && !modelBudget.available()) {
                    result = GameCheckResult(c.id, GameTestOutcome.Unverified, if (options.allowAi) "model_budget_exhausted" else "ai_disabled", source = "visual")
                    break
                }
                result = if (c.kind == GameCheckKind.Visual) host.visual(c, observed) else GameCheckEvaluator.evaluate(c, observed, clock())
                calls += result.modelCalls
                if (!host.valid()) throw TestAbort(GameTestOutcome.Error, "target_changed")
                if (result.outcome in setOf(GameTestOutcome.Passed, GameTestOutcome.Error)) break
                if (clock() - at >= c.timeoutMs) break
                pause(minOf(200L, (c.timeoutMs - (clock() - at)).coerceAtLeast(1)))
            } while (clock() - at <= c.timeoutMs)
            result = result.copy(modelCalls = calls)
            event(phase, result.reason, listOf(result), elapsed = clock() - at)
            return result
        }
        suspend fun checks(list: List<GameCheck>, phase: String, preparation: Boolean = false) {
            for (c in list) {
                val r = checkOne(c, phase)
                if (r.outcome != GameTestOutcome.Passed) throw TestAbort(
                    if (preparation && r.outcome == GameTestOutcome.Failed) GameTestOutcome.Unverified else r.outcome,
                    "$phase:${c.id}:${r.reason}")
            }
        }
        suspend fun takeOver(step: GameTestStep): Boolean {
            val recovery = step.takeover ?: return false
            if (!options.allowAi || takeovers >= options.maxTakeovers || !modelBudget.available()) {
                event("takeover_blocked", if (!options.allowAi) "ai_disabled" else if (takeovers >= options.maxTakeovers) "takeover_budget_exhausted" else "model_budget_exhausted")
                return false
            }
            // Refresh a complete bound tree before deciding; never recover missing capture or a failed assertion.
            val observed = observation()
            val state = observed.poco
            if (state?.complete != true || !state.bound || state.status != "available" || clock() - state.atMs !in 0..1500) return false
            if (!host.valid()) throw TestAbort(GameTestOutcome.Error, "target_changed")
            takeovers++
            val at = clock()
            val result = host.perform(GameTestStep("${step.id.take(65)}_takeover", recovery.goal,
                GameTestAction.Adaptive, goal = recovery.goal, candidates = recovery.candidates))
            event("takeover", result.status, input = result, elapsed = clock() - at, recovered = result.status == "complete" && result.released)
            if (!result.released) throw TestAbort(GameTestOutcome.Error, "release_unconfirmed")
            if (result.status != "complete") throw TestAbort(GameTestOutcome.Unverified, "takeover:${result.status}")
            return true
        }
        suspend fun execute(step: GameTestStep, resetting: Boolean = false) {
            currentStep = step.id
            var recovered = false
            try { checks(step.before, if (resetting) "reset_precondition" else "precondition", preparation = true) }
            catch (e: TestAbort) {
                val missing = events.lastOrNull()?.checks?.singleOrNull()
                val check = step.before.find { it.id == missing?.id }
                if (!resetting && check?.kind == GameCheckKind.Exists && missing?.reason == "node_missing" && takeOver(step)) {
                    recovered = true
                    checks(step.before, "precondition_after_takeover", preparation = true)
                } else throw e
            }
            if (!host.valid()) throw TestAbort(GameTestOutcome.Error, "target_changed")
            if (step.action != GameTestAction.Wait) {
                if (step.action == GameTestAction.Adaptive && !modelBudget.available()) throw TestAbort(GameTestOutcome.Unverified,
                    if (options.allowAi) "model_budget_exhausted" else "ai_disabled")
                val at = clock(); var input = host.perform(step)
                event("action", input.status, input = input, elapsed = clock() - at)
                // Fall back only before any input. A partially delivered trajectory is never replayed automatically.
                if (input.status in setOf("layout_mismatch", "recording_unavailable") && input.eventsSent == 0 && input.released && step.fallback != null) {
                    val fallback = step.copy(recording = step.fallback, fallback = null)
                    val fallbackAt = clock(); input = host.perform(fallback)
                    event("fallback", input.status, input = input, elapsed = clock() - fallbackAt, recovered = true)
                }
                if (!input.released) throw TestAbort(GameTestOutcome.Error, "release_unconfirmed")
                if (!resetting && !recovered && input.status == "node_missing" && input.eventsSent == 0 &&
                    input.released && step.action == GameTestAction.Tap && takeOver(step)) {
                    checks(step.before, "precondition_after_takeover", preparation = true)
                    if (!host.valid()) throw TestAbort(GameTestOutcome.Error, "target_changed")
                    val resumedAt = clock(); input = host.perform(step)
                    event("action_after_takeover", input.status, input = input, elapsed = clock() - resumedAt)
                    if (!input.released) throw TestAbort(GameTestOutcome.Error, "release_unconfirmed")
                }
                if (input.status != "complete") throw TestAbort(if (input.status in setOf("ambiguous_node", "poco_unbound", "stale_state", "frame_unavailable", "low_probability")) GameTestOutcome.Unverified else GameTestOutcome.Error, input.status)
            }
            checks(step.after, if (resetting) "reset_postcondition" else "postcondition", preparation = resetting)
            for (failure in if (resetting) emptyList() else case.failureChecks) {
                val r = checkOne(failure.copy(timeoutMs = 0), "failure_check")
                if (r.outcome == GameTestOutcome.Passed) throw TestAbort(GameTestOutcome.Failed, "failure_condition:${failure.id}")
                if (r.outcome == GameTestOutcome.Error) throw TestAbort(r.outcome, r.reason)
                if (r.outcome == GameTestOutcome.Unverified) throw TestAbort(r.outcome, "failure_check_unverified:${failure.id}")
            }
        }
        try {
            val completed = withContext(modelBudget) { withTimeoutOrNull(case.budgetMs.toLong()) {
                if (!options.allowAi && case.requiresAi()) throw TestAbort(GameTestOutcome.Unverified, "ai_required")
                val opened = host.open()
                if (opened == "ready") { frozen = host.freeze(snapshot); configHash = testHash(frozen.toString()) }
                event("prepare", opened)
                if (opened != "ready") throw TestAbort(GameTestOutcome.Error, opened)
                host.applicability(frozen)?.let { event("applicability", it); throw TestAbort(GameTestOutcome.Unverified, it) }
                repeat(rounds) { index ->
                    currentRound = index + 1
                    try {
                        if (case.resetEachRound && case.reset.isNotEmpty()) {
                            for (s in case.reset) execute(s, resetting = true)
                            event("reset", "complete")
                        }
                        currentStep = "start"; checks(case.start, "start", preparation = true)
                        for (s in case.steps) execute(s)
                        currentStep = "result"; checks(case.assertions, "result")
                        results += GameTestRound(currentRound, GameTestOutcome.Passed, "all_assertions_passed")
                    } catch (e: TestAbort) {
                        results += GameTestRound(currentRound, e.outcome, e.reason)
                        if (e.outcome != GameTestOutcome.Failed || !case.resetEachRound || case.reset.isEmpty()) throw e
                    }
                }
                outcome = if (results.any { it.outcome == GameTestOutcome.Failed }) GameTestOutcome.Failed else GameTestOutcome.Passed
                reason = results.firstOrNull { it.outcome != GameTestOutcome.Passed }?.reason ?: "all_rounds_passed"
                true
            } }
            if (completed == null) throw TestAbort(GameTestOutcome.Error, "budget_exhausted")
        } catch (e: TestAbort) { outcome = e.outcome; reason = e.reason }
        catch (e: CancellationException) {
            outcome = GameTestOutcome.Cancelled; reason = "cancelled"
            if (results.none { it.number == currentRound }) results += GameTestRound(currentRound, outcome, reason)
            withContext(NonCancellable) { host.save(report()) }
            throw e
        } catch (e: Exception) { outcome = GameTestOutcome.Error; reason = "execution_error:${e.javaClass.simpleName}" }
        if (results.none { it.number == currentRound }) results += GameTestRound(currentRound, outcome, reason)
        return report().also { host.save(it) }
    }
    private class TestAbort(val outcome: GameTestOutcome, val reason: String) : Exception(reason)
}

object GameTestMetrics {
    fun summarize(reports: List<GameTestReport>): JsonObject = buildJsonObject {
        put("samples", reports.size)
        put("passed", reports.count { it.outcome == GameTestOutcome.Passed })
        put("failed", reports.count { it.outcome == GameTestOutcome.Failed })
        put("unverified", reports.count { it.outcome == GameTestOutcome.Unverified })
        put("errors", reports.count { it.outcome == GameTestOutcome.Error })
        put("cancelled", reports.count { it.outcome == GameTestOutcome.Cancelled })
        put("roundOutcomes", JsonObject(GameTestOutcome.entries.associate { o -> o.name to JsonPrimitive(reports.sumOf { r -> r.rounds.count { it.outcome == o } }) }))
        put("passRate", if (reports.isEmpty()) JsonNull else JsonPrimitive(reports.count { it.outcome == GameTestOutcome.Passed }.toDouble() / reports.size))
        put("modelCalls", reports.sumOf { it.modelCalls })
        put("recoveries", reports.sumOf { r -> r.events.count { it.recovered || it.phase == "observation_retry" } })
        val times = reports.map { it.elapsedMs }.sorted()
        fun percentile(p: Double) = times.getOrNull((kotlin.math.ceil(times.size * p).toInt() - 1).coerceAtLeast(0)) ?: 0
        put("p50Ms", percentile(.5)); put("p95Ms", percentile(.95))
        val labelled = reports.filter { it.labelledOutcome in setOf(GameTestOutcome.Passed, GameTestOutcome.Failed) }
        put("labelledSamples", labelled.size)
        put("falsePasses", labelled.count { it.outcome == GameTestOutcome.Passed && it.labelledOutcome == GameTestOutcome.Failed })
        put("falseFailures", labelled.count { it.outcome == GameTestOutcome.Failed && it.labelledOutcome == GameTestOutcome.Passed })
        put("configHashes", JsonArray(reports.map { it.configHash }.distinct().map(::JsonPrimitive)))
        val baselines = reports.map { r ->
            val target = (r.snapshot["target"] as? JsonObject)?.let { JsonObject(it.filterKeys { k -> k !in setOf("displayId", "taskId") }) }
            val baseline = r.snapshot.filterKeys { it !in setOf("variant", "profile", "poco", "decision", "decisionRevision", "appVersion", "source", "knowledge", "target") }
            testHash(JsonObject(baseline + listOfNotNull(target?.let { "target" to it }).toMap()).toString())
        }.distinct()
        put("comparable", reports.isNotEmpty() && reports.map { it.caseId }.distinct().size == 1 && baselines.size == 1)
        put("comparisonBaseHashes", JsonArray(baselines.map(::JsonPrimitive)))
        put("note", "Small samples and differing device/game/config snapshots are not causal evidence; cancelled, unverified and infrastructure errors remain visible.")
    }
}
