package com.wangzan101.mika.core.cap.phone.game

import org.junit.Assert.*
import org.junit.Test

class GameTimelineTest {
    private val profile = GameProfile("demo", "Demo", "com.example.game")
    private val plan get() = GamePlanner.move(profile, GameDirection.right, 1200, 400, null, 1920, 1080)

    @Test fun joystickRemainsHeldWhileJumpFingerStartsAndEnds() {
        val frames = plan.frames()
        assertEquals(listOf(0L, 24L, 400L, 480L, 1200L), frames.map { it.atMs })
        assertEquals(listOf(GameTouch.Down, GameTouch.Move, GameTouch.Down, GameTouch.Up, GameTouch.Up), frames.map { it.touch })
        assertEquals(listOf(0, 1), frames[2].fingers.map { it.id })
        assertEquals(1, frames[2].actionIndex)
        assertEquals(frames[1].fingers[0], frames[3].fingers[0])
        assertEquals(listOf(0), frames.last().fingers.map { it.id })
    }

    @Test fun pointerIndexFollowsCurrentArrayEvenAfterOtherFingerReleased() {
        val p = profile.copy(attack = GamePoint(750, 600))
        val frames = GamePlanner.move(p, GameDirection.right, 1200, 400, 440, 1920, 1080).frames()
        val attackDown = frames.find { it.atMs == 440L }!!
        assertEquals(listOf(0, 1, 2), attackDown.fingers.map { it.id })
        assertEquals(2, attackDown.actionIndex)
        val attackUp = frames.find { it.atMs == 520L }!!
        assertEquals(listOf(0, 2), attackUp.fingers.map { it.id })
        assertEquals(1, attackUp.actionIndex)
    }

    @Test fun joystickRadiusUsesShortSideForBothPixelAxes() {
        val horizontal = GamePlanner.move(profile, GameDirection.right, 1200, null, null, 1920, 1080).frames()[1].fingers[0].point
        val vertical = GamePlanner.move(profile, GameDirection.down, 1200, null, null, 1920, 1080).frames()[1].fingers[0].point
        val xPixels = (horizontal.x - profile.joystick.x) * 1919 / 999.0
        val yPixels = (vertical.y - profile.joystick.y) * 1079 / 999.0
        assertEquals(xPixels, yPixels, 2.0)
    }

    private fun invalid(block: () -> Unit) {
        try { block(); fail("Invalid input accepted") } catch (_: IllegalArgumentException) { }
    }
    @Test fun malformedTimelinesRejectedBeforeAnyInput() {
        val down = GameEvent(0, GameTouch.Down, 0, GamePoint(100, 100))
        val up = down.copy(atMs = 100, touch = GameTouch.Up)
        listOf(
            listOf(down, down.copy(atMs = 10)),
            listOf(down.copy(pointer = 4), up),
            listOf(down, up.copy(point = GamePoint(-1, 100))),
            listOf(down, up.copy(atMs = 5001)),
            listOf(up.copy(atMs = 0), up),
            listOf(down, down.copy(atMs = 50, touch = GameTouch.Move)),
            listOf(down, down.copy(atMs = 70, touch = GameTouch.Move), up.copy(atMs = 60)),
        ).forEach { events -> invalid { GameTimeline(events).frames() } }
        invalid { GamePlanner.move(profile, GameDirection.right, 200, 180, null, 1920, 1080) }
        invalid { GamePlanner.move(profile, GameDirection.right, 1200, null, 200, 1920, 1080) }
        invalid { GamePlanner.move(profile, GameDirection.right, 1200, null, null, 1080, 1920) }
        invalid { GamePlanner.move(profile.copy(joystick = GamePoint(990, 780)), GameDirection.right, 1200, null, null, 1920, 1080) }
        invalid { GamePlanner.skill(profile, "unknown", 1920, 1080) }
    }

    private class Harness {
        var now = 0L
        var stopAt = Long.MAX_VALUE
        var targetUntil = Long.MAX_VALUE
        var failEvent = -1
        var overrun = false
        var releaseOk = true
        var sent = 0
        var released = emptyList<GameFinger>()
        var releaseCount = 0
        fun run(plan: GameTimeline) = GameTimelineRunner.run(plan, { now }, { now += it },
            { now < targetUntil }, { now >= stopAt }, send = { _, _ ->
                if (overrun && sent == 0) now += 400
                sent++
                sent != failEvent
            }, release = { fingers, _ -> released = fingers; releaseCount++; releaseOk })
    }

    @Test fun cancellationAndTargetChangeAlwaysReleaseHeldFinger() {
        for (target in listOf(false, true)) {
            val h = Harness().apply { if (target) targetUntil = 300 else stopAt = 300 }
            val result = h.run(plan)
            assertEquals(if (target) "target_changed" else "cancelled", result.status)
            assertEquals(listOf(0), h.released.map { it.id })
            assertTrue(result.released)
            assertTrue(h.now in 300..316)
        }
    }

    @Test fun failedSecondFingerDownCancelsBothFingers() {
        val h = Harness().apply { failEvent = 3 }
        assertEquals("input_failed", h.run(plan).status)
        assertEquals(listOf(0, 1), h.released.map { it.id })
    }

    @Test fun lateStreamStopsInsteadOfBurstingPastEvents() {
        val h = Harness().apply { overrun = true }
        val result = h.run(plan)
        assertEquals("timing_overrun", result.status)
        assertEquals(1, result.eventsSent)
        assertTrue(result.maxLateMs > 120)
        assertEquals(1, h.releaseCount)
    }

    @Test fun failedCleanupIsReported() {
        val h = Harness().apply { stopAt = 300; releaseOk = false }
        assertFalse(h.run(plan).released)
    }

    @Test fun successfulSequenceFinishesWithNoHeldTouches() {
        val h = Harness()
        assertEquals(GameInputResult("injected", 5, 0, true), h.run(plan))
        assertEquals(1200L, h.now)
        assertEquals(0, h.releaseCount)
    }

    @Test fun thrownInjectionStillReleasesAndPreDownCancelDoesNotCreateGesture() {
        var releases = 0
        val result = GameTimelineRunner.run(plan, { 0 }, {}, { true }, { false },
            { _, _ -> throw IllegalStateException("synthetic") }, { _, _ -> releases++; true })
        assertEquals("input_failed", result.status); assertEquals(1, releases)
        val h = Harness().apply { stopAt = 0 }
        assertEquals(0, h.run(plan).eventsSent); assertEquals(0, h.releaseCount)
    }
}
