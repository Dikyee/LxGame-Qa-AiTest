package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.testing.Properties
import org.junit.Assert.*
import org.junit.Test

class GameRecorderPropertyTest {
    @Test fun hardwareCoordinatesRotateExactlyOnceAndOnlySynReportCommitsAFrame() {
        Properties.check("recording-hardware-and-rotation", cases = 2000, generate = { r ->
            listOf(r.nextInt(4), r.nextInt(1000), r.nextInt(1000), r.nextInt(1000), r.nextInt(1000))
        }) { v ->
            val recorder = GameTouchRecorder(0, 999, 0, 999, v[0])
            recorder.accept(1000000, 3, 0x39, 42)
            recorder.accept(1000000, 3, 0x35, v[1]); recorder.accept(1000000, 3, 0x36, v[2])
            assertEquals(0, recorder.eventCount)
            recorder.accept(1000000, 0, 0, 0); assertEquals(1, recorder.eventCount)
            recorder.accept(1010000, 3, 0x35, v[3]); recorder.accept(1010000, 3, 0x36, v[4])
            recorder.accept(1010000, 0, 0, 0)
            val timeline = recorder.finish(1020000)
            val expected = when (v[0]) { 0 -> GamePoint(v[1], v[2]); 1 -> GamePoint(v[2], 999 - v[1]);
                2 -> GamePoint(999 - v[1], 999 - v[2]); else -> GamePoint(999 - v[2], v[1]) }
            assertEquals(expected, timeline.events.first().point); assertEquals(GameTouch.Down, timeline.events.first().touch)
            assertEquals(GameTouch.Up, timeline.events.last().touch); assertEquals(20L, timeline.events.last().atMs)
            timeline.frames(GAME_RECORDING_MAX_MS, GAME_RECORDING_MAX_EVENTS)
            val profile = GameProfile("demo", "Demo", "com.example.game")
            val recording = GameRecording("r", profile.id, "R", profile.packageName, 1920, 1080, v[0], 1000, timeline)
            recording.validate()
            assertTrue(recording.matchesReplay(profile, 1920, 1080)); assertFalse(recording.matchesReplay(profile, 1080, 1920))
            assertFalse(recording.matchesReplay(profile.copy(packageName = "com.other.game"), 1920, 1080))
        }
    }
}
