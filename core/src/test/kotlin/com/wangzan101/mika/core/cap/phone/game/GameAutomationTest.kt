package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.decision.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress

class GameAutomationTest {
    private class Environment : GameEnvironment {
        var profile: GameProfile? = GameProfile("demo", "Demo", "com.example.game", useJev = true)
        var now = 1000L
        var valid = true
        var captures = 0
        var injected = 0
        var released = 0
        var oldFrame = false
        var inputStatus = "injected"
        var inputReleased = true
        var injectionDelay = 0L
        var sameImage = false
        override fun currentProfile(id: String) = profile?.takeIf { it.id == id }
        override suspend fun observe(profile: GameProfile): GameObservation {
            captures++
            return GameObservation(1920, 1080, if (oldFrame) now - 400 else now, byteArrayOf((if (sameImage) 1 else captures).toByte()))
        }
        override suspend fun valid(profile: GameProfile) = valid
        override suspend fun inject(profile: GameProfile, timeline: GameTimeline): GameInputResult {
            injected++; delay(injectionDelay); now += timeline.events.last().atMs
            return GameInputResult(inputStatus, timeline.events.size, released = inputReleased)
        }
        override fun release() { released++ }
    }
    private val adaptive = GameRequest("demo", "adaptive", goal = "Move right over the visible obstacle", steps = 2)
    private fun chooser(choice: String = "right_jump", probability: Double = 0.99, applicable: Double? = 0.99) =
        DecisionModel { _, _, _, _ -> DecisionChoice(choice, probability, applicable) }
    private suspend fun run(e: Environment, request: GameRequest = adaptive, model: DecisionModel? = chooser()) =
        GameAutomation(e, { model }, { e.now }).run(request)

    @Test fun configuredSkillsExecuteWithoutPerEventModelCalls() = runTest {
        val e = Environment()
        var decisions = 0
        val model = DecisionModel { state, _, candidates, applicability ->
            decisions++
            assertTrue(state is JsonArray); assertTrue("right_jump" in candidates)
            assertFalse(applicability.isNullOrBlank())
            DecisionChoice("right_jump", 0.99, 0.99)
        }
        val result = run(e, model = model)
        assertEquals("step_limit", result.status)
        assertEquals(2, decisions); assertEquals(2, e.injected)
        assertEquals(listOf(5, 5), result.steps.map { it.eventsSent })
        assertEquals(1, e.released)
    }

    @Test fun lowProbabilitiesInvalidChoiceAndUnavailableJevNeverInject() = runTest {
        val cases = listOf(
            chooser(probability = 0.6) to "low_probability",
            chooser(applicable = 0.6) to "low_applicability",
            chooser(probability = Double.NaN) to "low_probability",
            chooser("invented") to "invalid_decision",
            null to "jev_unavailable",
        )
        for ((model, status) in cases) {
            val e = Environment()
            assertEquals(status, run(e, model = model).status)
            assertEquals(0, e.injected); assertEquals(1, e.released)
        }
    }

    @Test fun terminalChoicesDoNotRunSkills() = runTest {
        for ((choice, status) in mapOf("done" to "goal_appears_done", "stop" to "decision_stopped", "observe" to "needs_observation")) {
            val e = Environment()
            assertEquals(status, run(e, model = chooser(choice, applicable = 0.0)).status)
            assertEquals(0, e.injected)
        }
    }

    @Test fun oldFrameLateDecisionAndChangedProfileNeverExecute() = runTest {
        val old = Environment().apply { oldFrame = true }
        assertEquals("stale_frame", run(old).status); assertEquals(0, old.injected)
        val late = Environment()
        assertEquals("stale_decision", run(late, model = DecisionModel { _, _, _, _ ->
            late.now += 2100; DecisionChoice("right", 1.0, 1.0)
        }).status)
        assertEquals(0, late.injected)
        val changed = Environment()
        assertEquals("target_changed", run(changed, model = DecisionModel { _, _, _, _ ->
            changed.profile = changed.profile!!.copy(revision = 2)
            DecisionChoice("right", 1.0, 1.0)
        }).status); assertEquals(0, changed.injected)
    }

