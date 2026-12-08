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
        val saved = mutableListOf<GameTestReport>(); val progress = mutableListOf<GameTestProgress>(); val actions = mutableListOf<String>()
        fun now() = 1000 + scope.testScheduler.currentTime
        override suspend fun open() = opened
        override suspend fun valid() = valid
        override suspend fun observe() = GameTestObservation("o", "demo", "com.example.game", 2, 3, now(),
            poco = if (missing) null else PocoSnapshot("available", now(), listOf(GameNode("/state[0]", "state", buildJsonObject { put("text", state) })), true, true))
        override suspend fun visual(check: GameCheck, observation: GameTestObservation): GameCheckResult {
            visualCalls++; return GameCheckResult(check.id, if (visualCalls >= passVisualAt) GameTestOutcome.Passed else GameTestOutcome.Unverified,
                "visual", observation.id, source = "visual", modelCalls = 1)
        }
        override suspend fun perform(step: GameTestStep): GameTestActionResult {
            actions += step.recording.orEmpty(); onAction?.invoke(); delay(duration)
            if (step.id == "reset") { resets++; state = "start" }
            else { plays++; state = if (failFirst && plays == 1) "lose" else "finish" }
            return action
        }
        override suspend fun save(report: GameTestReport) { report.validate(); saved += report }
        override suspend fun checkpoint(progress: GameTestProgress) { progress.validate(); this.progress += progress }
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
