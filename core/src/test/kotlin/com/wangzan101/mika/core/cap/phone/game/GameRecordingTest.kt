package com.wangzan101.mika.core.cap.phone.game

import org.junit.Assert.*
import org.junit.Test

class GameRecordingTest {
    private val catalog = """add device 1: /dev/input/event4
          name: "touchscreen"
          events:
            ABS_MT_SLOT : value 0, min 0, max 9, fuzz 0
            ABS_MT_POSITION_X : value 0, min 0, max 1079, fuzz 0
            ABS_MT_POSITION_Y : value 0, min 0, max 2399, fuzz 0
            ABS_MT_TRACKING_ID : value 0, min 0, max 65535
          input props:
            INPUT_PROP_DIRECT
    """.trimIndent() + "\n"
    @Test fun directTouchscreenCatalogSuppliesAxisBounds() {
        assertEquals(GameTouchDeviceInfo("/dev/input/event4", 0, 1079, 0, 2399), GameTouchDeviceInfo.fromGetevent(catalog))
    }
    @Test fun ambiguousPanelsTouchpadsAndPermissionFailuresAreNotGuessed() {
        assertNull(GameTouchDeviceInfo.fromGetevent(catalog + catalog.replace("event4", "event5")))
        assertNull(GameTouchDeviceInfo.fromGetevent(catalog.replace("INPUT_PROP_DIRECT", "INPUT_PROP_POINTER")))
        assertNull(GameTouchDeviceInfo.fromGetevent(catalog.replace("ABS_MT_SLOT", "ABS_X")))
        try { GameTouchDeviceInfo.fromGetevent("could not open /dev/input/event4, Permission denied"); fail() } catch (_: IllegalArgumentException) {}
    }
    private fun parser(rotation: Int = 0, excluded: List<Int> = emptyList()) = GameTouchRecorder(0, 1000, 0, 2000, rotation, excluded)
    private fun touch(p: GameTouchRecorder, time: Long, slot: Int, tracking: Int, x: Int, y: Int) {
        p.accept(time, 3, 0x2f, slot); p.accept(time, 3, 0x39, tracking)
        p.accept(time, 3, 0x35, x); p.accept(time, 3, 0x36, y)
    }
    private fun report(p: GameTouchRecorder, t: Long) = p.accept(t, 0, 0, 0)
    private fun invalid(block: () -> Unit) { try { block(); fail("invalid stream accepted") } catch (_: IllegalArgumentException) {} }

