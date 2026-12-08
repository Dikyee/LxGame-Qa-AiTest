package com.wangzan101.mika.settings

import com.wangzan101.mika.core.cap.phone.game.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

class GameTestStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private fun plan(id: String = "test", project: String = "demo") = GameTestCase(id, project, "Test",
        steps = listOf(GameTestStep("play", "Play", GameTestAction.Skill, skill = "right")),
        start = listOf(GameCheck("start", GameCheckKind.Exists, GameSelector(name = "start"))),
        assertions = listOf(GameCheck("end", GameCheckKind.Exists, GameSelector(name = "end"))))
    private fun report() = GameTestReport("run", "test", "demo", 1000, 2000, GameTestOutcome.Passed, "all_assertions_passed", 1,
        listOf(GameTestRound(1, GameTestOutcome.Passed, "done")), emptyList(), testHash("{}"), JsonObject(emptyMap()))
    @Test fun casesKnowledgeAndConnectionsPersistWithoutChangingRecordings() {
        File(temp.root, "game-recordings.json").writeText("existing recording")
        val store = GameTestStore(temp.root); store.saveCase(plan()); store.setPoco("demo", PocoConfig(true))
        store.saveKnowledge(GameProjectKnowledge("demo", notes = listOf("Start at the gate")))
        val restored = GameTestStore(temp.root)
        assertEquals(plan(), restored.state.value.cases.single()); assertTrue(restored.state.value.poco.getValue("demo").enabled)
        assertEquals(listOf("Start at the gate"), restored.state.value.knowledge.single().notes)
        assertEquals("existing recording", File(temp.root, "game-recordings.json").readText())
    }
    @Test fun invalidWritesAndCrossProjectEditsPreserveTheArchive() {
        val store = GameTestStore(temp.root); store.saveCase(plan()); val before = File(temp.root, "game-tests.json").readText()
        assertThrows(IllegalArgumentException::class.java) { store.saveCase(plan().copy(name = "")) }
        assertThrows(IllegalArgumentException::class.java) { store.saveCase(plan(project = "other")) }
        assertEquals(before, File(temp.root, "game-tests.json").readText())
    }
    @Test fun corruptArchiveIsPreservedAndCannotBeOverwritten() {
        val file = File(temp.root, "game-tests.json"); file.writeText("broken archive")
        val store = GameTestStore(temp.root); assertNotNull(store.loadError)
        assertThrows(IllegalStateException::class.java) { store.saveCase(plan()) }
        assertEquals("broken archive", file.readText())
    }
    @Test fun importedDataCannotBringForeignProjectsReportsOrDuplicateIds() {
        val store = GameTestStore(temp.root); val p = GameProfile("demo", "Demo", "com.example.game")
        assertThrows(IllegalArgumentException::class.java) { store.importArchive(Json.encodeToString(GameTestSaved(cases = listOf(plan(project = "other")))), p, emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { store.importArchive(Json.encodeToString(GameTestSaved(history = listOf(report()))), p, emptyList()) }
        val raw = Json.encodeToString(GameTestSaved(cases = listOf(plan())))
        store.importArchive(raw, p, emptyList())
        assertThrows(IllegalArgumentException::class.java) { store.importArchive(raw, p, emptyList()) }
    }
    @Test fun manualLabelsNeverRewriteAutomaticResultsAndHistoryIsBounded() {
        val store = GameTestStore(temp.root); repeat(25) { store.saveReport(report().copy(id = "run$it")) }
        store.label("run24", GameTestOutcome.Failed)
        val restored = GameTestStore(temp.root); assertEquals(20, restored.state.value.history.size)
        val r = restored.state.value.history.first(); assertEquals(GameTestOutcome.Passed, r.outcome); assertEquals(GameTestOutcome.Failed, r.labelledOutcome)
    }
    @Test fun interruptedProgressIsReadableButNeverAutoResumed() {
        val store = GameTestStore(temp.root)
        store.checkpoint(GameTestProgress("run", "test", "demo", 1000, 1, "play", "action", "complete", 100, testHash("{}")))
        val restored = GameTestStore(temp.root); assertFalse(restored.state.value.progress.single().active)
        assertEquals("interrupted", restored.state.value.progress.single().status)
        store.saveReport(report()); assertFalse(store.state.value.progress.single().active)
    }
    @Test fun evidenceExportsKeepBothStateAndImagesWithSafeNames() {
        val store = GameTestStore(temp.root); store.evidence("o", byteArrayOf(1, 2)); store.evidenceState("o", "{\"bound\":true}")
        assertNull(store.evidenceFile("../game-tests.json")); assertNull(store.evidenceFile("o.png/../o.json"))
        val c = GameCheckResult("end", GameTestOutcome.Passed, "node_present", "o", "o.png", stateEvidence = buildJsonObject { put("stateFile", "o.json") })
        store.saveReport(report().copy(events = listOf(GameTestEvent(1, "end", "result", 2000, "node_present", listOf(c)))))
        val out = ByteArrayOutputStream(); store.exportReport("run", out)
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            while (true) { val entry = zip.nextEntry ?: break; names += entry.name; zip.closeEntry() }
        }
        assertEquals(setOf("report.json", "evidence/o.png", "evidence/o.json", "missing-evidence.json"), names.toSet())
        assertNull(store.evidence("oversize", ByteArray(4 * 1024 * 1024 + 1)))
    }
    @Test fun boundedImportWorksWithoutNewAndroidInputStreamApis() {
        assertEquals("{}", readTestArchive(ByteArrayInputStream("{}".toByteArray())))
        assertThrows(IllegalArgumentException::class.java) { readTestArchive(ByteArrayInputStream(ByteArray(2 * 1024 * 1024 + 1))) }
    }
    @Test fun deletingProjectAlsoRemovesItsKnowledgeReportsAndCheckpoints() {
        val store = GameTestStore(temp.root); store.saveCase(plan()); store.saveReport(report())
        store.setPoco("demo", PocoConfig()); store.saveKnowledge(GameProjectKnowledge("demo")); store.removeProject("demo")
        val s = GameTestStore(temp.root).state.value
        assertTrue(s.cases.isEmpty()); assertTrue(s.history.isEmpty()); assertTrue(s.knowledge.isEmpty()); assertTrue(s.poco.isEmpty())
    }
    private fun stableReport(c: GameTestCase) = report().copy(snapshot = buildJsonObject {
        put("case", Json.encodeToJsonElement(c)); put("templateHash", c.templateHash())
        put("profile", "profile"); put("poco", "poco"); put("recordings", JsonArray(emptyList()))
        put("gameVersion", 10); put("device", "Maker/device"); put("androidSdk", 35)
        putJsonObject("target") { put("displayId", 2); put("taskId", 4); put("width", 1920); put("height", 1080); put("rotation", 0)
            put("layout", Json.encodeToJsonElement(GameReplayLayout(320, GameViewport(0, 0, 1920, 1080)))) }
    })
    @Test fun presetsPersistAndInvalidOverridesNeverOverwriteFiles() {
        val store = GameTestStore(temp.root); val c = store.saveCase(plan().copy(variables = mapOf("level" to "1")))
        store.savePreset(GameTestPreset("p", c.id, "Level 2", variables = mapOf("level" to "2")))
        val before = File(temp.root, "game-tests.json").readText()
        assertThrows(IllegalArgumentException::class.java) { store.savePreset(GameTestPreset("p", c.id, "Wrong", variables = mapOf("unknown" to "2"))) }
        assertEquals(before, File(temp.root, "game-tests.json").readText())
        assertEquals("2", GameTestStore(temp.root).state.value.presets.single().variables["level"])
        store.removeCase(c.id); assertTrue(store.state.value.presets.isEmpty())
    }
    @Test fun humanConfirmationRequiresZeroModelPassingCurrentRevision() {
        val store = GameTestStore(temp.root); val c = store.saveCase(plan())
        store.saveReport(stableReport(c)); store.confirmStable("run")
        assertEquals(c.templateHash(), GameTestStore(temp.root).state.value.approvals.single().context.templateHash)
        for (r in listOf(stableReport(c).copy(modelCalls = 1), stableReport(c).copy(outcome = GameTestOutcome.Failed),
            stableReport(c).copy(labelledOutcome = GameTestOutcome.Failed))) {
            store.saveReport(r)
            assertThrows(IllegalArgumentException::class.java) { store.confirmStable("run") }
        }
    }
    @Test fun editOrHumanFailedLabelRevokesConfirmationButNotReports() {
        val store = GameTestStore(temp.root); val c = store.saveCase(plan())
        store.saveReport(stableReport(c)); store.confirmStable("run")
        store.label("run", GameTestOutcome.Failed); assertTrue(store.state.value.approvals.isEmpty())
        store.label("run", GameTestOutcome.Passed); store.confirmStable("run")
        store.saveCase(c.copy(name = "Edited")); assertTrue(store.state.value.approvals.isEmpty())
        assertEquals(1, store.state.value.history.size)
        assertThrows(IllegalArgumentException::class.java) { store.confirmStable("run") }
    }
    @Test fun exportsAndImportsCannotTransferHumanTrustToAnotherDevice() {
        val store = GameTestStore(temp.root); val c = store.saveCase(plan())
        store.saveReport(stableReport(c)); store.confirmStable("run")
        val exported = Json.decodeFromString<GameTestSaved>(store.export("demo")); assertTrue(exported.approvals.isEmpty())
        val foreign = GameTestSaved(cases = listOf(c), approvals = store.state.value.approvals)
        val another = GameTestStore(temp.newFolder())
        assertThrows(IllegalArgumentException::class.java) { another.importArchive(Json.encodeToString(foreign), GameProfile("demo", "Demo", "com.example.game"), emptyList()) }
    }
    @Test fun parameterDeclarationEditsDropOnlyInvalidPresets() {
        val store = GameTestStore(temp.root); val c = store.saveCase(plan().copy(variables = mapOf("level" to "1")))
        store.savePreset(GameTestPreset("p", c.id, "Level", variables = mapOf("level" to "2")))
        store.saveCase(c.copy(variables = emptyMap()))
        assertTrue(store.state.value.presets.isEmpty())
    }
    @Test fun copiesHaveUniqueNamesAndDoNotInheritConfirmation() {
        val store = GameTestStore(temp.root); val c = store.saveCase(plan())
        store.saveReport(stableReport(c)); store.confirmStable("run")
        val first = store.duplicateCase(c.id); val second = store.duplicateCase(c.id)
        assertEquals("Test (2)", first.name); assertEquals("Test (3)", second.name)
        assertNotEquals(c.id, first.id); assertEquals(c.steps, first.steps)
        assertEquals(listOf(c.id), store.state.value.approvals.map { it.context.caseId })
    }
}
