package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class GameReplayLayoutTest {
    private val viewport = GameViewport(0, 24, 1920, 1080)
    private val layout = GameReplayLayout(320, viewport, 100, "default-v1")
    @Test fun samePixelsWithDifferentDensityOrAppBoundsAreRejected() {
        layout.validate(1920, 1080)
        assertEquals(listOf("density_mismatch"), layout.compare(layout.copy(densityDpi = 480)).errors)
        assertEquals(listOf("viewport_mismatch"), layout.compare(layout.copy(appBounds = viewport.copy(top = 0))).errors)
        assertTrue(layout.compare(layout.copy()).errors.isEmpty())
    }
    @Test fun gameUpdateNeedsReviewButUnknownMetadataIsNotFabricated() {
        assertEquals(listOf("game_version_changed"), layout.compare(layout.copy(gameVersionCode = 101)).warnings)
        val unknown = layout.compare(null)
        assertTrue(unknown.errors.isEmpty())
        assertEquals(listOf("density_unknown", "viewport_unknown", "game_version_unknown"), unknown.warnings)
    }
    @Test fun optionalFieldsKeepOldRecordingArchivesReadableWithoutChangingTheirTimeline() {
        val old = """{"id":"r","profileId":"p","name":"Jump","packageName":"com.example.game","width":1920,"height":1080,"rotation":1,"createdAtMs":1,"timeline":{"events":[{"atMs":0,"touch":"Down","pointer":0,"point":{"x":100,"y":100}},{"atMs":1000,"touch":"Up","pointer":0,"point":{"x":100,"y":100}}]}}"""
        val recording = Json.decodeFromString<GameRecording>(old)
        recording.validate(); assertNull(recording.layout)
        val next = Json.decodeFromString<GameRecording>(Json.encodeToString(GameRecording.serializer(), recording.copy(layout = layout)))
        assertEquals(recording.timeline, next.timeline); assertEquals(layout, next.layout)
        assertTrue(next.matchesReplay(GameProfile("p", "Demo", "com.example.game"), 1920, 1080))
    }
    @Test fun invalidOptionalMetadataCannotEnterAnArchive() {
        for (bad in listOf(layout.copy(densityDpi = 0), layout.copy(gameVersionCode = -1),
            layout.copy(appBounds = viewport.copy(right = 1921)), layout.copy(controlLayout = "bad\nlabel"))) {
            try { bad.validate(1920, 1080); fail("Invalid metadata accepted") } catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun helperProgressCountsOnlyDeliveredEventsAndRemainsActiveDuringALongHold() {
        val timeline = GameTimeline(listOf(GameEvent(0, GameTouch.Down, 0, GamePoint(100, 100)),
            GameEvent(2000, GameTouch.Up, 0, GamePoint(100, 100))))
        var now = 0L; var delivered = 0
        val samples = mutableListOf<Pair<Long, GameInputResult>>()
        val result = GameTimelineRunner.run(timeline, { now }, { now += it }, { true }, { false },
            { _, _ -> delivered++; true }, { _, _ -> true }, progress = { sample ->
                assertEquals(delivered, sample.eventsSent); samples += now to sample
            })
        assertEquals(2, result.eventsSent); assertTrue(result.released)
        assertTrue(samples.any { (at, r) -> at in 1000..1900 && r.eventsSent == 1 && !r.released })
        assertTrue(samples.last().second.released)
    }
}
