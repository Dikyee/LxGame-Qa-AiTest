package com.wangzan101.mika.core.decision

import com.wangzan101.mika.core.cap.phone.game.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class SystemOneBatchDecisionTest {
    private val profile = GameProfile("demo", "Demo", "com.example.game", attack = GamePoint(750, 650))
    private val questions = GameRealtimeAutomation.questions(profile)
    private fun response(selected: Map<String, String> = mapOf("scene" to "continue", "movement" to "up_right", "jump" to "yes", "attack" to "no")) =
        buildJsonObject {
            putJsonObject("answers") {
                questions.forEach { (id, q) -> putJsonObject(id) {
                    put("type", "choice"); put("choice", selected.getValue(id))
                    putJsonObject("probabilities") { q.options.keys.forEach { put(it, if (it == selected[id]) 1.0 else 0.0) } }
                } }
                putJsonObject("applicable") { put("type", "noul"); put("noul", .99) }
            }
            putJsonObject("usage") { put("input_tokens", 100); put("output_tokens", 20) }
        }
    private fun client(server: MockWebServer, http: OkHttpClient = OkHttpClient()) =
        SystemOneDecisionModel(server.url("/openrouter/api/alpha/decisions").newBuilder().host("127.0.0.1").build().toString(),
            "synthetic-batch-key", "typesafe/jev-1.13", http)

    @Test fun allControlJudgmentsUseOneBearerRequestAndNativeState() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(response().toString()))
            val state = GameAutomation.decisionState("synthetic goal", profile,
                GameObservation(1920, 1080, 1000, byteArrayOf(1, 2, 3)), "right", 1)
            val choices = client(server).chooseBatch(state, questions, "Is gameplay active?")
            assertEquals("up_right", choices.getValue("movement").choice)
            assertEquals("yes", choices.getValue("jump").choice); assertEquals(.99, choices.getValue("attack").applicable!!, 0.0)
            assertEquals(1, server.requestCount)
            val request = server.takeRequest()
            assertEquals("Bearer synthetic-batch-key", request.getHeader("Authorization")); assertNull(request.getHeader("x-goog-api-key"))
            val json = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertFalse("input" in json); assertEquals(state, json.getValue("state"))
            assertEquals(questions.keys + "applicable", json.getValue("questions").jsonObject.keys)
        }
    }

    @Test fun missingOrMalformedOneAnswerRejectsTheWholeBatch() = runBlocking {
        val original = response()
        val answers = original.getValue("answers").jsonObject
        fun root(value: Map<String, JsonElement>) = JsonObject(original + ("answers" to JsonObject(value)))
        val malformed = listOf(
            root(answers - "jump"),
            root(answers + ("jump" to buildJsonObject {
                put("type", "choice"); put("choice", "teleport"); putJsonObject("probabilities") { put("yes", 1); put("no", 0) }
            })),
            root(answers + ("movement" to JsonObject(answers.getValue("movement").jsonObject +
                ("probabilities" to buildJsonObject { put("up_right", 1.0) })))),
            root(answers - "applicable"),
        )
        MockWebServer().use { server ->
            for (body in malformed) {
                server.enqueue(MockResponse().setBody(body.toString()))
                try { client(server).chooseBatch(JsonPrimitive("synthetic"), questions, "active"); fail("Malformed batch accepted") }
                catch (_: DecisionError.InvalidResponse) {}
            }
        }
    }

    @Test fun invalidQuestionNamesAndOversizedBatchDoNotSendHttp() = runBlocking {
        MockWebServer().use { server ->
            for (batch in listOf(mapOf("applicable" to questions.getValue("scene")),
                (1..9).associate { "q$it" to questions.getValue("scene") }, emptyMap())) {
                try { client(server).chooseBatch(JsonPrimitive("synthetic"), batch, null); fail("Invalid batch accepted") }
                catch (_: DecisionError.InvalidRequest) {}
            }
            assertEquals(0, server.requestCount)
        }
    }

    @Test fun onlyCalibratedButtonsAreOffered() {
        assertEquals(setOf("scene", "movement"), GameRealtimeAutomation.questions(profile.copy(jump = null, attack = null)).keys)
        assertEquals(GameDirection.entries.map { it.name }.toSet() + "stop", questions.getValue("movement").options.keys)
    }
}
