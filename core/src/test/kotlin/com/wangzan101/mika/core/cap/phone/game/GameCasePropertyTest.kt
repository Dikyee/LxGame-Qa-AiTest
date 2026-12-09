package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.testing.Properties
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class GameCasePropertyTest {
    @Test fun parameterReplacementIsLiteralSinglePassAndRejectsUnknownOverrides() {
        Properties.check("case-parameter-binding", cases = 2000, generate = { it.nextInt(1, 10000) }) { n ->
            val value = "Value-$n\\path\$1\${level}"
            val check = GameCheck("start", GameCheckKind.Equals, GameSelector(name = "level"), expected = "\${level}")
            val case = GameTestCase("case", "profile", "Case", variables = mapOf("level" to "$n", "value" to value),
                steps = listOf(GameTestStep("step", "\${value}", GameTestAction.Skill, skill = "right")),
                start = listOf(check), assertions = listOf(check.copy(id = "end", expected = "\${value}")))
            val bound = case.bind(mapOf("level" to "${n + 1}"))
            assertEquals("${n + 1}", bound.start.single().expected)
            assertEquals(value, bound.steps.single().description); assertEquals(value, bound.assertions.single().expected)
            assertTrue(runCatching { case.bind(mapOf("unknown" to "x")) }.isFailure)
        }
    }
    @Test fun pocoOnlyJevStateIsAStringAndNodeSummariesDoNotClaimCompleteness() {
        Properties.check("poco-only-state-and-sample", cases = 1000, generate = { it.nextInt(1, 80) }) { count ->
            val goal = "Synthetic \"goal\" $count\n中文"
            val nodes = List(count) { GameNode("/root/n$it", "node$it", buildJsonObject { put("text", "text$it") }) }
            val observation = GameTestObservation("o", "p", "com.example.game", 2, 3, 1000,
                poco = PocoSnapshot("ok", 1000, nodes, complete = true, bound = true))
            val state = observation.decisionState(goal)
            assertTrue(state is JsonPrimitive && state.isString)
            assertEquals(goal, Json.parseToJsonElement(state.jsonPrimitive.content).jsonObject["goal"]!!.jsonPrimitive.content)
            val sample = observation.summary()
            assertEquals(count, sample["totalNodes"]!!.jsonPrimitive.int); assertEquals(true, sample["sampled"]!!.jsonPrimitive.boolean)
            assertEquals(false, sample["observation"]!!.jsonObject["poco"]!!.jsonObject["complete"]!!.jsonPrimitive.boolean)
            assertTrue(sample["observation"]!!.jsonObject["poco"]!!.jsonObject["nodes"]!!.jsonArray.size <= 32)
        }
    }
}
