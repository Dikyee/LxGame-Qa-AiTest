package com.wangzan101.mika.core.cap.phone.game

import kotlinx.coroutines.*
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import com.wangzan101.mika.core.decision.*
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GameLocalRealtimeTest {
    private val pixels = GamePixels(128, 64, IntArray(128 * 64) { i ->
        val v = if ((i % 128 / 8 + i / 128 / 8) % 2 == 0) 40 else 220
        v * 0x010101
    })
    private val other = GamePixels(128, 64, IntArray(128 * 64) { 0xff0000 })
    private fun anchor(p: GamePixels = pixels) = GameVisualAnchor(0, 0, 999, 999,
        GameVisualAnchor.sample(p, 0, 0, 999, 999))
    private fun skill(id: String = "right") = GameLocalSkill(id, "Walk right", "Move right", 1920, 1080,
        anchor(), direction = GameDirection.right, confirmed = true)
    private fun profile(skills: List<GameLocalSkill> = listOf(skill())) = GameProfile("demo", "Demo", "com.example.game",
        realtime = true, localRealtime = true, localSkills = skills, observationMs = 50)
    private fun frame(at: Long, p: GamePixels = pixels, width: Int = 1920) = GameObservation(width, 1080, at,
        byteArrayOf(), p, at, at + 2, encoder = { error("Local path encoded PNG") })

    @Test fun confirmationGoalGeometryAndIndependentFreshFramesGateLocalControl() {
        profile().validate()
        val policy = GameLocalPolicy(profile(), "Move right")
        assertNull(policy.match(frame(1000)))
        assertNull(policy.match(frame(1000))) // Same producer frame is not a second observation.
        assertEquals("right", policy.match(frame(1050))!!.skill.id)
        assertNull(GameLocalPolicy(profile(), "Move left").match(frame(1000)))
        assertNull(GameLocalPolicy(profile(listOf(skill().copy(confirmed = false))), "Move right").match(frame(1000)))
        assertNull(policy.match(frame(1100, width = 1600)))
        assertNull(policy.match(frame(1150))) // Mismatch resets stability.
        assertNotNull(policy.match(frame(1200)))
    }

    @Test fun similarAmbiguousRulesAndFlatAnchorsCannotChooseAnAction() {
        val p = GameLocalPolicy(profile(listOf(skill(), skill("other").copy(direction = GameDirection.left))), "Move right")
        assertNull(p.match(frame(1000))); assertNull(p.match(frame(1050)))
        assertTrue(runCatching { anchor(other).validate() }.isFailure)
        assertTrue(runCatching { skill().copy(joystick = GameAxis(1.0, 1.0)).validate(profile()) }.isFailure)
        assertTrue(runCatching { skill().copy(camera = GameAxis(.5, 0.0)).validate(profile()) }.isFailure)
    }

    private inner class Environment(val scope: TestScope) : GameEnvironment {
        var p = profile()
        var valid = true
        var switchAt = Long.MAX_VALUE
        var freezeAt = Long.MAX_VALUE
        var recoverAt = Long.MAX_VALUE
        var replacement = other
        var maxFrameAt = -1L
        var opens = 0; var closes = 0; var ended = 0
        var until = Long.MAX_VALUE
        val commands = mutableListOf<GameControlCommand>()
        fun now() = 1000 + scope.testScheduler.currentTime
        override fun currentProfile(id: String) = p.takeIf { it.id == id }
        override suspend fun valid(profile: GameProfile) = valid
        override suspend fun observe(profile: GameProfile): GameObservation {
            val at = if (now() >= freezeAt) freezeAt else now()
            maxFrameAt = maxOf(maxFrameAt, at)
            val current = if (now() >= switchAt && now() < recoverAt) replacement else pixels
            return if (p.localCloudFallback) GameObservation(1920, 1080, at, byteArrayOf(1), current, at, at + 2)
                else frame(at, current)
        }
        override suspend fun inject(profile: GameProfile, timeline: GameTimeline): GameInputResult = error("legacy injection")
        override fun release() {}
        override fun endRealtime() { ended++ }
        override suspend fun openControl(profile: GameProfile, spec: GameControlSpec): GameControlChannel {
            opens++; until = now() + profile.controlLeaseMs
            return object : GameControlChannel {
                override suspend fun state() = GameInputResult(if (now() < until) "running" else "control_expired", released = false)
                override suspend fun update(command: GameControlCommand): GameInputResult {
                    delay(2); commands += command; until = command.expiresAtMs
                    return GameInputResult("control_queued", released = false, sequence = command.sequence,
                        queuedAtMs = now() - 2, consumedAtMs = now(), inputAtMs = now())
                }
                override suspend fun close(): GameInputResult { closes++; return GameInputResult("cancelled", released = true) }
            }
        }
    }
    private val request = GameRequest("demo", "realtime", goal = "Move right", budgetMs = 2500)

    @Test fun familiarRunMakesZeroModelCallsUsesFreshFramesAndClosesOneController() = runTest {
        val e = Environment(this)
        val result = GameAutomation(e, { error("Familiar scene invoked cloud") }, e::now).run(request)
        assertEquals("budget_exhausted", result.status)
        assertEquals(1, e.opens); assertEquals(1, e.closes); assertEquals(1, e.ended)
        assertTrue(e.commands.size > 20)
        assertTrue(e.commands.zipWithNext().all { (a, b) -> b.capturedAtMs > a.capturedAtMs && b.sequence > a.sequence })
        assertTrue(e.commands.all { it.expiresAtMs - it.capturedAtMs <= 200 })
        assertEquals(0, result.performance!!.cloudRequests)
        assertNotNull(result.performance!!.captureToInputP95Ms)
        assertNull(result.performance!!.captureToFeedbackP95Ms)
        assertFalse(result.json().getValue("gameplayVerified").toString().toBoolean())
    }

    @Test fun unknownSceneImmediatelyReleasesAndCannotRenewFromOldLocalMemory() = runTest {
        val e = Environment(this).apply { switchAt = 1400 }
        val result = GameAutomation(e, { error("Fallback default must stay disabled") }, e::now).run(request)
        assertEquals("local_scene_unmatched", result.status)
        assertEquals(1, e.closes)
        assertTrue(e.commands.isNotEmpty()); assertTrue(e.commands.all { it.capturedAtMs < e.switchAt })
    }

    @Test fun noMatchingGoalNeverOpensControlAndDurationCannotBeResetByNewFrames() = runTest {
        val e = Environment(this)
        val result = GameAutomation(e, { null }, e::now).run(request.copy(goal = "different goal"))
        assertEquals("local_skill_unavailable", result.status); assertEquals(0, e.opens)
        val limited = Environment(this).apply { p = p.copy(localSkills = listOf(skill().copy(maxRunMs = 1000))) }
        val r = GameAutomation(limited, { null }, limited::now).run(request)
        assertEquals("local_skill_limit", r.status); assertEquals(1, limited.closes)
    }

    @Test fun frozenFrameStopsAndReleasesWithoutCloudHeartbeat() = runTest {
        val e = Environment(this).apply { freezeAt = 1300 }
        val r = GameAutomation(e, { null }, e::now).run(request)
        assertEquals("stale_frame", r.status); assertEquals(1, e.closes)
        assertTrue(e.commands.all { it.capturedAtMs <= e.freezeAt })
    }

    @Test fun freshButUnchangingGameplayStillStopsInsteadOfHoldingAgainstAStall() = runTest {
        val e = Environment(this)
        val r = GameAutomation(e, { null }, e::now).run(request.copy(budgetMs = 5000))
        assertEquals("stalled", r.status); assertEquals(1, e.closes)
        assertTrue(r.control!!.released)
    }

    @Test fun independentFeedbackNeedsANewPostInputFrameAndDoesNotPassTheTask() = runTest {
        val after = GamePixels(128, 64, pixels.rgb.map { 0xffffff xor it }.toIntArray())
        val e = Environment(this).apply {
            p = p.copy(localSkills = listOf(skill().copy(feedback = anchor(after))))
            switchAt = 1400; replacement = after
        }
        val r = GameAutomation(e, { null }, e::now).run(request)
        assertEquals("local_scene_unmatched", r.status)
        assertTrue(r.performance!!.feedbackSamples > 0)
        assertTrue(r.performance!!.samples.filter { it.feedbackAtMs != null }.all { it.feedbackAtMs!! > it.inputAtMs!! })
        assertNotNull(r.performance!!.captureToFeedbackP95Ms)
        assertFalse(r.performance!!.taskCompletionVerified)
    }

    private fun cloud(block: suspend (Map<String, DecisionBatchQuestion>) -> Map<String, DecisionChoice>) = object : DecisionBatchModel {
        override suspend fun choose(state: JsonElement, instructions: String, options: Map<String, String>, applicability: String?) = error("batch required")
        override suspend fun chooseBatch(state: JsonElement, questions: Map<String, DecisionBatchQuestion>, applicability: String?) = block(questions)
    }
    private fun answers(q: Map<String, DecisionBatchQuestion>) = q.mapValues { (key, _) ->
        DecisionChoice(when (key) { "scene" -> "continue"; "movement" -> "right"; else -> "no" }, .99, .99)
    }

    @Test fun lateCloudResponseIsDiscardedWithoutRestampingItsSourceFrame() = runTest {
        val e = Environment(this).apply { p = p.copy(useJev = true, localCloudFallback = true); switchAt = 0 }
        var calls = 0
        val m = cloud { q -> calls++; val before = e.maxFrameAt; delay(400); assertTrue(e.maxFrameAt > before); answers(q) }
        val r = GameAutomation(e, { m }, e::now).run(request)
        assertEquals("stale_decision", r.status); assertEquals(1, calls); assertEquals(0, e.opens)
        assertTrue(e.commands.isEmpty()); assertEquals(1, r.performance!!.discarded)
        assertTrue(r.performance!!.samples.any { it.outcome == "stale_decision" })
    }

    @Test fun aFreshLocalMatchCancelsSlowInferenceAndResumesWithoutWaitingForItsAnswer() = runTest {
        val e = Environment(this).apply { p = p.copy(useJev = true, localCloudFallback = true); switchAt = 0; recoverAt = 1500 }
        var calls = 0; var cancelled = false
        val m = cloud { q -> calls++; try { delay(1500); answers(q) } finally { cancelled = true } }
        val r = GameAutomation(e, { m }, e::now).run(request)
        assertEquals("budget_exhausted", r.status); assertEquals(1, calls); assertTrue(cancelled)
        assertTrue(e.commands.isNotEmpty()); assertTrue(e.commands.first().issuedAtMs < 2000)
        assertEquals(1, e.opens); assertEquals(1, e.closes); assertEquals(1, r.performance!!.discarded)
        assertTrue(r.performance!!.samples.first { it.source == "local" }.stimulusCapturedAtMs != null)
    }

    @Test fun missingInputAndFeedbackEvidenceIsNullAndCannotCountAsZeroLatency() {
        val trace = GamePerformanceTrace("session")
        trace.add(GameActionTiming(1, 1, "local", profileRevision = 1, capturedAtMs = 1000, readyAtMs = 1005,
            decisionStartedAtMs = 1005, decisionEndedAtMs = 1010, outcome = "stale_command"))
        assertNull(trace.report().captureToInputP95Ms); assertNull(trace.report().captureToFeedbackP95Ms)
        trace.add(GameActionTiming(2, 2, "local", profileRevision = 1, capturedAtMs = 1050, readyAtMs = 1055,
            decisionStartedAtMs = 1055, decisionEndedAtMs = 1060, inputAtMs = 1070, outcome = "control_queued"))
        trace.feedback(2, 1060); assertEquals(0, trace.report().feedbackSamples)
        trace.feedback(2, 1150); assertEquals(1, trace.report().feedbackSamples)
        assertEquals(100L, trace.report().captureToFeedbackP95Ms)
        assertEquals(1, trace.report().inputSamples)
    }
}
