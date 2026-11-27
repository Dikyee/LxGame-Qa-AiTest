package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.run.*
import com.wangzan101.mika.core.tool.FakeScreen
import com.wangzan101.mika.core.tool.execute
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class GameToolsTest {
    private class Port : GamePort {
        var on = true
        var request: GameRequest? = null
        var stops = 0
        var allowReplay = true
        var replayed: Triple<String, String, Int>? = null
        override fun enabled() = on
        override fun profiles() = listOf(GameProfile("demo", "Demo", "com.example.game"))
        override suspend fun run(request: GameRequest): GameRunResult {
            this.request = request
            return GameRunResult("sequence_injected", request.profileId)
        }
        override fun stop() { stops++ }
        override fun recordings(profileId: String) = listOf(GameRecording("recorded", "demo", "Recorded jump", "com.example.game", 2000, 1000, 1, 1,
            GameTimeline(listOf(GameEvent(0, GameTouch.Down, 0, GamePoint(100, 100)), GameEvent(15000, GameTouch.Up, 0, GamePoint(100, 100)))), "Starting platform"))
        override fun replayAllowed(profileId: String) = allowReplay
        override suspend fun replay(profileId: String, recordingId: String, repeats: Int): GameInputResult {
            replayed = Triple(profileId, recordingId, repeats)
            return GameInputResult("replay_complete", 2 * repeats)
        }
    }
    private val spec = RunSpec(RunId("test"), "Game test", "thread")
    @Test fun toolsOnlyOfferedOnEnabledMainUiTasks() {
        for (run in listOf(spec.copy(readOnly = true), spec.copy(parent = RunId("parent")),
            spec.copy(provenance = RunProvenance(origin = RunOrigin.Trigger)))) {
            assertFalse(toolDispatcher(FakeScreen(), game = Port(), runSpec = run).definitions().any { it.name.startsWith("phone_game_") })
        }
        assertFalse(toolDispatcher(FakeScreen(), game = Port().apply { on = false }, runSpec = spec).definitions().any { it.name.startsWith("phone_game_") })
        assertFalse(toolDispatcher(FakeScreen(), runSpec = spec).definitions().any { it.name.startsWith("phone_game_") })
        assertTrue(toolDispatcher(FakeScreen(), game = Port(), runSpec = spec).offeredNow().any { it.name == "phone_game_profiles" })
    }

    @Test fun movementArgumentsReachPortWithIndependentButtonTiming() = runTest {
        val port = Port()
        val d = toolDispatcher(FakeScreen(), game = port, runSpec = spec)
        val result = d.execute(Part.ToolCall("move", "phone_game_run",
            """{"profile":"demo","mode":"move","direction":"right","durationMs":3000,"jumpAtMs":400}""")).content
        assertEquals(GameDirection.right, port.request!!.direction)
        assertEquals(3000, port.request!!.durationMs); assertEquals(400, port.request!!.jumpAtMs)
        assertTrue(result.getValue("ok").jsonPrimitive.boolean)
        assertFalse(result.getValue("gameplayVerified").jsonPrimitive.boolean)
        assertEquals("sequence_injected", result.getValue("status").jsonPrimitive.content)
    }

    @Test fun writeAndStopCannotBypassActionEntryAsReadCalls() = runTest {
        val port = Port()
        val d = toolDispatcher(FakeScreen(), game = port, runSpec = spec)
        for (tool in listOf("phone_game_run", "phone_game_stop", "phone_game_replay")) {
            assertEquals("not_a_read", d.executeRead(Part.ToolCall(tool, tool, "{}")).content.getValue("error").jsonPrimitive.content)
        }
        assertNull(port.request); assertEquals(0, port.stops)
        d.execute(Part.ToolCall("stop", "phone_game_stop", "{}"))
        assertEquals(1, port.stops)
    }

    @Test fun conflictingModeArgumentsRejectedBeforePortCall() = runTest {
        val port = Port()
        val d = toolDispatcher(FakeScreen(), game = port, runSpec = spec)
        val result = d.execute(Part.ToolCall("bad", "phone_game_run",
            """{"profile":"demo","mode":"adaptive","goal":"Go right","skill":"right"}""")).content
        assertFalse(result.getValue("ok").jsonPrimitive.boolean)
        assertNull(port.request)
    }

    @Test fun realtimeAndProbeModesReachPortWithBoundedGoalAndRequests() = runTest {
        for (mode in listOf("realtime", "probe")) {
            val port = Port()
            val dispatcher = toolDispatcher(FakeScreen(), game = port, runSpec = spec)
            dispatcher.execute(Part.ToolCall(mode, "phone_game_run",
                """{"profile":"demo","mode":"$mode","goal":"Go right","steps":10,"budgetMs":15000}"""))
            assertEquals(mode, port.request!!.mode); assertEquals(10, port.request!!.steps)
        }
    }

    @Test fun catalogIncludesStoredActionNamesAndStartingState() = runTest {
        val dispatcher = toolDispatcher(FakeScreen(), game = Port(), runSpec = spec)
        val result = dispatcher.execute(Part.ToolCall("profiles", "phone_game_profiles", "{}")).content
        val profile = result.getValue("profiles").jsonArray.single().jsonObject
        assertFalse(profile.getValue("mainScreenReplay").jsonPrimitive.boolean)
        assertTrue(profile.getValue("virtualScreenReplay").jsonPrimitive.boolean)
        assertEquals("assistant", profile.getValue("replayDisplay").jsonPrimitive.content)
        assertEquals("Starting platform", profile.getValue("recordings").jsonArray.single().jsonObject.getValue("startingState").jsonPrimitive.content)
    }
    @Test fun savedActionAndExplicitRepeatCountReachReplayPort() = runTest {
        val screen = FakeScreen().apply { png = null }
        val port = Port(); val dispatcher = toolDispatcher(screen, game = port, runSpec = spec)
        val result = dispatcher.execute(Part.ToolCall("replay", "phone_game_replay", """{"profile":"demo","recording":"recorded","repeats":3}""")).content
        assertEquals(Triple("demo", "recorded", 3), port.replayed)
        assertTrue(result.getValue("ok").jsonPrimitive.boolean)
        assertFalse(result.getValue("gameplayVerified").jsonPrimitive.boolean)
        assertEquals("assistant", result.getValue("replayDisplay").jsonPrimitive.content)
        assertEquals(0, screen.snapshots); assertTrue(screen.calls.isEmpty())
    }
    @Test fun disabledUnknownOrOverBudgetReplayDoesNotCallInputPort() = runTest {
        for ((allow, recording, repeats, status) in listOf(
            listOf(false, "recorded", 1, "replay_disabled"), listOf(true, "unknown", 1, "recording_unavailable"),
            listOf(true, "recorded", 9, "replay_duration_limit"))) {
            val port = Port().apply { allowReplay = allow as Boolean }
            val dispatcher = toolDispatcher(FakeScreen(), game = port, runSpec = spec)
            val result = dispatcher.execute(Part.ToolCall("replay", "phone_game_replay", """{"profile":"demo","recording":"$recording","repeats":$repeats}""")).content
            assertEquals(status, result.getValue("status").jsonPrimitive.content)
            assertNull(port.replayed)
        }
    }
}
