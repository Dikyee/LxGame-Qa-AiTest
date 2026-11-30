package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.decision.*
import com.wangzan101.mika.core.model.ModelError
import kotlinx.coroutines.*
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GameRealtimeAutomationTest {
    private class Environment(val scope: TestScope) : GameEnvironment {
        var profile: GameProfile? = GameProfile("demo", "Demo", "com.example.game", useJev = true, realtime = true,
            observationMs = 100, attack = GamePoint(750, 600))
        var valid = true
        var frozen = false
        var oldFrame = false
        var sameImage = false
        var portrait = false
        var noFrame = false
        var firstFrameAt = 0L
        var dropAfterCaptures: Int? = null
        var extraTime = 0L
        var captures = 0
        var opens = 0
        var closes = 0
        var releases = 0
        var releaseOk = true
        var nextStatus: String? = null
        var updateStatus = "control_queued"
        var until = Long.MAX_VALUE
        val commands = mutableListOf<GameControlCommand>()
        fun now() = 1000 + scope.testScheduler.currentTime + extraTime
        override fun currentProfile(id: String) = profile?.takeIf { it.id == id }
        override suspend fun valid(profile: GameProfile) = valid
        override suspend fun observe(profile: GameProfile): GameObservation? {
            captures++
            return if (noFrame || now() < firstFrameAt || dropAfterCaptures?.let { captures > it } == true) null else GameObservation(if (portrait) 1080 else 1920, if (portrait) 1920 else 1080,
                if (oldFrame) now() - 500 else if (frozen) 1000 else now(), byteArrayOf((if (sameImage) 1 else captures).toByte()))
        }
        override suspend fun inject(profile: GameProfile, timeline: GameTimeline): GameInputResult = error("Realtime used legacy timeline")
        override fun release() { releases++ }
        override suspend fun openControl(profile: GameProfile, spec: GameControlSpec): GameControlChannel {
            opens++; until = now() + profile.controlLeaseMs
            return object : GameControlChannel {
                override suspend fun update(command: GameControlCommand): GameInputResult {
                    delay(16)
                    if (updateStatus != "control_queued") return GameInputResult(updateStatus, released = false)
                    commands += command; until = command.expiresAtMs
                    return GameInputResult("control_queued", commands.size, released = false, sequence = command.sequence)
                }
                override suspend fun state() = GameInputResult(nextStatus ?: if (now() >= until) "control_expired" else "running",
                    commands.size, released = false, sequence = commands.lastOrNull()?.sequence ?: 0)
                override suspend fun close(): GameInputResult {
                    closes++; return GameInputResult("cancelled", commands.size, released = releaseOk, sequence = commands.lastOrNull()?.sequence ?: 0)
                }
            }
        }
    }
    private val request = GameRequest("demo", "realtime", goal = "Move right over visible obstacles", steps = 3)
    private fun model(block: suspend (JsonElement, Map<String, DecisionBatchQuestion>) -> Map<String, DecisionChoice>) = object : DecisionBatchModel {
        override suspend fun choose(state: JsonElement, instructions: String, options: Map<String, String>, applicability: String?) = error("Not a batch")
        override suspend fun chooseBatch(state: JsonElement, questions: Map<String, DecisionBatchQuestion>, applicability: String?): Map<String, DecisionChoice> {
            assertFalse(applicability.isNullOrBlank())
            return block(state, questions)
        }
    }
    private fun answers(questions: Map<String, DecisionBatchQuestion>, direction: String = "right", scene: String = "continue",
                        probability: Double = .99, applicable: Double = .99, jump: String = "no", attack: String = "no") =
        questions.mapValues { (id, _) -> DecisionChoice(when (id) {
            "scene" -> scene; "movement" -> direction; "jump" -> jump; else -> attack
        }, probability, applicable) }
    private suspend fun run(e: Environment, m: DecisionBatchModel? = model { _, q -> answers(q) }, req: GameRequest = request) =
        GameAutomation(e, { m }, e::now).run(req)

    @Test fun observesDuringInferenceAndChangesDirectionWithoutStartingAnotherController() = runTest {
        val e = Environment(this)
        var decisions = 0
        val m = model { state, q ->
            val metadata = Json.parseToJsonElement(state.jsonArray.first().jsonPrimitive.content).jsonObject
            val previousCaptures = e.captures
            delay(250)
            assertTrue(e.captures > previousCaptures)
            decisions++
            if (decisions > 1) {
                assertEquals(1, e.opens)
                assertEquals(e.commands.last().direction!!.name, metadata.getValue("currentDirection").jsonPrimitive.content)
            }
            answers(q, listOf("right", "left", "up")[decisions - 1], jump = if (decisions == 2) "yes" else "no")
        }
        val r = run(e, m)
        assertEquals("step_limit", r.status); assertEquals(1, e.opens); assertEquals(1, e.closes)
        assertEquals(listOf(GameDirection.right, GameDirection.left, GameDirection.up), e.commands.map { it.direction })
        assertTrue(e.commands[1].jump); assertEquals(3, r.decisions!!.accepted); assertTrue(r.control!!.released)
        assertEquals(1, e.releases)
    }

    @Test fun onlyOneDecisionRequestInFlightAndEachUsesANewerFrame() = runTest {
        val e = Environment(this); var active = 0; var peak = 0
        val frames = mutableListOf<Long>()
        run(e, model { state, q ->
            active++; peak = maxOf(peak, active)
            frames += Json.parseToJsonElement(state.jsonArray[0].jsonPrimitive.content).jsonObject.getValue("capturedAtMs").jsonPrimitive.long
            delay(220); active--; answers(q)
        })
        assertEquals(1, peak); assertTrue(frames.zipWithNext().all { (a, b) -> b > a })
    }

    @Test fun helperLeaseExpiryCancelsSlowInferenceAndReleasesTouches() = runTest {
        val e = Environment(this); e.profile = e.profile!!.copy(controlLeaseMs = 300)
        var call = 0; var cancelled = false
        val r = run(e, model { _, q ->
            call++
            if (call > 1) try { delay(1800) } finally { cancelled = true }
            answers(q)
        })
        assertEquals("control_expired", r.status); assertTrue(cancelled)
        assertEquals(1, e.commands.size); assertEquals(1, e.closes)
    }

    @Test fun targetChangeDuringInferenceStopsBeforeAnotherUpdate() = runTest {
        val e = Environment(this); var call = 0
        val r = run(e, model { _, q ->
            call++
            if (call == 2) { e.valid = false; delay(1000) }
            answers(q)
        })
        assertEquals("target_changed", r.status); assertEquals(1, e.commands.size); assertEquals(1, e.closes)
    }

    @Test fun profileEditDuringInferenceRejectsTheResponse() = runTest {
        val e = Environment(this)
        val r = run(e, model { _, q -> e.profile = e.profile!!.copy(revision = 2); answers(q) })
        assertEquals("target_changed", r.status); assertEquals(0, e.opens)
    }

    @Test fun staleMissingAndWrongOrientationFramesCannotStartControl() = runTest {
        for ((kind, status) in mapOf("old" to "stale_frame", "missing" to "frame_unavailable", "portrait" to "orientation_mismatch")) {
            val e = Environment(this).apply { oldFrame = kind == "old"; noFrame = kind == "missing"; portrait = kind == "portrait" }
            assertEquals(status, run(e).status); assertEquals(0, e.opens)
        }
    }

    @Test fun frozenProducerTimestampIsDetectedWhileModelWaits() = runTest {
        val e = Environment(this).apply { frozen = true }
        val r = run(e, model { _, q -> delay(1000); answers(q) })
        assertEquals("stale_frame", r.status); assertEquals(0, e.opens)
    }

    @Test fun lateResponseAndTimeoutDoNotFallBackToMovement() = runTest {
        val e = Environment(this)
        assertEquals("stale_decision", run(e, model { _, q -> e.extraTime += 2100; answers(q) }).status)
        assertEquals(0, e.opens)
        val timeout = Environment(this)
        val r = run(timeout, model { _, q -> delay(5000); answers(q) })
        assertEquals("decision_timeout", r.status); assertEquals(1, r.decisions!!.timedOut); assertEquals(0, timeout.opens)
    }

    @Test fun lowConfidenceInvalidAndTerminalAnswersDoNotInject() = runTest {
        val cases = listOf(
            model { _, q -> answers(q, probability = .6) } to "low_probability",
            model { _, q -> answers(q, applicable = .6) } to "low_applicability",
            model { _, q -> answers(q, direction = "teleport") } to "invalid_decision",
            model { _, q -> answers(q, scene = "done", applicable = .1) } to "goal_appears_done",
            model { _, q -> answers(q, scene = "stop") } to "decision_stopped",
            model { _, q -> answers(q, scene = "observe") } to "needs_observation",
        )
        for ((m, status) in cases) { val e = Environment(this); assertEquals(status, run(e, m).status); assertEquals(0, e.opens) }
    }

    @Test fun providerFailureReportsStatusWithoutResponseOrCredentials() = runTest {
        val e = Environment(this)
        val r = run(e, model { _, _ -> throw DecisionError.Http(400) })
        assertEquals("decision_failed", r.status); assertEquals(400, r.decisions!!.providerHttpStatus)
        assertFalse(r.json().toString().contains(request.goal!!)); assertEquals(0, e.opens)
    }

    @Test fun authFailureIsReportedWithoutInventingAnHttpStatus() = runTest {
        val e = Environment(this)
        val r = run(e, model { _, _ -> throw ModelError.Auth() })
        assertEquals("decision_auth_failed", r.status)
        assertNull(r.decisions!!.providerHttpStatus); assertEquals(1, r.decisions.samples)
        assertEquals(0, e.opens)
    }

    @Test fun probeMeasuresLatencyAndNeverStartsInputEvenWithMoveAndJumpAnswers() = runTest {
        val e = Environment(this); e.profile = e.profile!!.copy(realtime = false)
        var call = 0
        val r = run(e, model { _, q -> delay(listOf(200L, 400L, 600L)[call++]); answers(q, jump = "yes", attack = "yes") }, request.copy(mode = "probe"))
        assertEquals("probe_complete", r.status); assertEquals(0, e.opens); assertTrue(e.commands.isEmpty())
        assertEquals(3, r.decisions!!.samples); assertEquals(0, r.decisions.accepted)
        assertEquals(400L, r.decisions.latencyP50Ms); assertEquals(600L, r.decisions.latencyP95Ms)
        assertNull(r.control); assertTrue(r.steps.all { it.eventsSent == 0 && it.released })
        assertFalse(r.json().getValue("gameplayVerified").jsonPrimitive.boolean)
    }

    @Test fun noJevAndDisabledRealtimeFailBeforeObserving() = runTest {
        val e = Environment(this)
        assertEquals("jev_unavailable", run(e, null).status)
        e.profile = e.profile!!.copy(realtime = false)
        assertEquals("realtime_disabled", run(e).status); assertEquals(0, e.captures)
    }
    @Test fun slowFirstFrameIsRetriedBeforeAnyInputOrDecisionRequest() = runTest {
        val e = Environment(this).apply { firstFrameAt = 3000 }
        val r = run(e, model { _, q -> assertTrue(e.now() >= 3000); answers(q) }, request.copy(mode = "probe", steps = 1))
        assertEquals("probe_complete", r.status); assertEquals(0, e.opens)
        assertTrue(r.observation!!.missing >= 15); assertTrue(r.observation.firstFrameWaitMs >= 2000)
        assertEquals(1, r.decisions!!.samples)
    }
    @Test fun permanentlyMissingFramesHaveABoundedDiagnosticAndNeverCallJev() = runTest {
        val e = Environment(this).apply { noFrame = true }
        val r = run(e, model { _, _ -> error("Missing frames reached Jev") })
        assertEquals("frame_unavailable", r.status); assertEquals(0, e.opens); assertEquals(0, r.decisions!!.samples)
        assertTrue(r.observation!!.missing > 1); assertTrue(r.elapsedMs in 4900..5100)
        assertEquals("first_frame", r.observation.stage)
    }
    @Test fun captureDropDuringMovementDoesNotExtendTheHelperLease() = runTest {
        val e = Environment(this).apply { profile = profile!!.copy(controlLeaseMs = 300); dropAfterCaptures = 1 }
        val r = run(e)
        assertEquals("control_expired", r.status); assertEquals(1, e.commands.size); assertEquals(1, e.closes)
        assertTrue(r.control!!.released); assertTrue(r.observation!!.missing > 0)
    }

    @Test fun parentCancellationWaitsForControlCleanup() = runTest {
        val e = Environment(this); var call = 0
        val first = CompletableDeferred<Unit>()
        val job = launch { run(e, model { _, q ->
            if (++call == 2) { first.complete(Unit); delay(5000) }; answers(q)
        }) }
        first.await(); job.cancelAndJoin()
        assertTrue(job.isCancelled); assertEquals(1, e.closes); assertEquals(1, e.releases)
    }

    @Test fun unconfirmedReleaseAndRejectedCommandAreNotReportedAsSuccess() = runTest {
        val e = Environment(this).apply { releaseOk = false }
        val r = run(e)
        assertEquals("release_unconfirmed", r.status); assertFalse(r.json().getValue("ok").jsonPrimitive.boolean)
        val rejected = Environment(this).apply { updateStatus = "stale_command" }
        assertEquals("stale_command", run(rejected).status); assertTrue(rejected.commands.isEmpty()); assertEquals(1, rejected.closes)
    }

    @Test fun totalBudgetCancelsInferenceAndReleasesTheActiveController() = runTest {
        val e = Environment(this); var call = 0
        val r = run(e, model { _, q -> if (++call > 1) delay(1500); answers(q) }, request.copy(budgetMs = 1100))
        assertEquals("budget_exhausted", r.status); assertEquals(1, e.closes)
    }

    @Test fun finalDecisionRunsWithinItsLeaseEvenWhenOnlyOneRequestIsAllowed() = runTest {
        val e = Environment(this)
        val r = run(e, req = request.copy(steps = 1))
        assertEquals("step_limit", r.status)
        assertEquals(1, e.commands.size)
        assertTrue(e.now() >= e.commands.single().expiresAtMs)
        assertTrue(r.control!!.released)
    }
}
