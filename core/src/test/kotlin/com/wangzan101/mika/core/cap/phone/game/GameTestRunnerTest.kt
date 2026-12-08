package com.wangzan101.mika.core.cap.phone.game

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GameTestRunnerTest {
    private fun check(id: String, expected: String) = GameCheck(id, GameCheckKind.Equals, GameSelector(name = "state"), expected = expected, timeoutMs = 0)
    private fun plan(reset: Boolean = false) = GameTestCase("test", "demo", "Finish level",
        steps = listOf(GameTestStep("play", "Play", GameTestAction.Replay, recording = "move")),
        reset = if (reset) listOf(GameTestStep("reset", "Reset", GameTestAction.Replay, recording = "reset")) else emptyList(),
        start = listOf(check("start", "start")), assertions = listOf(check("finish", "finish")), retryObservation = 0)
    private class Host(val scope: TestScope) : GameTestHost {
        var state = "start"; var valid = true; var missing = false; var opened = "ready"
        var failFirst = false; var plays = 0; var resets = 0; var action = GameTestActionResult("complete", 2)
        var duration = 0L; var onAction: (() -> Unit)? = null
        var visualCalls = 0; var passVisualAt = 1
        var missingStartNode = false; var recoveries = 0; var failRecovery = false
        val saved = mutableListOf<GameTestReport>(); val progress = mutableListOf<GameTestProgress>(); val actions = mutableListOf<String>()
        fun now() = 1000 + scope.testScheduler.currentTime
        override suspend fun open() = opened
        override suspend fun valid() = valid
        override suspend fun observe() = GameTestObservation("o", "demo", "com.example.game", 2, 3, now(),
            poco = if (missing) null else PocoSnapshot("available", now(), if (missingStartNode) emptyList() else listOf(GameNode("/state[0]", "state", buildJsonObject { put("text", state) })), true, true))
        override suspend fun visual(check: GameCheck, observation: GameTestObservation): GameCheckResult {
            check(claimGameTestModelCall()); visualCalls++; return GameCheckResult(check.id, if (visualCalls >= passVisualAt) GameTestOutcome.Passed else GameTestOutcome.Unverified,
                "visual", observation.id, source = "visual", modelCalls = 1)
        }
        override suspend fun perform(step: GameTestStep): GameTestActionResult {
            actions += step.recording.orEmpty(); onAction?.invoke(); delay(duration)
            if (step.action == GameTestAction.Adaptive) {
                check(claimGameTestModelCall()); recoveries++; missingStartNode = false
                return GameTestActionResult(if (failRecovery) "low_probability" else "complete", if (failRecovery) 0 else 2, modelCalls = 1)
            }
            if (step.id == "reset") { resets++; state = "start" }
            else { plays++; state = if (failFirst && plays == 1) "lose" else "finish" }
            return action
        }
        override suspend fun save(report: GameTestReport) { report.validate(); saved += report }
        override suspend fun checkpoint(progress: GameTestProgress) { progress.validate(); this.progress += progress }
    }
    private suspend fun runOptions(h: Host, c: GameTestCase, options: GameTestRunOptions) =
        GameTestRunner(h, h::now).run(c, 1, buildJsonObject { put("case", c.id) }, options)
    private fun recoveryPlan() = plan().let { c -> c.copy(steps = listOf(c.steps.single().copy(
        before = listOf(GameCheck("ready", GameCheckKind.Exists, GameSelector(name = "state"), timeoutMs = 0)),
        takeover = GameTakeover("Dismiss the known popup only", listOf("dismiss"))))) }
    @Test fun deterministicModeCompletesWithoutAnyModelCalls() = runTest {
        val h = Host(this); val r = runOptions(h, plan(), GameTestRunOptions(allowAi = false, maxModelCalls = 0))
        assertEquals(GameTestOutcome.Passed, r.outcome); assertEquals(0, r.modelCalls)
    }
    @Test fun deterministicModeRejectsVisualOrAdaptiveCasesBeforeOpeningOrInput() = runTest {
        for (c in listOf(plan().copy(start = listOf(GameCheck("visual", GameCheckKind.Visual, description = "Start"))),
            plan().copy(steps = listOf(GameTestStep("adapt", "Choose", GameTestAction.Adaptive, goal = "Goal", candidates = listOf("move")))))) {
            val h = Host(this); h.opened = "would_open"
            val r = runOptions(h, c, GameTestRunOptions(allowAi = false))
            assertEquals("ai_required", r.reason); assertTrue(h.actions.isEmpty()); assertEquals(0, h.visualCalls)
        }
    }
    @Test fun assertionPollingCannotExceedTotalModelBudget() = runTest {
        val h = Host(this); h.passVisualAt = 100
        val c = plan().copy(start = listOf(GameCheck("visual", GameCheckKind.Visual, description = "Start", timeoutMs = 15000)))
        val r = runOptions(h, c, GameTestRunOptions(maxModelCalls = 2))
        assertEquals(2, h.visualCalls); assertEquals(2, r.modelCalls); assertTrue(r.reason.contains("model_budget_exhausted"))
    }
    @Test fun explicitlyConfiguredMissingNodeCanUseOneBoundedTakeover() = runTest {
        val h = Host(this); h.onAction = { if (h.actions.size == 1) h.missingStartNode = false }
        // Start is verified before an unexpected popup removes the next step's node.
        h.state = "start"
        val c = recoveryPlan().copy(start = listOf(check("start", "start")))
        val wrapper = object : GameTestHost by h {
            override suspend fun observe(): GameTestObservation {
                val o = h.observe()
                if (h.actions.isEmpty() && !h.missingStartNode) h.missingStartNode = true
                return o
            }
        }
        val r = GameTestRunner(wrapper, h::now).run(c, 1, JsonObject(emptyMap()), GameTestRunOptions(maxModelCalls = 1))
        assertEquals(1, h.recoveries); assertEquals(GameTestOutcome.Passed, r.outcome)
        assertEquals(1, r.modelCalls); assertTrue(r.events.any { it.phase == "takeover" && it.recovered })
        assertTrue(r.events.any { it.phase == "precondition" && it.checks.any { c -> c.reason == "node_missing" } })
    }
    @Test fun deterministicExecutionNeverTakesOverAnUnexpectedState() = runTest {
        val h = Host(this)
        val wrapper = object : GameTestHost by h {
            var observed = 0
            override suspend fun observe(): GameTestObservation { observed++; return if (observed == 1) h.observe() else h.observe().copy(poco = h.observe().poco!!.copy(nodes = emptyList())) }
        }
        val r = GameTestRunner(wrapper, h::now).run(recoveryPlan(), 1, JsonObject(emptyMap()), GameTestRunOptions(allowAi = false))
        assertEquals(GameTestOutcome.Unverified, r.outcome); assertEquals(0, h.recoveries); assertTrue(h.actions.isEmpty())
    }
    @Test fun finalAssertionFailureCannotBeRewrittenByTakeover() = runTest {
        val h = Host(this); h.failFirst = true
        val r = runOptions(h, recoveryPlan(), GameTestRunOptions())
        assertEquals(GameTestOutcome.Failed, r.outcome); assertEquals(0, h.recoveries)
    }
    @Test fun failedTakeoverStopsWithoutRepeatingTheCandidateOrOriginalStep() = runTest {
        val h = Host(this); h.failRecovery = true
        val wrapper = object : GameTestHost by h {
            var observed = 0
            override suspend fun observe(): GameTestObservation { observed++; if (observed > 1 && h.recoveries == 0) h.missingStartNode = true; return h.observe() }
        }
        val r = GameTestRunner(wrapper, h::now).run(recoveryPlan(), 1, JsonObject(emptyMap()), GameTestRunOptions(maxModelCalls = 2))
        assertEquals(GameTestOutcome.Unverified, r.outcome); assertEquals(1, h.recoveries)
        assertEquals(0, h.plays); assertEquals(1, r.modelCalls); assertEquals(1, h.actions.size)
    }
    @Test fun missingOrUnboundObservationCannotAuthorizeTakeover() = runTest {
        val h = Host(this)
        val wrapper = object : GameTestHost by h {
            var observed = 0
            override suspend fun observe(): GameTestObservation { observed++; return h.observe().let {
                if (observed == 1) it else it.copy(poco = it.poco!!.copy(bound = false, status = "poco_unbound", nodes = emptyList())) }
            }
        }
        val r = GameTestRunner(wrapper, h::now).run(recoveryPlan(), 1, JsonObject(emptyMap()))
        assertEquals(GameTestOutcome.Unverified, r.outcome); assertEquals(0, h.recoveries); assertTrue(h.actions.isEmpty())
    }
    @Test fun missingResetNodeCannotTriggerGameRecovery() = runTest {
        val h = Host(this); h.missingStartNode = true
        val c = plan(true).copy(reset = listOf(recoveryPlan().steps.single().copy(id = "reset", before = listOf(
            GameCheck("resetNode", GameCheckKind.Exists, GameSelector(name = "state"), timeoutMs = 0)))))
        val r = runOptions(h, c, GameTestRunOptions())
        assertEquals(GameTestOutcome.Unverified, r.outcome); assertEquals(0, h.recoveries); assertTrue(h.actions.isEmpty())
    }
    @Test fun humanScopeMismatchStopsBeforeAnyTestInput() = runTest {
        val h = Host(this)
        val wrapper = object : GameTestHost by h { override suspend fun applicability(snapshot: JsonObject) = "stable_scope_mismatch" }
        val r = GameTestRunner(wrapper, h::now).run(plan(), 1, JsonObject(emptyMap()), GameTestRunOptions(allowAi = false, requireStable = true))
        assertEquals(GameTestOutcome.Unverified, r.outcome); assertEquals("stable_scope_mismatch", r.reason); assertTrue(h.actions.isEmpty())
    }
    @Test fun takeoverLimitIsSharedAcrossStepsInsteadOfResettingAfterRecovery() = runTest {
        val h = Host(this)
        val c = recoveryPlan().let { p -> p.copy(steps = p.steps + p.steps.single().copy(id = "next",
            before = listOf(GameCheck("nextReady", GameCheckKind.Exists, GameSelector(name = "state"), timeoutMs = 0)))) }
        val wrapper = object : GameTestHost by h {
            var observed = 0
            override suspend fun observe(): GameTestObservation {
                observed++
                if (observed > 1 && (h.recoveries == 0 || h.plays > 0)) h.missingStartNode = true
                return h.observe()
            }
        }
        val r = GameTestRunner(wrapper, h::now).run(c, 1, JsonObject(emptyMap()), GameTestRunOptions(maxModelCalls = 3, maxTakeovers = 1))
        assertEquals(1, h.recoveries); assertEquals(1, h.plays); assertEquals(1, r.modelCalls)
        assertEquals(GameTestOutcome.Unverified, r.outcome); assertTrue(r.events.any { it.status == "takeover_budget_exhausted" })
    }
    @Test fun partialTrajectoryAndUnconfirmedReleaseNeverStartAiRecovery() = runTest {
        for (input in listOf(GameTestActionResult("node_missing", 1), GameTestActionResult("node_missing", released = false))) {
            val h = Host(this); h.action = input
            val c = recoveryPlan().let { it.copy(steps = listOf(it.steps.single().copy(action = GameTestAction.Tap, recording = null, selector = GameSelector(name = "state")))) }
            val r = runOptions(h, c, GameTestRunOptions())
            assertEquals(0, h.recoveries); assertEquals(1, h.actions.size); assertNotEquals(GameTestOutcome.Passed, r.outcome)
        }
    }
    private suspend fun run(h: Host, c: GameTestCase = plan(), rounds: Int = 1) = GameTestRunner(h, h::now).run(c, rounds, buildJsonObject { put("case", c.id) })
    @Test fun passingRequiresIndependentFinalEvidenceAndKeepsProgress() = runTest {
        val h = Host(this); val r = run(h)
        assertEquals(GameTestOutcome.Passed, r.outcome); assertEquals(2, r.eventsSent)
        assertEquals("result", r.events.last().phase); assertEquals(1, h.saved.size)
        assertEquals(r.id, h.progress.last().runId); assertTrue(r.events.last().checks.single().stateEvidence != null)
    }
    @Test fun injectedInputsAloneNeverCountAsPassing() = runTest {
        val h = Host(this); h.onAction = { h.missing = true }
        val r = run(h); assertEquals(GameTestOutcome.Unverified, r.outcome); assertEquals(2, r.eventsSent)
    }
    @Test fun wrongStartingStateDoesNotRunInputsOrReportAGameBug() = runTest {
        val h = Host(this); h.state = "wrong"
        val r = run(h); assertEquals(GameTestOutcome.Unverified, r.outcome); assertTrue(h.actions.isEmpty())
        assertTrue(r.reason.startsWith("start:"))
    }
    @Test fun everyRepetitionResetsAndFirstFailureIsPreserved() = runTest {
        val h = Host(this); h.failFirst = true
        val r = run(h, plan(true), 2)
        assertEquals(2, h.resets); assertEquals(GameTestOutcome.Failed, r.outcome)
        assertEquals(listOf(GameTestOutcome.Failed, GameTestOutcome.Passed), r.rounds.map { it.outcome })
    }
    @Test fun repetitionWithoutVerifiedResetIsRejectedBeforeOpening() = runTest {
        val h = Host(this)
        try { run(h, rounds = 2); fail() } catch (_: IllegalArgumentException) {}
        assertTrue(h.actions.isEmpty()); assertTrue(h.saved.isEmpty())
    }
    @Test fun gameFailureChecksAreNotAppliedWhileResetting() = runTest {
        val h = Host(this)
        val r = run(h, plan(true).copy(failureChecks = listOf(check("failure", "start"))))
        assertEquals(GameTestOutcome.Passed, r.outcome)
        assertEquals(1, r.events.count { it.phase == "failure_check" })
    }
    @Test fun failedResetPostconditionStopsBeforeGameplay() = runTest {
        val h = Host(this)
        val c = plan(true).let { it.copy(reset = listOf(it.reset.single().copy(after = listOf(check("resetReady", "other"))))) }
        val r = run(h, c, 2)
        assertEquals(GameTestOutcome.Unverified, r.outcome); assertEquals(0, h.plays); assertEquals(1, h.resets)
    }
    @Test fun aPartialTrajectoryCannotUseFallbackOrRetry() = runTest {
        val h = Host(this); h.action = GameTestActionResult("layout_mismatch", 1)
        val c = plan().let { it.copy(steps = listOf(it.steps.single().copy(fallback = "alternative"))) }
        val r = run(h, c); assertEquals(GameTestOutcome.Error, r.outcome); assertEquals(listOf("move"), h.actions)
    }
    @Test fun fallbackOnlyRunsAfterZeroInputAndConfirmedRelease() = runTest {
        val h = Host(this); h.action = GameTestActionResult("layout_mismatch")
        h.onAction = { if (h.actions.size == 2) h.action = GameTestActionResult("complete", 2) }
        val c = plan().let { it.copy(steps = listOf(it.steps.single().copy(fallback = "alternative"))) }
        val r = run(h, c); assertEquals(GameTestOutcome.Passed, r.outcome)
        assertEquals(listOf("move", "alternative"), h.actions); assertEquals(1, r.events.count { it.recovered })
    }
    @Test fun unconfirmedReleaseStopsWithoutFallback() = runTest {
        val h = Host(this); h.action = GameTestActionResult("layout_mismatch", released = false)
        val c = plan().let { it.copy(steps = listOf(it.steps.single().copy(fallback = "alternative"))) }
        val r = run(h, c); assertEquals("release_unconfirmed", r.reason); assertEquals(1, h.actions.size)
    }
    @Test fun boundedObservationRetriesDoNotRepeatInputs() = runTest {
        val h = Host(this); h.missing = true
        val r = run(h, plan().copy(retryObservation = 2))
        assertEquals(GameTestOutcome.Unverified, r.outcome); assertEquals(2, r.events.count { it.phase == "observation_retry" }); assertTrue(h.actions.isEmpty())
    }
    @Test fun budgetExpiryIsInfrastructureErrorWithSavedReport() = runTest {
        val h = Host(this); h.duration = 2000
        val r = run(h, plan().copy(budgetMs = 1000))
        assertEquals(GameTestOutcome.Error, r.outcome); assertEquals("budget_exhausted", r.reason); assertEquals(1, h.saved.size)
    }
    @Test fun parentTimeoutPropagatesAndPersistsCancellation() = runTest {
        val h = Host(this); h.duration = 2000
        try { withTimeout(100) { run(h) }; fail() } catch (_: TimeoutCancellationException) {}
        assertEquals(GameTestOutcome.Cancelled, h.saved.single().outcome)
    }
    @Test fun manualCancellationPersistsWithoutResumingAnyInput() = runTest {
        val h = Host(this); h.duration = 2000
        val job = launch { run(h) }; runCurrent(); job.cancelAndJoin()
        assertEquals(GameTestOutcome.Cancelled, h.saved.single().outcome); assertEquals(1, h.actions.size)
    }
    @Test fun targetChangeAfterModelResponseCannotPass() = runTest {
        val h = Host(this); h.onAction = { h.valid = false }
        val r = run(h); assertEquals(GameTestOutcome.Error, r.outcome); assertEquals("target_changed", r.reason)
    }
    @Test fun pollingCountsAllAssertionModelCalls() = runTest {
        val h = Host(this); h.passVisualAt = 3
        val c = plan().copy(start = listOf(GameCheck("visualStart", GameCheckKind.Visual, description = "At start", timeoutMs = 1000)))
        val r = run(h, c); assertEquals(GameTestOutcome.Passed, r.outcome); assertEquals(3, r.modelCalls)
    }
    @Test fun metricsKeepUnverifiedErrorsAndManualDisagreementsVisible() = runTest {
        val h = Host(this); val r = run(h)
        val s = GameTestMetrics.summarize(listOf(r.copy(elapsedMs = 10, labelledOutcome = GameTestOutcome.Failed),
            r.copy(id = "r2", outcome = GameTestOutcome.Unverified, elapsedMs = 20), r.copy(id = "r3", outcome = GameTestOutcome.Error, elapsedMs = 100)))
        assertEquals(1, s.getValue("falsePasses").jsonPrimitive.int); assertEquals(1, s.getValue("unverified").jsonPrimitive.int)
        assertEquals(100, s.getValue("p95Ms").jsonPrimitive.int); assertEquals(20, s.getValue("p50Ms").jsonPrimitive.int)
        assertFalse(GameTestMetrics.summarize(emptyList()).getValue("comparable").jsonPrimitive.boolean)
    }
}
