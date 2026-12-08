package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class GameTestReuseTest {
    private fun case() = GameTestCase("case", "demo", "Score", variables = mapOf("score" to "10"),
        parameters = mapOf("score" to GameParameterSpec(GameParameterType.Integer, min = 0.0, max = 100.0)),
        steps = listOf(GameTestStep("tap", "Get score", GameTestAction.Tap, selector = GameSelector(name = "play"))),
        start = listOf(GameCheck("start", GameCheckKind.Exists, GameSelector(name = "start"))),
        assertions = listOf(GameCheck("score", GameCheckKind.GreaterOrEqual, GameSelector(name = "score"), expected = "\${score}")))
    private fun snapshot(c: GameTestCase = case()) = buildJsonObject {
        put("case", Json.encodeToJsonElement(c.bind(emptyMap()))); put("templateHash", c.templateHash())
        put("profile", "profile-data"); put("poco", "poco-data"); put("recordings", JsonArray(emptyList()))
        put("gameVersion", 42); put("device", "Demo/device"); put("androidSdk", 35)
        putJsonObject("target") { put("displayId", 2); put("taskId", 4); put("width", 1920); put("height", 1080); put("rotation", 0)
            put("layout", Json.encodeToJsonElement(GameReplayLayout(320, GameViewport(0, 0, 1280, 720)))) }
    }
    @Test fun numericAndChoiceParametersRejectInvalidValuesBeforeExecution() {
        val c = case()
        assertEquals("23", c.bind(mapOf("score" to "23")).assertions.single().expected)
        for (value in listOf("NaN", "Infinity", "2.5", "101", "-1"))
            assertThrows(IllegalArgumentException::class.java) { c.bind(mapOf("score" to value)) }
        assertTrue(GameParameterSpec(GameParameterType.Choice, choices = listOf("easy", "hard")).accepts("easy"))
        assertFalse(GameParameterSpec(GameParameterType.Choice, choices = listOf("easy", "hard")).accepts("other"))
    }
    @Test fun parameterSpecificationCannotDeclareUnknownKeysOrInvalidBounds() {
        assertThrows(IllegalArgumentException::class.java) { case().copy(parameters = mapOf("other" to GameParameterSpec())).validate() }
        assertThrows(IllegalArgumentException::class.java) { GameParameterSpec(GameParameterType.Number, min = 2.0, max = 1.0).validate() }
        assertThrows(IllegalArgumentException::class.java) { GameParameterSpec(GameParameterType.Number, min = Double.NaN).validate() }
    }
    @Test fun expansionIsSinglePassAndCannotChangeRecordingOrSelectorProtocol() {
        val c = case().copy(parameters = emptyMap(), steps = listOf(GameTestStep("play", "\${score}", GameTestAction.Replay, recording = "fixed")),
            assertions = listOf(GameCheck("text", GameCheckKind.Equals, GameSelector(name = "label"), expected = "\${score}")))
        val result = c.bind(mapOf("score" to "\${unknown}"))
        assertEquals("\${unknown}", result.assertions.single().expected); assertEquals("fixed", result.steps.single().recording)
        assertEquals("label", result.assertions.single().selector!!.name)
    }
    @Test fun repeatedPresetRequiresResetAndAiPresetMustBeExplicit() {
        assertThrows(IllegalArgumentException::class.java) { GameTestPreset("p", "case", "Two", rounds = 2).validate(case()) }
        val visual = case().copy(start = listOf(GameCheck("v", GameCheckKind.Visual, description = "Ready")))
        assertThrows(IllegalArgumentException::class.java) { GameTestPreset("p", "case", "Zero AI").validate(visual) }
        GameTestPreset("p", "case", "AI", options = GameTestRunOptions()).validate(visual)
        assertThrows(IllegalArgumentException::class.java) { GameTestRunOptions(requireStable = true).validate() }
    }
    @Test fun stableContextIgnoresEphemeralDisplayIdsButBindsGameDeviceLayoutAndValues() {
        val original = snapshot(); val stable = gameStableContext(original)!!
        val target = original.getValue("target").jsonObject
        assertEquals(stable, gameStableContext(JsonObject(original + ("target" to JsonObject(target + mapOf("displayId" to JsonPrimitive(9), "taskId" to JsonPrimitive(90)))))))
        assertNotEquals(stable, gameStableContext(JsonObject(original + ("gameVersion" to JsonPrimitive(43)))))
        assertNotEquals(stable, gameStableContext(JsonObject(original + ("device" to JsonPrimitive("other/device")))))
        assertNotEquals(stable, gameStableContext(JsonObject(original + ("target" to JsonObject(target + ("width" to JsonPrimitive(1280)))))))
        val changed = case().bind(mapOf("score" to "15"))
        assertNotEquals(stable.variablesHash, gameStableContext(JsonObject(original + ("case" to Json.encodeToJsonElement(changed))))!!.variablesHash)
    }
    @Test fun metadataMissingVersionOrPhysicalScreenCannotBeMarkedStable() {
        val original = snapshot()
        assertNull(gameStableContext(JsonObject(original - "gameVersion")))
        assertNull(gameStableContext(JsonObject(original + ("target" to JsonObject(original.getValue("target").jsonObject - "layout")))))
        assertNull(gameStableContext(JsonObject(original + ("target" to JsonObject(original.getValue("target").jsonObject + ("displayId" to JsonPrimitive(0)))))))
    }
    @Test fun takeoverCandidatesMustBeSavedAndActionsCannotModifyAssertions() {
        assertThrows(IllegalArgumentException::class.java) { GameTakeover("Recover", emptyList()).validate() }
        assertThrows(IllegalArgumentException::class.java) { GameTakeover("Recover", listOf("x", "x")).validate() }
        assertThrows(IllegalArgumentException::class.java) { GameTestStep("wait", "Wait", GameTestAction.Wait,
            after = case().assertions, takeover = GameTakeover("Recover", listOf("r"))).validate() }
        val c = case().copy(steps = listOf(case().steps.single().copy(takeover = GameTakeover("Recover", listOf("unknown")))))
        assertThrows(IllegalArgumentException::class.java) { c.references(GameProfile("demo", "Demo", "com.example.game"), emptyList()) }
    }
    @Test fun olderCasesDecodeWithNoTakeoversOrParameterRestrictions() {
        val raw = Json.encodeToString(case().copy(parameters = emptyMap()))
        val old = Json.decodeFromString<GameTestCase>(raw)
        assertTrue(old.parameters.isEmpty()); assertNull(old.steps.single().takeover); old.bind(emptyMap())
    }
    @Test fun sharedModelBudgetCapsAllRequestsAndRejectsAiWhenDisabled() {
        val budget = GameTestModelBudget(GameTestRunOptions(maxModelCalls = 2))
        assertTrue(budget.claim()); assertTrue(budget.claim()); assertFalse(budget.claim()); assertEquals(2, budget.used)
        assertFalse(GameTestModelBudget(GameTestRunOptions(allowAi = false)).claim())
    }
}