    @Test fun decisionDeadlineAndProviderFailureStopWithoutFallback() = runTest {
        val e = Environment()
        assertEquals("decision_timeout", run(e, model = DecisionModel { _, _, _, _ ->
            delay(5000); DecisionChoice("right", 1.0, 1.0)
        }).status)
        assertEquals("decision_failed", run(e, model = DecisionModel { _, _, _, _ -> throw DecisionError.Network() }).status)
        assertEquals(0, e.injected)
    }

    @Test fun boundedRepetitionsAndBudget() = runTest {
        val e = Environment()
        val request = GameRequest("demo", skill = "right", repeats = 3, budgetMs = 6000)
        assertEquals("sequence_injected", run(e, request, null).status)
        assertEquals(3, e.injected)
        val budget = Environment()
        assertEquals("budget_exhausted", run(budget, request.copy(budgetMs = 2000), null).status)
        assertEquals(1, budget.injected)
        try { run(Environment(), request.copy(repeats = 11)); fail("Unbounded repeats accepted") } catch (_: IllegalArgumentException) {}
    }

    @Test fun parentCancellationRunsCleanupAndDoesNotBecomeSuccess() = runTest {
        val e = Environment().apply { injectionDelay = 100000 }
        val job = launch { run(e) }
        yield(); job.cancelAndJoin()
        assertTrue(job.isCancelled); assertEquals(1, e.released)
    }

    @Test fun inputFailureAndUnconfirmedReleaseStopNextSkill() = runTest {
        for (status in listOf("input_failed", "target_changed", "timing_overrun")) {
            val e = Environment().apply { inputStatus = status }
            assertEquals(status, run(e).status); assertEquals(1, e.injected)
        }
        val e = Environment().apply { inputReleased = false }
        assertEquals("release_failed", run(e).status); assertEquals(1, e.injected)
    }

    @Test fun unchangedFramesStopAdaptiveLoop() = runTest {
        val e = Environment().apply { sameImage = true }
        assertEquals("stalled", run(e, adaptive.copy(steps = 10)).status)
        assertEquals(3, e.injected)
    }

    @Test fun multimodalWireFormatUsesStateArrayAndBearerAuthentication() = runTest {
        MockWebServer().use { server ->
            // Windows may canonicalize the loopback hostname to a machine name. Keep this fixture
            // explicitly local, as required by the production client's cleartext endpoint policy.
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            server.enqueue(MockResponse().setBody("""{"answers":{"choice":{"type":"choice","choice":"right","probabilities":{"right":1.0}},"applicable":{"type":"noul","noul":1.0}}}"""))
            val profile = Environment().profile!!
            val state = GameAutomation.decisionState("synthetic goal", profile, GameObservation(1920, 1080, 1000, byteArrayOf(1, 2, 3)), null, 0)
            val client = SystemOneDecisionModel(server.url("/api/alpha/decisions").newBuilder().host("127.0.0.1").build().toString(),
                "mock-game-key", "typesafe/jev-1.13")
            assertEquals("right", client.choose(state, "Pick a skill", mapOf("right" to "Move right"), "Game is active").choice)
            val request = server.takeRequest()
            assertEquals("Bearer mock-game-key", request.getHeader("Authorization"))
            assertNull(request.getHeader("x-goog-api-key"))
            val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertFalse("input" in body)
            val parts = body.getValue("state").jsonArray
            assertTrue(parts[0].jsonPrimitive.isString)
            assertEquals("image_url", parts[1].jsonObject.getValue("type").jsonPrimitive.content)
            assertEquals("data:image/png;base64,AQID", parts[1].jsonObject.getValue("image_url").jsonObject.getValue("url").jsonPrimitive.content)
        }
    }
}
