package app.absentmotion.mcp

import app.absentmotion.platform.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.UUID

class McpMethods(val tools: McpTools)

class JsonRpcError(val code: Int, message: String) : Exception(message)

class McpServer(
    private val port: Int,
    private val token: String,
    private val methods: McpMethods,
    private val cloud: CloudScope? = null,
) {
    private var socket: ServerSocket? = null
    @Volatile private var running = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal val actualPort get() = socket?.localPort ?: 0

    fun start(): Boolean = try {
        val server = ServerSocket(port, 16, InetAddress.getByName(if (cloud == null) "0.0.0.0" else "127.0.0.1"))
        socket = server
        running = true
        scope.launch {
            while (running) {
                try {
                    val client = server.accept()
                    if (cloud == null) scope.launch { serve(client) }
                    else serve(client)
                } catch (e: SocketException) {
                    if (running) Log.w(TAG, "accept failed", e)
                    break
                } catch (e: Exception) {
                    Log.w(TAG, "accept failed", e)
                }
            }
        }
        Log.i(TAG, "listening on $port")
        true
    } catch (e: Exception) {
        Log.w(TAG, "cannot listen on $port", e)
        false
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
        socket = null
        Log.i(TAG, "stopped")
    }

    private class Request(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray)

    private class Response(val status: Int, val reason: String, val contentType: String, val body: ByteArray, val extra: Map<String, String> = emptyMap())

    private fun serve(client: Socket) {
        try {
            client.soTimeout = if (cloud == null) READ_TIMEOUT_MS else 10000
            val input = BufferedInputStream(client.inputStream)
            val out = client.outputStream
            val request = readRequest(input) ?: return
            val response = route(request)
            writeResponse(out, response, request.method == "HEAD")
            out.flush()
        } catch (e: SocketException) {
        } catch (e: Exception) {
            Log.w(TAG, "client failed", e)
        } finally {
            runCatching { client.close() }
        }
    }

    private fun readRequest(input: InputStream): Request? {
        val head = ByteArrayOutputStream()
        var matched = 0
        while (head.size() < MAX_HEAD) {
            val b = input.read()
            if (b < 0) return null
            head.write(b)
            matched = when {
                b == CRLF[matched].code -> matched + 1
                b == CRLF[0].code -> 1
                else -> 0
            }
            if (matched == 4) break
        }
        val lines = head.toString(Charsets.UTF_8.name()).split("\r\n")
        if (lines.isEmpty()) return null
        val parts = lines[0].split(' ')
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val path = parts[1].substringBefore('?')
        val query = parts[1].substringAfter('?', "")
        val headers = HashMap<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        if (query.isNotEmpty()) headers["x-query"] = query
        val chunked = headers["transfer-encoding"]?.lowercase()?.contains("chunked") == true
        val length = headers["content-length"]?.toLongOrNull() ?: 0L
        if (length < 0 || (cloud != null && (chunked || length > 1048576))) return null
        if (!chunked && length > MAX_BODY) return Request(method, path, headers, ByteArray(0))
        val body = if (chunked) readChunked(input) else readExactly(input, length.toInt())
        return Request(method, path, headers, body ?: ByteArray(0))
    }

    private fun readExactly(input: InputStream, count: Int): ByteArray? {
        val out = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = input.read(out, read, count - read)
            if (n < 0) return null
            read += n
        }
        return out
    }

    private fun readChunked(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        while (true) {
            val line = readLine(input) ?: return null
            val size = line.trim().substringBefore(';').toIntOrNull(16) ?: return null
            if (size <= 0) { readLine(input); break }
            if (out.size() + size > MAX_BODY) return null
            val chunk = readExactly(input, size) ?: return null
            out.write(chunk)
            readLine(input)
        }
        return out.toByteArray()
    }

    private fun readLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        while (out.size() < 4096) {
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else out.toString(Charsets.UTF_8.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun route(request: Request): Response {
        if (cloud != null) {
            if (!running || !cloud.active() || request.method != "POST" || request.path != "/mcp" ||
                "origin" in request.headers || "x-query" in request.headers ||
                !constantTimeEquals(request.headers["authorization"].orEmpty(), "Bearer $token")
            ) return Response(401, "Unauthorized", "application/json", error(null, -32001, "unauthorized").toByteArray())
            val raw = request.body.toString(Charsets.UTF_8).trim()
            if (!raw.startsWith("{")) return Response(400, "Bad Request", "application/json", error(null, -32600, "single calls only").toByteArray())
        }
        if (request.method == "OPTIONS") {
            return Response(204, "No Content", "text/plain", ByteArray(0), cors())
        }
        if (request.path == "/" && request.method == "GET") {
            return Response(200, "OK", "text/plain; charset=utf-8", page().toByteArray(Charsets.UTF_8), cors())
        }
        if (request.path != "/mcp" && request.path != "/" && request.path != "/messages") {
            return Response(404, "Not Found", "text/plain; charset=utf-8", "not found\n".toByteArray(), cors())
        }
        if (!authorized(request)) {
            return Response(401, "Unauthorized", "application/json", error(null, -32001, "unauthorized: send Authorization: Bearer <token>").toByteArray(), cors() + ("WWW-Authenticate" to "Bearer realm=\"AbsentMotion\""))
        }
        if (request.method == "GET") {
            return Response(405, "Method Not Allowed", "text/plain; charset=utf-8", "use POST /mcp with JSON-RPC\n".toByteArray(), cors() + ("Allow" to "POST, OPTIONS"))
        }
        if (request.method != "POST") {
            return Response(405, "Method Not Allowed", "text/plain; charset=utf-8", "use POST /mcp with JSON-RPC\n".toByteArray(), cors() + ("Allow" to "POST, OPTIONS"))
        }
        val body = request.body.toString(Charsets.UTF_8).trim()
        if (body.isEmpty()) return Response(400, "Bad Request", "application/json", error(null, -32700, "empty body").toByteArray(), cors())
        if (body.startsWith("[")) {
            val batch = runCatching { JSONArray(body) }.getOrNull()
                ?: return Response(400, "Bad Request", "application/json", error(null, -32700, "bad json").toByteArray(), cors())
            val replies = JSONArray()
            for (i in 0 until batch.length()) {
                val one = batch.optJSONObject(i) ?: continue
                handle(one)?.let { replies.put(it) }
            }
            if (replies.length() == 0) return Response(202, "Accepted", "application/json", ByteArray(0), cors())
            return Response(200, "OK", "application/json", replies.toString().toByteArray(Charsets.UTF_8), cors())
        }
        val message = runCatching { JSONObject(body) }.getOrNull()
            ?: return Response(400, "Bad Request", "application/json", error(null, -32700, "bad json").toByteArray(), cors())
        val reply = handle(message) ?: return Response(202, "Accepted", "application/json", ByteArray(0), cors())
        return Response(200, "OK", "application/json", reply.toString().toByteArray(Charsets.UTF_8), cors())
    }

    private fun authorized(request: Request): Boolean {
        if (token.isEmpty()) return true
        val header = request.headers["authorization"] ?: ""
        val presented = when {
            header.startsWith("Bearer ", ignoreCase = true) -> header.substring(7).trim()
            request.headers["x-mcp-token"]?.isNotBlank() == true -> request.headers.getValue("x-mcp-token").trim()
            request.headers["x-query"]?.contains("token=") == true -> java.net.URLDecoder.decode(request.headers.getValue("x-query").substringAfter("token=").substringBefore('&'), "UTF-8")
            else -> ""
        }
        return presented.isNotEmpty() && constantTimeEquals(presented, token)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var result = 0
        for (i in a.indices) result = result or (a[i].code xor b[i].code)
        return result == 0
    }

    internal fun hostedCall(request: JSONObject): JSONObject? {
        if (cloud?.active() != true || request.optString("jsonrpc") != "2.0") return null
        return handle(request)
    }

    private fun handle(request: JSONObject): JSONObject? = try {
        val id = request.opt("id")?.takeIf { it != JSONObject.NULL }
        when (request.optString("method")) {
            "ping" -> result(id, JSONObject())
            "initialize" -> result(id, initialize(request))
            "notifications/initialized", "notifications/cancelled" -> null
            "tools/list" -> result(id, JSONObject().put("tools", methods.tools.descriptors(cloud)))
            "tools/call" -> {
                val params = request.optJSONObject("params") ?: JSONObject()
                result(id, call(params))
            }
            "resources/list" -> result(id, JSONObject().put("resources", JSONArray()))
            "prompts/list" -> result(id, JSONObject().put("prompts", JSONArray()))
            else -> if (id == null) null else errorObject(id, -32601, "method not found")
        }
    } catch (e: JsonRpcError) {
        val id = request.opt("id")?.takeIf { it != JSONObject.NULL }
        errorObject(id, e.code, e.message ?: "error")
    } catch (e: Exception) {
        Log.w(TAG, "bad request", e)
        val id = request.opt("id")?.takeIf { it != JSONObject.NULL }
        errorObject(id, -32700, "bad request")
    }

    private fun initialize(request: JSONObject): JSONObject {
        val asked = request.optJSONObject("params")?.optString("protocolVersion")?.takeIf { it.isNotBlank() } ?: PROTOCOL_VERSION
        val chosen = if (asked in SUPPORTED) asked else PROTOCOL_VERSION
        return JSONObject()
            .put("protocolVersion", chosen)
            .put("capabilities", JSONObject().put("tools", JSONObject()))
            .put("serverInfo", JSONObject().put("name", SERVER_NAME).put("version", app.absentmotion.BuildConfig.VERSION_NAME))
            .put("instructions", "Inspect the open project with project_info and layers_list. For a music edit, inspect source frames and select accents from beats_analyze. Use keyframes_batch to coordinate layers in one undo step. Put easing on the destination key. Check the lead-in, hit and recovery with frame_preview using timesMs before exporting.")
    }

    private fun call(params: JSONObject): JSONObject {
        val name = params.optString("name")
        val args = if (params.has("arguments")) params.optJSONObject("arguments")
            ?: throw JsonRpcError(-32602, "arguments must be an object") else JSONObject()
        val started = System.nanoTime()
        return try {
            val content = runBlocking { methods.tools.dispatch(name, args, cloud) }
            Log.i(TAG, "$name ok in ${(System.nanoTime() - started) / 1_000_000} ms")
            JSONObject()
                .put("content", content)
                .put("isError", false)
        } catch (e: JsonRpcError) {
            throw e
        } catch (e: ToolStop) {
            JSONObject().put("content", JSONArray().put(textBlock(e.message ?: "failed"))).put("isError", true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = e.message?.takeIf { it.isNotBlank() } ?: e.toString()
            Log.w(TAG, "$name failed: $message", e)
            JSONObject()
                .put("content", JSONArray().put(textBlock(message.take(2000))))
                .put("isError", true)
        }
    }

    private fun result(id: Any?, value: JSONObject): JSONObject = JSONObject()
        .put("jsonrpc", "2.0")
        .put("id", id ?: JSONObject.NULL)
        .put("result", value)

    private fun errorObject(id: Any?, code: Int, message: String): JSONObject = JSONObject()
        .put("jsonrpc", "2.0")
        .put("id", id ?: JSONObject.NULL)
        .put("error", JSONObject().put("code", code).put("message", message))

    private fun error(id: Any?, code: Int, message: String): String = errorObject(id, code, message).toString()

    private fun writeResponse(out: OutputStream, response: Response, headOnly: Boolean) {
        val head = buildString {
            append("HTTP/1.1 ").append(response.status).append(' ').append(response.reason).append("\r\n")
            append("Content-Type: ").append(response.contentType).append("\r\n")
            append("Content-Length: ").append(response.body.size).append("\r\n")
            append("Connection: close\r\n")
            for ((k, v) in response.extra) append(k).append(": ").append(v).append("\r\n")
            append("\r\n")
        }
        out.write(head.toByteArray(Charsets.US_ASCII))
        if (!headOnly && response.body.isNotEmpty()) out.write(response.body)
    }

    private fun cors(): Map<String, String> = if (cloud != null) emptyMap() else mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Headers" to "Authorization, Content-Type, X-MCP-Token",
        "Access-Control-Allow-Methods" to "POST, GET, OPTIONS",
    )

    private fun page(): String = buildString {
        append("AbsentMotion MCP server\n\n")
        append("Endpoint: POST /mcp (JSON-RPC 2.0, Streamable HTTP)\n")
        append("Auth: Authorization: Bearer <token>\n")
        append("Tools: ").append(methods.tools.descriptors().length()).append("\n\n")
        append("Example:\n")
        append("curl -s http://<this-device-ip>:").append(port).append("/mcp -H 'Authorization: Bearer <token>' -H 'Content-Type: application/json' -d '{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}'\n")
    }

    companion object {
        private const val TAG = "AMMcp"
        const val PROTOCOL_VERSION = "2024-11-05"
        val SUPPORTED = setOf("2024-11-05", "2025-03-26", "2025-06-18")
        const val SERVER_NAME = "absentmotion"
        const val READ_TIMEOUT_MS = 60_000
        const val MAX_HEAD = 64 shl 10
        const val MAX_BODY = 4 shl 20
        private const val CRLF = "\r\n\r\n"

        fun newToken(): String = UUID.randomUUID().toString().replace("-", "").take(24)
    }
}
