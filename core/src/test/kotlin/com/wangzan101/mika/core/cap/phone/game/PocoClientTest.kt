package com.wangzan101.mika.core.cap.phone.game

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PocoClientTest {
    private fun tree(identity: String = "com.example.game|2|8") = buildJsonObject {
        put("name", "root"); put("payload", buildJsonObject { put("name", "root") })
        put("children", JsonArray(listOf(buildJsonObject {
            put("name", "LxGameQAIdentity"); put("payload", buildJsonObject { put("text", identity) }); put("children", JsonArray(emptyList()))
        })))
    }
    private fun response(id: JsonElement, identity: String = "com.example.game|2|8") = buildJsonObject {
        put("jsonrpc", "2.0"); put("id", id); put("result", tree(identity))
    }.toString()
    private fun tcp(block: (JsonObject, DataOutputStream) -> Unit, test: suspend (Int) -> Unit) {
        val executor = Executors.newSingleThreadExecutor()
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val pending = executor.submit {
                server.accept().use { socket ->
                    socket.soTimeout = 3000
                    val input = DataInputStream(socket.getInputStream())
                    val length = Integer.reverseBytes(input.readInt())
                    require(length in 1..65536)
                    val bytes = ByteArray(length); input.readFully(bytes)
                    block(Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject, DataOutputStream(socket.getOutputStream()))
                }
            }
            try { runBlocking { test(server.localPort) }; pending.get(3, TimeUnit.SECONDS) }
            finally { executor.shutdownNow() }
        }
    }
    private fun send(out: DataOutputStream, text: String, fragmented: Boolean = false) {
        val bytes = text.toByteArray(); out.writeInt(Integer.reverseBytes(bytes.size)); out.flush()
        if (fragmented) { out.write(bytes, 0, 3); out.flush(); Thread.sleep(20); out.write(bytes, 3, bytes.size - 3) }
        else out.write(bytes)
        out.flush()
    }
    @Test fun unityUsesLittleEndianDumpFalseAndAcceptsFragmentedResponses() = tcp({ request, out ->
        assertEquals("Dump", request.getValue("method").jsonPrimitive.content)
        assertEquals(JsonArray(listOf(JsonPrimitive(false))), request.getValue("params"))
        send(out, """{"jsonrpc":"2.0","method":"notice","params":[]}""")
        send(out, response(request.getValue("id")), true)
    }) { port ->
        val result = PocoClient().inspect(PocoConfig(true, port = port), "com.example.game", 2, 8)
        assertEquals("available", result.status); assertTrue(result.bound); assertEquals(2, result.nodes.size)
    }
    @Test fun anotherTaskIdentityCannotDriveAssertions() = tcp({ request, out -> send(out, response(request.getValue("id"), "com.example.game|0|8")) }) { port ->
        val result = PocoClient().inspect(PocoConfig(true, port = port), "com.example.game", 2, 8)
        assertEquals("poco_unbound", result.status); assertFalse(result.bound); assertTrue(result.complete)
    }
    @Test fun responseCorrelationAndOversizedFramesAreRejected() {
        tcp({ _, out -> send(out, response(JsonPrimitive("wrong"))) }) { port ->
            assertFalse(PocoClient().inspect(PocoConfig(true, port = port), "com.example.game", 2, 8).complete)
        }
        tcp({ _, out -> out.writeInt(Integer.reverseBytes(3 * 1024 * 1024)); out.flush() }) { port ->
            assertEquals("poco_connection_or_protocol_error", PocoClient().inspect(PocoConfig(true, port = port)).status)
        }
    }
    @Test fun cocosWebsocketUsesDumpFalseAndIgnoresNotifications() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val request = Json.parseToJsonElement(text).jsonObject
                    assertEquals("dump", request.getValue("method").jsonPrimitive.content)
                    assertEquals(JsonArray(listOf(JsonPrimitive(false))), request.getValue("params"))
                    webSocket.send("""{"jsonrpc":"2.0","method":"notice","params":[]}""")
                    webSocket.send(response(request.getValue("id")))
                }
            }))
            val result = PocoClient().inspect(PocoConfig(true, PocoTransport.CocosWebSocket, server.port), "com.example.game", 2, 8)
            assertTrue(result.bound); assertEquals("available", result.status)
        }
    }
    @Test fun localTimeoutIsReturnedButParentCancellationPropagates() = runBlocking {
        MockWebServer().use { server ->
            repeat(2) { server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {})) }
            val client = PocoClient(); val config = PocoConfig(true, PocoTransport.CocosWebSocket, server.port, 250)
            assertEquals("poco_timeout", client.inspect(config).status)
            try { withTimeout(50) { client.inspect(config.copy(timeoutMs = 5000)) }; fail() }
            catch (_: TimeoutCancellationException) {}
        }
    }
    @Test fun disabledPocoDoesNotConnectAndMalformedTreesAreRejected() = runBlocking {
        assertEquals("poco_disabled", PocoClient().inspect(PocoConfig()).status)
        assertThrows(IllegalStateException::class.java) { PocoClient.flatten(buildJsonObject { put("name", "root") }) }
        assertThrows(IllegalArgumentException::class.java) { PocoClient.flatten(JsonArray((1..4097).map { tree() })) }
        Unit
    }
}
