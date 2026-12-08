package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.run.*
import com.wangzan101.mika.core.tool.FakeScreen
import com.wangzan101.mika.core.tool.execute
import com.wangzan101.mika.core.testing.PromptSurface
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class GameTestToolsTest {
    private class Tests : GameTestPort {
        var saves = 0; var runs = 0; var rounds = 0; var variant = ""
        override fun catalog() = buildJsonObject { put("ok", true) }
        override fun read(caseId: String?, profileId: String?, query: String) = catalog()
        override suspend fun save(case: GameTestCase?, knowledge: GameProjectKnowledge?): JsonObject { saves++; return catalog() }
        override suspend fun observe(profileId: String) = GameTestObservation("o", profileId, "com.example.game", 2, 3, 1000)
        var options = GameTestRunOptions()
        override suspend fun run(caseId: String, rounds: Int, variables: Map<String, String>, variant: String, options: GameTestRunOptions): GameTestReport {
            this.options = options
            runs++; this.rounds = rounds; this.variant = variant
            return GameTestReport("r", caseId, "demo", 1000, 100, GameTestOutcome.Unverified, "no_evidence", rounds,
                emptyList(), emptyList(), testHash("{}"), JsonObject(emptyMap()))
        }
        override suspend fun report(id: String?, caseId: String?, label: GameTestOutcome?) = catalog()
    }
    private class Port(val tests: Tests = Tests()) : GamePort {
        override fun testing() = tests
        override fun enabled() = true
        override fun profiles() = listOf(GameProfile("demo", "Demo", "com.example.game"))
        override suspend fun run(request: GameRequest) = GameRunResult("sequence_injected", "demo")
        override fun stop() {}
    }
    private val spec = RunSpec(RunId("test"), "Game test", "thread")
    @Test fun definitionsSnapshotIncludesTheGameTestSurface() {
        val definitions = toolDispatcher(FakeScreen(), game = Port(), runSpec = spec).definitions().filter { it.name.startsWith("phone_game_") }
        PromptSurface.check("game-test-tools", PromptSurface.tools(definitions))
    }
    @Test fun testToolsFollowExistingRootUiAndReadOnlyRestrictions() {
        val port = Port()
        for (run in listOf(spec.copy(readOnly = true), spec.copy(parent = RunId("parent")),
            spec.copy(provenance = RunProvenance(origin = RunOrigin.Trigger)))) {
            assertFalse(toolDispatcher(FakeScreen(), game = port, runSpec = run).definitions().any { it.name.startsWith("phone_game_test_") })
        }
        assertTrue(toolDispatcher(FakeScreen(), game = port, runSpec = spec).definitions().any { it.name == "phone_game_test_run" })
    }
    @Test fun savingAndRunningCannotBeExecutedAsReadOperations() = runTest {
        val port = Port(); val d = toolDispatcher(FakeScreen(), game = port, runSpec = spec)
        for (name in listOf("phone_game_test_save", "phone_game_test_run"))
            assertEquals("not_a_read", d.executeRead(Part.ToolCall(name, name, "{}")).content.getValue("error").jsonPrimitive.content)
        assertEquals(0, port.tests.runs); assertEquals(0, port.tests.saves)
    }
    @Test fun invalidAndConflictingSaveArgumentsNeverReachPersistence() = runTest {
        val port = Port(); val d = toolDispatcher(FakeScreen(), game = port, runSpec = spec)
        for (args in listOf("{}", """{"caseJson":"{}","knowledgeJson":"{}"}""", """{"caseJson":"{\"id\":\"x\"}"}""")) {
            assertFalse(d.execute(Part.ToolCall("save", "phone_game_test_save", args)).content.getValue("ok").jsonPrimitive.boolean)
        }
        assertEquals(0, port.tests.saves)
    }
    @Test fun explicitRepeatAndVariantArePassedWithoutConvertingUnverifiedToSuccess() = runTest {
        val port = Port(); val d = toolDispatcher(FakeScreen(), game = port, runSpec = spec)
        val result = d.execute(Part.ToolCall("run", "phone_game_test_run", """{"caseId":"test","rounds":3,"variant":"candidate"}""")).content
        assertEquals(3, port.tests.rounds); assertEquals("candidate", port.tests.variant)
        assertFalse(result.getValue("gameplayVerified").jsonPrimitive.boolean); assertFalse(result.getValue("ok").jsonPrimitive.boolean)
        assertEquals("Unverified", result.getValue("outcome").jsonPrimitive.content)
    }
    @Test fun deterministicAndBudgetOptionsArePassedWithoutEnablingAi() = runTest {
        val port = Port(); val d = toolDispatcher(FakeScreen(), game = port, runSpec = spec)
        d.execute(Part.ToolCall("run", "phone_game_test_run", """{"caseId":"test","allowAi":false,"maxModelCalls":0,"maxTakeovers":0,"requireStable":true}"""))
        assertEquals(GameTestRunOptions(false, 0, 0, true), port.tests.options); assertEquals(1, port.tests.runs)
    }
    @Test fun stableModeCannotSilentlyEnableAi() = runTest {
        val port = Port(); val d = toolDispatcher(FakeScreen(), game = port, runSpec = spec)
        val result = d.execute(Part.ToolCall("run", "phone_game_test_run", """{"caseId":"test","allowAi":true,"requireStable":true}""")).content
        assertFalse(result.getValue("ok").jsonPrimitive.boolean); assertEquals(0, port.tests.runs)
    }
}
