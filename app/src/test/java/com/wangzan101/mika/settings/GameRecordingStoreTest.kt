package com.wangzan101.mika.settings

import com.wangzan101.mika.core.cap.phone.game.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GameRecordingStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private fun record(id: String = "r", project: String = "demo", name: String = "Jump") = GameRecording(id, project, name,
        "com.example.game", 2000, 1000, 1, 1, GameTimeline(listOf(GameEvent(0, GameTouch.Down, 0, GamePoint(100, 100)),
            GameEvent(10000, GameTouch.Up, 0, GamePoint(100, 100)))), "Level 1 starting platform")
    @Test fun actionsAndOptInPersistAcrossApplicationRestart() {
        val store = GameRecordingStore(temp.root); store.saveRecording(record()); store.setReplayAllowed("demo", true)
        val restored = GameRecordingStore(temp.root)
        assertEquals(record(), restored.find("demo", "r")); assertEquals(setOf("demo"), restored.state.value.replayProjects)
        assertFalse(File(temp.root, "game-recordings.json").readText().contains("apiKey"))
    }
    @Test fun sameNamesAreAllowedAcrossProjectsButNotWithinOneProject() {
        val store = GameRecordingStore(temp.root); store.saveRecording(record()); store.saveRecording(record("other", "other"))
        try { store.saveRecording(record("duplicate", name = "jump")); fail() } catch (_: IllegalArgumentException) {}
        assertEquals(2, GameRecordingStore(temp.root).state.value.recordings.size)
    }
    @Test fun invalidWriteDoesNotChangePublishedOrStoredArchive() {
        val store = GameRecordingStore(temp.root); store.saveRecording(record())
        val before = File(temp.root, "game-recordings.json").readText()
        try { store.saveRecording(record().copy(name = "")); fail() } catch (_: IllegalArgumentException) {}
        assertEquals(before, File(temp.root, "game-recordings.json").readText())
        assertEquals(listOf(record()), store.state.value.recordings)
    }
    @Test fun editingDeletingAndRemovingProjectPersist() {
        val store = GameRecordingStore(temp.root); store.saveRecording(record()); store.saveRecording(record("other", "other"))
        store.saveRecording(record().copy(name = "Updated", startingState = "Gate"))
        assertEquals("Gate", GameRecordingStore(temp.root).find("demo", "r")!!.startingState)
        store.setReplayAllowed("demo", true); store.removeProject("demo")
        assertEquals(listOf("other"), store.state.value.recordings.map { it.id }); assertTrue(store.state.value.replayProjects.isEmpty())
        store.remove("other"); assertTrue(GameRecordingStore(temp.root).state.value.recordings.isEmpty())
    }
    @Test fun corruptArchiveCannotEnableReplay() {
        File(temp.root, "game-recordings.json").writeText("""{"version":2,"replayProjects":["demo"]}""")
        val store = GameRecordingStore(temp.root)
        assertTrue(store.state.value.recordings.isEmpty()); assertTrue(store.state.value.replayProjects.isEmpty())
    }
    @Test fun versionOneMainScreenArchivesReplayOnVirtualScreenWithoutMigration() {
        val store = GameRecordingStore(temp.root)
        store.saveRecording(record()); store.setReplayAllowed("demo", true)
        val raw = File(temp.root, "game-recordings.json").readText()
        val restored = GameRecordingStore(temp.root)
        val old = restored.find("demo", "r")!!
        assertEquals(1, restored.state.value.version)
        assertTrue(old.matchesReplay(GameProfile("demo", "Demo", "com.example.game"), 2000, 1000))
        assertEquals(1, old.rotation)
        assertEquals(record().timeline, old.timeline)
        assertEquals(setOf("demo"), restored.state.value.replayProjects)
        assertEquals(raw, File(temp.root, "game-recordings.json").readText())
    }
}
