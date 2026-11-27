package com.wangzan101.mika.settings

import com.wangzan101.mika.core.cap.phone.game.GameProfile
import com.wangzan101.mika.core.cap.phone.game.GameRunResult
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GameSettingsTest {
    @get:Rule val temp = TemporaryFolder()
    private val profile = GameProfile("demo", "Demo", "com.example.game")
    @Test fun profilesAndRevisionsPersistAcrossReload() {
        val store = GameSettings(temp.root)
        assertFalse(store.state.value.enabled)
        store.saveProfile(profile); store.setEnabled(true)
        store.saveProfile(profile.copy(name = "Updated", revision = 1))
        val restored = GameSettings(temp.root).state.value
        assertTrue(restored.enabled); assertEquals(1, restored.profiles.size)
        assertEquals("Updated", restored.profiles.single().name); assertEquals(2L, restored.profiles.single().revision)
        store.removeProfile(profile.id)
        assertTrue(GameSettings(temp.root).state.value.profiles.isEmpty())
    }
    @Test fun invalidWriteLeavesPreviousRecordAndPublishedStateIntact() {
        val store = GameSettings(temp.root)
        store.saveProfile(profile)
        val before = File(temp.root, "game-control.json").readText()
        try { store.saveProfile(profile.copy(radius = 0)); fail("Invalid radius accepted") } catch (_: IllegalArgumentException) {}
        assertEquals(before, File(temp.root, "game-control.json").readText())
        assertEquals(profile, store.state.value.profiles.single())
    }
    @Test fun historyIsBoundedAndContainsNoScreenOrCredentials() {
        val store = GameSettings(temp.root)
        repeat(25) { store.record(GameRunResult("sequence_injected", "demo", elapsedMs = it.toLong())) }
        val record = GameSettings(temp.root).state.value
        assertEquals(20, record.history.size); assertEquals(24L, record.history.first().elapsedMs)
        val text = File(temp.root, "game-control.json").readText()
        assertFalse(text.contains("apiKey")); assertFalse(text.contains("png")); assertFalse(text.contains("goal"))
    }
    @Test fun corruptOrUnknownVersionFailsClosed() {
        File(temp.root, "game-control.json").writeText("""{"version":2,"enabled":true}""")
        assertFalse(GameSettings(temp.root).state.value.enabled)
        File(temp.root, "game-control.json").writeText("broken")
        assertTrue(GameSettings(temp.root).state.value.profiles.isEmpty())
    }

    @Test fun oldProfilesAndHistoryLoadWithRealtimeDisabledByDefault() {
        File(temp.root, "game-control.json").writeText("""{"enabled":true,"profiles":[{"id":"demo","name":"Demo","packageName":"com.example.game"}],"history":[{"status":"sequence_injected","profileId":"demo"}]}""")
        val restored = GameSettings(temp.root).state.value
        assertTrue(restored.enabled); assertFalse(restored.profiles.single().realtime)
        assertNull(restored.history.single().decisions)
    }

    @Test fun realtimeSettingsAndTimingSummariesPersistWithoutGoalsOrImages() {
        val store = GameSettings(temp.root)
        store.saveProfile(profile.copy(useJev = true, realtime = true, observationMs = 100, controlLeaseMs = 750))
        store.record(GameRunResult("probe_complete", "demo", decisions = com.wangzan101.mika.core.cap.phone.game.GameDecisionMetrics(5, latencyP95Ms = 400)))
        val restored = GameSettings(temp.root).state.value
        assertTrue(restored.profiles.single().realtime); assertEquals(750, restored.profiles.single().controlLeaseMs)
        assertEquals(400L, restored.history.single().decisions!!.latencyP95Ms)
        val text = File(temp.root, "game-control.json").readText()
        assertFalse(text.contains("png")); assertFalse(text.contains("apiKey")); assertFalse(text.contains("goal"))
    }
}
