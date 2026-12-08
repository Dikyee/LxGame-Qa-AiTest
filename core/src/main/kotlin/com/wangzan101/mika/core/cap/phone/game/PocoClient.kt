package com.wangzan101.mika.core.cap.phone.game

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.*
import okio.ByteString
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Reads only Dump/dump. It never exposes eval, call, arbitrary methods or remote input injection. */
class PocoClient(private val http: OkHttpClient = OkHttpClient.Builder().build()) {
    suspend fun inspect(config: PocoConfig, packageName: String? = null, displayId: Int = -1, taskId: Int = -1): PocoSnapshot {
        config.validate()
        val at = System.nanoTime() / 1_000_000
        if (!config.enabled) return PocoSnapshot("poco_disabled", at)
        return try {
            val id = UUID.randomUUID().toString()
            val request = buildJsonObject {
                put("jsonrpc", "2.0"); put("id", id)
                put("method", if (config.transport == PocoTransport.UnityTcp) "Dump" else "dump")
                put("params", JsonArray(listOf(JsonPrimitive(false))))
            }.toString()
            val raw = if (config.transport == PocoTransport.UnityTcp) tcp(config, request) else websocket(config, request)
            val response = Json.parseToJsonElement(raw) as? JsonObject ?: error("poco_response")
            require((response["id"] as? JsonPrimitive)?.content == id && response["error"].let { it == null || it is JsonNull }) { "poco_rpc" }
            val nodes = flatten(response["result"] ?: error("poco_result"))
            val expected = "$packageName|$displayId|$taskId"
            val markers = nodes.filter { it.name == config.identityNode }
            val bound = packageName != null && displayId >= 0 && taskId >= 0 && markers.size == 1 &&
                (markers.single().attrs["text"] as? JsonPrimitive)?.content == expected
            PocoSnapshot(if (bound) "available" else "poco_unbound", at, nodes, complete = true, bound = bound)
        } catch (e: CancellationException) { throw e }
        catch (_: java.net.SocketTimeoutException) { currentCoroutineContext().ensureActive(); PocoSnapshot("poco_timeout", at) }
        catch (_: Exception) { currentCoroutineContext().ensureActive(); PocoSnapshot("poco_connection_or_protocol_error", at) }
    }
    private suspend fun tcp(config: PocoConfig, request: String): String = withContext(Dispatchers.IO) {
        Socket().use { socket ->
            val deadline = System.nanoTime() + config.timeoutMs * 1_000_000L
            socket.soTimeout = config.timeoutMs
            socket.connect(InetSocketAddress("127.0.0.1", config.port), config.timeoutMs)
            val bytes = request.toByteArray(Charsets.UTF_8)
            val out = DataOutputStream(socket.getOutputStream())
            // Official Poco SimpleProtocolFilter uses native int framing (little endian on Android/Unity).
            out.writeInt(Integer.reverseBytes(bytes.size)); out.write(bytes); out.flush()
            val input = DataInputStream(socket.getInputStream())
            var messages = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                val remaining = (deadline - System.nanoTime()) / 1_000_000
                if (remaining <= 0) throw java.net.SocketTimeoutException()
                socket.soTimeout = remaining.toInt().coerceAtLeast(1)
                val size = Integer.reverseBytes(input.readInt()); require(size in 1..MAX_BYTES) { "poco_size" }
                val result = ByteArray(size); input.readFully(result)
                currentCoroutineContext().ensureActive()
                val text = result.toString(Charsets.UTF_8)
                if (!notification(text)) return@withContext text
                require(++messages <= 16) { "poco_notifications" }
            }
            @Suppress("UNREACHABLE_CODE") error("poco_response")
        }
    }
    private suspend fun websocket(config: PocoConfig, request: String): String = withTimeoutOrNull(config.timeoutMs.toLong()) {
        suspendCancellableCoroutine { continuation ->
            val completed = AtomicBoolean(false); var notifications = 0
            fun fail(t: Throwable) { if (completed.compareAndSet(false, true)) continuation.resumeWith(Result.failure(t)) }
            val client = http.newBuilder().readTimeout(config.timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .connectTimeout(config.timeoutMs.toLong(), TimeUnit.MILLISECONDS).build()
            val socket = client.newWebSocket(Request.Builder().url("ws://127.0.0.1:${config.port}/").build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(request) }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.toByteArray().size > MAX_BYTES) fail(IllegalArgumentException("poco_size"))
                    else if (notification(text)) {
                        if (++notifications <= 16) return
                        fail(IllegalArgumentException("poco_notifications"))
                    } else if (completed.compareAndSet(false, true)) continuation.resume(text)
                    // One-shot read: release immediately even if the SDK ignores close handshakes.
                    webSocket.cancel()
                }
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) { onMessage(webSocket, bytes.utf8()) }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    fail(t)
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    fail(IllegalStateException("poco_closed"))
                }
            })
            continuation.invokeOnCancellation { completed.set(true); socket.cancel() }
        }
    } ?: throw java.net.SocketTimeoutException()
    companion object {
        private const val MAX_BYTES = 2 * 1024 * 1024
        private fun notification(text: String): Boolean = runCatching {
            val value = Json.parseToJsonElement(text) as? JsonObject
            value != null && "method" in value && "id" !in value
        }.getOrDefault(false)
        fun flatten(root: JsonElement): List<GameNode> {
            val nodes = mutableListOf<GameNode>()
            fun visit(value: JsonElement, parent: String, index: Int, depth: Int) {
                require(depth <= 80 && nodes.size < 4096) { "poco_tree_limit" }
                val n = value as? JsonObject ?: error("poco_node")
                val attrs = (n["payload"] ?: n["attrs"]) as? JsonObject ?: error("poco_attrs")
                val name = (n["name"] as? JsonPrimitive)?.content ?: (attrs["name"] as? JsonPrimitive)?.content ?: error("poco_name")
                require(name.length <= 120 && attrs.toString().length <= 16000) { "poco_attribute_limit" }
                val path = "$parent/${name.replace("/", "_")}[$index]"
                require(path.length <= 1000) { "poco_path" }
                nodes += GameNode(path, name, attrs)
                val children = n["children"]
                require(children == null || children is JsonArray) { "poco_children" }
                (children as? JsonArray)?.forEachIndexed { i, child -> visit(child, path, i, depth + 1) }
            }
            if (root is JsonArray) root.forEachIndexed { i, node -> visit(node, "", i, 0) } else visit(root, "", 0, 0)
            require(nodes.isNotEmpty()) { "poco_empty" }
            return nodes
        }
    }
}