    @Test fun rawGeteventLinePreservesTimestampAndSignedTrackingRelease() {
        assertArrayEquals(longArrayOf(123456789, 3, 0x39, -1), GameTouchRecorder.parseLine("[  123.456789] 0003 0039 ffffffff"))
        assertArrayEquals(longArrayOf(1200000, 0, 0, 0), GameTouchRecorder.parseLine("[ 1.2] /dev/input/event4: 0000 0000 00000000"))
        assertNull(GameTouchRecorder.parseLine("Permission denied"))
    }
    @Test fun simultaneousJoystickAndJumpBecomeOneValidMultiPointerStream() {
        val p = parser()
        touch(p, 1_000_000, 0, 10, 100, 1000); report(p, 1_000_000)
        touch(p, 1_200_000, 1, 20, 900, 1500); report(p, 1_200_000)
        touch(p, 1_250_000, 1, -1, 900, 1500); report(p, 1_250_000)
        touch(p, 2_000_000, 0, -1, 100, 1000); report(p, 2_000_000)
        val t = p.finish()
        assertEquals(listOf(GameTouch.Down, GameTouch.Down, GameTouch.Up, GameTouch.Up), t.events.map { it.touch })
        assertEquals(listOf(0L, 200L, 250L, 1000L), t.events.map { it.atMs })
        assertEquals(2, t.frames().maxOf { it.fingers.size })
    }
    @Test fun recordingDoesNotCommitPartialHardwareReport() {
        val p = parser(); touch(p, 0, 0, 10, 100, 1000)
        assertEquals(0, p.eventCount)
        report(p, 0); assertEquals(1, p.eventCount)
    }
    @Test fun stopPreservesHeldFingerDurationAndReleasesIt() {
        val p = parser(); touch(p, 1_000_000, 0, 10, 100, 1000); report(p, 1_000_000)
        val t = p.finish(31_000_000)
        assertEquals(30_000L, t.events.last().atMs)
        assertEquals(GameTouch.Up, t.events.last().touch)
        invalid { t.frames() }
        assertEquals(2, t.frames(GAME_RECORDING_MAX_MS, GAME_RECORDING_MAX_EVENTS).size)
    }
    @Test fun overlayTouchIsExcludedForItsEntireTrackingLifetime() {
        val p = parser(excluded = listOf(800, 0, 999, 300))
        touch(p, 1000, 0, 10, 950, 100); report(p, 1000)
        touch(p, 2000, 0, 10, 100, 1500); report(p, 2000)
        touch(p, 3000, 0, -1, 100, 1500); report(p, 3000)
        assertEquals(0, p.eventCount)
        touch(p, 4000, 0, 11, 100, 1500); report(p, 4000)
        assertEquals(2, p.finish(10000).events.size)
    }
    @Test fun rotationTransformsNaturalTouchAxes() {
        val p = parser(1); touch(p, 0, 0, 1, 200, 500); report(p, 0)
        assertEquals(GamePoint(250, 799), p.finish(1000).events.first().point)
    }
    @Test fun trackingIdReplacementReleasesOldPointerBeforeNewDown() {
        val p = parser(); touch(p, 0, 0, 1, 200, 500); report(p, 0)
        touch(p, 1000, 0, 2, 300, 500); report(p, 1000)
        assertEquals(listOf(GameTouch.Down, GameTouch.Up, GameTouch.Down, GameTouch.Up), p.finish(2000).events.map { it.touch })
    }
    @Test fun droppedReportsUnsupportedPointersAndReverseTimeAreRejected() {
        invalid { parser().accept(0, 0, 3, 0) }
        val p = parser()
        repeat(4) { touch(p, 0, it, it + 1, 200, 500) }
        invalid { report(p, 0) }
        val q = parser(); touch(q, 10, 0, 1, 200, 500); report(q, 10)
        invalid { report(q, 9) }
    }
    @Test fun missingCoordinatesAndEmptyRecordingsFailClosed() {
        val p = parser(); p.accept(0, 3, 0x39, 1)
        invalid { report(p, 0) }
        invalid { parser().finish() }
    }
    @Test fun longPlaybackPreservesOneDownAcrossFiveSecondBoundary() {
        val t = GameTimeline(listOf(GameEvent(0, GameTouch.Down, 0, GamePoint(100, 100)),
            GameEvent(6000, GameTouch.Move, 0, GamePoint(200, 100)), GameEvent(12000, GameTouch.Up, 0, GamePoint(200, 100))))
        var clock = 0L
        val downTimes = mutableListOf<Long>()
        val result = GameTimelineRunner.run(t, { clock }, { clock += it }, { true }, { false },
            { _, down -> downTimes += down; true }, { _, _ -> true }, GAME_RECORDING_MAX_MS, GAME_RECORDING_MAX_EVENTS)
        assertEquals("injected", result.status); assertEquals(3, result.eventsSent)
        assertEquals(listOf(0L, 0L, 0L), downTimes)
    }
    @Test fun cancelledLongPlaybackReleasesActiveFingers() {
        val t = GameTimeline(listOf(GameEvent(0, GameTouch.Down, 0, GamePoint(100, 100)), GameEvent(12000, GameTouch.Up, 0, GamePoint(100, 100))))
        var clock = 0L; var releases = 0
        val result = GameTimelineRunner.run(t, { clock }, { clock += it }, { true }, { clock > 100 },
            { _, _ -> true }, { fingers, _ -> releases += fingers.size; true }, GAME_RECORDING_MAX_MS, GAME_RECORDING_MAX_EVENTS)
        assertEquals("cancelled", result.status); assertEquals(1, releases); assertTrue(result.released)
    }
    @Test fun recordingBindsExactProjectPackageSizeAndRotation() {
        val p = parser(1); touch(p, 0, 0, 1, 200, 500); report(p, 0)
        val r = GameRecording("r", "demo", "Jump", "com.example.game", 2000, 1000, 1, 1, p.finish(1000))
        r.validate()
        val profile = GameProfile("demo", "Demo", "com.example.game")
        assertTrue(r.matches(profile, 2000, 1000, 1))
        assertFalse(r.matches(profile, 1920, 1080, 1)); assertFalse(r.matches(profile, 2000, 1000, 3))
        assertFalse(r.matches(profile.copy(packageName = "com.example.other"), 2000, 1000, 1))
    }
    @Test fun virtualReplayKeepsUprightPointsWithoutRequiringPhysicalRotation() {
        val p = parser(1); touch(p, 0, 0, 1, 200, 500); report(p, 0)
        val r = GameRecording("r", "demo", "Jump", "com.example.game", 2000, 1000, 1, 1, p.finish(1000))
        val profile = GameProfile("demo", "Demo", "com.example.game")
        assertTrue(r.matchesReplay(profile, 2000, 1000))
        assertFalse(r.matches(profile, 2000, 1000, 0))
        assertEquals(GamePoint(250, 799), r.timeline.events.first().point)
        assertFalse(r.matchesReplay(profile, 1000, 2000))
        assertFalse(r.matchesReplay(profile, 1920, 960)) // Even identical aspect ratios must not be stretched.
        assertFalse(r.matchesReplay(profile.copy(id = "other"), 2000, 1000))
        assertFalse(r.matchesReplay(profile.copy(packageName = "com.example.other"), 2000, 1000))
        assertFalse(r.matchesReplay(profile.copy(landscape = false), 2000, 1000))
    }

    @Test fun losingVirtualTargetDuringLongHoldCancelsAndReleasesOriginalGesture() {
        val t = GameTimeline(listOf(GameEvent(0, GameTouch.Down, 0, GamePoint(100, 100)),
            GameEvent(12000, GameTouch.Up, 0, GamePoint(100, 100))))
        var clock = 0L; val sent = mutableListOf<GameTouch>(); var released: List<GameFinger>? = null
        val result = GameTimelineRunner.run(t, { clock }, { clock += it }, { clock < 500 }, { false },
            { frame, _ -> sent += frame.touch; true }, { fingers, _ -> released = fingers; true },
            GAME_RECORDING_MAX_MS, GAME_RECORDING_MAX_EVENTS)
        assertEquals("target_changed", result.status)
        assertEquals(listOf(GameTouch.Down), sent)
        assertEquals(1, released!!.size)
        assertTrue(result.released)
    }
}
