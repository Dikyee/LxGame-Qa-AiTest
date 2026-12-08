package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class GameTestModelsTest {
    private fun node(name: String = "score", value: JsonElement = JsonPrimitive("10")) = GameNode("/$name[0]", name, buildJsonObject { put("text", value) })
    private fun observation(nodes: List<GameNode> = listOf(node()), bound: Boolean = true, complete: Boolean = true, at: Long = 1000) =
        GameTestObservation("observation", "demo", "com.example.game", 2, 8, at,
            poco = PocoSnapshot(if (bound) "available" else "poco_unbound", at, nodes, complete, bound), stateFile = "observation.json")
    private val check = GameCheck("score", GameCheckKind.GreaterOrEqual, GameSelector(name = "score"), expected = "10", timeoutMs = 0)
    private fun testCase() = GameTestCase("test", "demo", "Test", variables = mapOf("score" to "10"),
        steps = listOf(GameTestStep("play", "Play", GameTestAction.Replay, recording = "r")),
        start = listOf(check.copy(id = "start", expected = "0")), assertions = listOf(check.copy(expected = "\${score}")))
    @Test fun numericAssertionKeepsSelectedStateAndFullTreeReference() {
        val result = GameCheckEvaluator.evaluate(check, observation(), 1001)
        assertEquals(GameTestOutcome.Passed, result.outcome); assertEquals("10", result.actual)
        assertEquals("observation.json", result.stateEvidence!!.getValue("stateFile").jsonPrimitive.content)
        assertEquals(1, result.stateEvidence.getValue("matchedNodes").jsonArray.size)
        assertEquals(64, result.stateEvidence.getValue("treeHash").jsonPrimitive.content.length)
    }
    @Test fun staleFutureUnboundAndPartialTreesCannotProveAbsence() {
        val absent = check.copy(kind = GameCheckKind.Absent, selector = GameSelector(name = "missing"))
        for (o in listOf(observation(complete = false), observation(bound = false), observation(at = 0), observation(at = 2000)))
            assertEquals(GameTestOutcome.Unverified, GameCheckEvaluator.evaluate(absent, o, 1600).outcome)
        assertEquals(GameTestOutcome.Passed, GameCheckEvaluator.evaluate(absent, observation(), 1001).outcome)
    }
    @Test fun duplicateAttributeTargetsAndMissingValuesRemainUnverified() {
        assertEquals(GameTestOutcome.Unverified, GameCheckEvaluator.evaluate(check, observation(listOf(node(), node())), 1001).outcome)
        assertEquals(GameTestOutcome.Unverified, GameCheckEvaluator.evaluate(check, observation(listOf(node(value = JsonNull))), 1001).outcome)
        assertEquals(GameTestOutcome.Unverified, GameCheckEvaluator.evaluate(check, observation(listOf(node(value = JsonPrimitive("NaN")))), 1001).outcome)
        assertEquals(GameTestOutcome.Error, GameCheckEvaluator.evaluate(check.copy(expected = "Infinity"), observation(), 1001).outcome)
    }
    @Test fun explicitNumericMismatchIsARealFailure() {
        assertEquals(GameTestOutcome.Failed, GameCheckEvaluator.evaluate(check, observation(listOf(node(value = JsonPrimitive(9)))), 1001).outcome)
    }
    @Test fun overridesBindOnlyDeclaredValuesWithoutMutatingSavedPlan() {
        val saved = testCase(); val bound = saved.bind(mapOf("score" to "15"))
        assertEquals("15", bound.assertions.single().expected); assertEquals("\${score}", saved.assertions.single().expected)
        assertEquals("r", bound.steps.single().recording)
        assertThrows(IllegalArgumentException::class.java) { saved.bind(mapOf("other" to "15")) }
    }
    @Test fun aTestWithoutAuthoritativeStartAndResultCannotBeSaved() {
        assertThrows(IllegalArgumentException::class.java) { testCase().copy(assertions = emptyList()).validate() }
        assertThrows(IllegalArgumentException::class.java) { testCase().copy(start = emptyList()).validate() }
        assertThrows(IllegalArgumentException::class.java) { testCase().copy(assertions = listOf(check.copy(id = "start"))).validate() }
    }
    @Test fun actionShapesRejectArbitraryAndConflictingOperations() {
        assertThrows(IllegalArgumentException::class.java) { testCase().steps.single().copy(skill = "right").validate() }
        assertThrows(IllegalArgumentException::class.java) { GameTestStep("wait", "Wait", GameTestAction.Wait).validate() }
        assertThrows(IllegalArgumentException::class.java) { GameTestStep("adapt", "Adapt", GameTestAction.Adaptive, goal = "Win").validate() }
    }
    @Test fun recordingOwnershipCannotBeChangedByAnImportedCase() {
        val p = GameProfile("demo", "Demo", "com.example.game")
        assertThrows(IllegalArgumentException::class.java) { testCase().bind(emptyMap()).references(p, emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { testCase().bind(emptyMap()).references(p.copy(id = "other"), emptyList()) }
    }
    @Test fun observationToolSampleIsBoundedAndExplicitlyIncomplete() {
        val o = observation((1..100).map { node("score$it", JsonPrimitive("x".repeat(1000))) })
        val result = o.summary()
        assertEquals(100, result.getValue("totalNodes").jsonPrimitive.int)
        assertTrue(result.getValue("sampled").jsonPrimitive.boolean)
        val poco = result.getValue("observation").jsonObject.getValue("poco").jsonObject
        assertFalse(poco.getValue("complete").jsonPrimitive.boolean)
        assertEquals(32, poco.getValue("nodes").jsonArray.size)
        assertTrue(result.toString().length < 30000)
        assertEquals(100, o.poco!!.nodes.size)
    }
    @Test fun pocoOnlyDecisionsUseStringStateAndImagesRemainStructured() {
        val o = observation()
        val text = o.decisionState("Check score")
        assertTrue(text is JsonPrimitive && text.isString)
        assertEquals("Check score", Json.parseToJsonElement(text.jsonPrimitive.content).jsonObject.getValue("goal").jsonPrimitive.content)
        val image = buildJsonObject { put("type", "image_url") }
        val state = o.decisionState("Check score", image).jsonArray
        assertEquals(2, state.size); assertEquals(image, state[1])
    }
}
