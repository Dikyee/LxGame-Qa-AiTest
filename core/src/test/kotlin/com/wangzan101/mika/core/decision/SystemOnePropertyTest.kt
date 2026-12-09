package com.wangzan101.mika.core.decision

import com.wangzan101.mika.core.testing.Properties
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.util.logging.Level
import java.util.logging.Logger

class SystemOnePropertyTest {
    @Test fun everyJevProxyRequestUsesOneBearerHeaderAndNativeStateWithoutAnInputAlias() {
        Logger.getLogger(MockWebServer::class.java.name).level = Level.WARNING
        MockWebServer().use { server ->
            val endpoint = server.url("/openrouter/api/alpha/decisions").newBuilder().host("127.0.0.1").build().toString()
            val model = SystemOneDecisionModel(endpoint, "synthetic-property-key", "typesafe/jev-test", OkHttpClient())
            Properties.check("jev-wire-contract", cases = 80, generate = { r -> r.nextInt(1, 9) to r.nextLong() }) { (count, n) ->
                val state: JsonElement = if (n % 2 == 0L) JsonPrimitive("synthetic \"state\"\n$n") else buildJsonObject { put("context", n) }
                val questions = (0 until count).associate { "q$it" to DecisionBatchQuestion("Synthetic question $it", mapOf("a" to "A", "b" to "B")) }
                server.enqueue(MockResponse().setBody(buildJsonObject {
                    putJsonObject("answers") { questions.keys.forEach { id -> putJsonObject(id) {
                        put("type", "choice"); put("choice", "a"); putJsonObject("probabilities") { put("a", 1.0); put("b", 0.0) }
                    } } }
                }.toString()))
                assertEquals(questions.keys, runBlocking { model.chooseBatch(state, questions, null) }.keys)
                val request = server.takeRequest(2, TimeUnit.SECONDS) ?: error("No synthetic request")
                assertEquals(listOf("Bearer synthetic-property-key"), request.headers.values("Authorization"))
                assertNull(request.getHeader("x-goog-api-key")); assertEquals("POST", request.method)
                val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                assertEquals(state, body["state"]); assertFalse("input" in body)
                assertEquals(questions.keys, body.getValue("questions").jsonObject.keys)
            }
            assertEquals(80, server.requestCount)
        }
    }
    @Test fun jevModelNameAlwaysSelectsSystemOneForCustomAndGoogleLookingDecisionPaths() {
        Properties.check("jev-protocol-selection", generate = { it.nextInt(10000) to it.nextBoolean() }) { (n, googlePath) ->
            val path = if (googlePath) "/v1beta/decisions" else "/openrouter/api/alpha/decisions"
            val model = if (n % 2 == 0) "typesafe/jev-$n" else "JEV-$n"
            assertEquals(DecisionProtocol.SystemOne, DecisionConfig.inferredProtocol("https://host$n.example$path", model))
            assertEquals(DecisionProtocol.Google, DecisionConfig(protocol = DecisionProtocol.Google, endpoint = "https://host$n.example$path", model = model).protocol)
        }
    }
}
