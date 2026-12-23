package app.absentmotion.mcp

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

internal object HostedKey {
    private const val alias = "am-hosted-device-v1"
    private fun file(context: Context) = java.io.File(context.noBackupFilesDir, alias)
    fun exists(context: Context) = file(context).isFile
    fun forget(context: Context) {
        file(context).delete()
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
    }
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val saved = store.getKey(alias, null) as? SecretKey
        if (saved != null) return saved
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return generator.generateKey()
    }
    fun resolve(context: Context, input: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        if (input.isNotEmpty()) {
            require(input.length in 32..512 && input.all { it.code in 33..126 })
            cipher.init(Cipher.ENCRYPT_MODE, key())
            require(cipher.iv.size == 12)
            file(context).writeBytes(cipher.iv + cipher.doFinal(input.toByteArray()))
            return input
        }
        val bytes = file(context).readBytes()
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        return String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }
}

internal class HostedLink(
    private val server: McpServer,
    private val key: String,
    private val status: (String, Boolean, Boolean) -> Unit
) : WebSocketListener() {
    companion object {
        const val HOST = "absentmotion-relay.onrender.com"
        private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .connectTimeout(20, TimeUnit.SECONDS).readTimeout(95, TimeUnit.SECONDS)
            .pingInterval(25, TimeUnit.SECONDS).build()
    }
    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)
    @Volatile private var socket: WebSocket? = null
    private var delay = 2L
    private var stopped = false
    private val retry = Runnable { open() }

    fun open() {
        if (stopped) return
        status("Connecting to Render. A sleeping server may take a minute.", false, false)
        val request = Request.Builder().url("wss://$HOST/device")
            .header("Authorization", "Bearer $key").build()
        socket = http.newWebSocket(request, this)
    }

    fun stop() {
        stopped = true
        main.removeCallbacks(retry)
        val old = socket
        socket = null
        old?.cancel()
    }

    override fun onOpen(webSocket: WebSocket, response: Response) {
        main.post {
            if (socket === webSocket) {
                delay = 2
                status("Connected to Render", true, false)
            }
        }
    }

    private fun lost(ws: WebSocket, code: Int?) {
        main.post {
            if (socket !== ws || stopped) return@post
            socket = null
            if (code == 401 || code == 403) {
                status("Render rejected DEVICE_KEY. Check the saved key.", false, true)
                return@post
            }
            val reason = when (code) {
                409 -> "Another phone session is connected"
                null -> "Connection interrupted"
                else -> "HTTP $code"
            }
            status("$reason. Retrying in ${delay}s", false, false)
            main.postDelayed(retry, delay * 1000)
            delay = (delay * 2).coerceAtMost(30L)
        }
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        lost(webSocket, response?.code)
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        webSocket.close(1000, null)
        lost(webSocket, null)
    }

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
        lost(webSocket, null)
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        if (webSocket !== socket) return
        val packet = runCatching { JSONObject(text) }.getOrNull() ?: return
        val ticket = packet.optString("ticket")
        if (!ticket.matches(Regex("[a-f0-9]{32}"))) return
        val rpc = packet.optJSONObject("request") ?: return
        fun send(reply: JSONObject) {
            if (socket === webSocket) {
                val out = JSONObject().put("ticket", ticket).put("response", reply).toString()
                if (!webSocket.send(out)) webSocket.cancel()
            }
        }
        if (!busy.compareAndSet(false, true)) {
            send(JSONObject().put("jsonrpc", "2.0").put("id", rpc.opt("id") ?: JSONObject.NULL)
                .put("error", JSONObject().put("code", -32002).put("message", "Previous phone command still running")))
            return
        }
        kotlin.concurrent.thread(isDaemon = true, name = "HostedMcp") {
            try {
                if (socket === webSocket) server.hostedCall(rpc)?.let { send(it) }
            } finally {
                busy.set(false)
            }
        }
    }
}
