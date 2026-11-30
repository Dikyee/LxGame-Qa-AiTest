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
    @Test fun reportsAndUserOutcomePersistWithoutLosingOldArchives() {
        val store = GameRecordingStore(temp.root); store.saveRecording(record()); store.setReplayAllowed("demo", true)
        val report = GameReplayReport("session", "demo", "r", 1, "replay_complete", 1, 1, 10000, 10000, 2, 2)
        store.recordReport(report); store.setOutcome("session", "success")
        val restored = GameRecordingStore(temp.root)
        assertEquals("success", restored.state.value.history.single().userOutcome)
        assertEquals(record(), restored.find("demo", "r")); assertTrue("demo" in restored.state.value.replayProjects)
        val previous = File(temp.root, "game-recordings.json").readText()
        try { restored.recordReport(report.copy(eventsSent = 3)); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(previous, File(temp.root, "game-recordings.json").readText())
    }
    @Test fun explicitLayoutConfirmationUpdatesVersionWithoutRewritingOrStretchingTheRecording() {
        val store = GameRecordingStore(temp.root)
        val old = record().copy(layout = GameReplayLayout(320, GameViewport(0, 0, 2000, 1000), 10, "my-controls"))
        store.saveRecording(old)
        val next = store.confirmLayout("demo", "r", old.layout!!.copy(gameVersionCode = 11, controlLayout = "ignored"))
        val confirmedLayout = next.layout!!
        assertEquals(11L, confirmedLayout.gameVersionCode); assertEquals("my-controls", confirmedLayout.controlLayout)
        assertEquals(old.timeline, next.timeline); assertEquals(old.id, next.id); assertEquals(old.startingState, next.startingState)
        val before = File(temp.root, "game-recordings.json").readText()
        try { store.confirmLayout("demo", "r", confirmedLayout.copy(densityDpi = 480)); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(before, File(temp.root, "game-recordings.json").readText())
    }
    @Test fun historyIsBoundedAndProjectRemovalAlsoRemovesItsReports() {
        val store = GameRecordingStore(temp.root)
        repeat(25) { i -> store.recordReport(GameReplayReport("s$i", "demo", "r", i + 1L, "cancelled", 1)) }
        assertEquals(20, GameRecordingStore(temp.root).state.value.history.size)
        store.removeProject("demo"); assertTrue(GameRecordingStore(temp.root).state.value.history.isEmpty())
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
