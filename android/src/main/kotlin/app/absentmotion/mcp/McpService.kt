package app.absentmotion.mcp

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.absentmotion.R
import app.absentmotion.ui.theme.Am
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

class McpService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == StopCloud) {
            PhoneTunnel.current?.close()
            if (!McpRuntime.running) {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val port = if (intent?.action == StopCloud) McpRuntime.boundPort else intent?.getIntExtra(Port, 0) ?: 0
        if (port == 0 && PhoneTunnel.current == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            NotificationManagerCompat.from(this).createNotificationChannel(
                NotificationChannelCompat.Builder(Channel, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(getString(R.string.mcp_server)).build(),
            )
            val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
                PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            val notification = NotificationCompat.Builder(this, Channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(R.string.mcp_server))
                .setContentText(when {
                    port != 0 -> getString(R.string.mcp_status_running, port)
                    PhoneTunnel.current?.fullControl == true -> getString(R.string.am_cloud_full_active)
                    else -> getString(R.string.am_cloud_busy)
                })
                .apply {
                    if (port == 0) addAction(R.drawable.ic_notification, getString(R.string.am_cloud_stop),
                        PendingIntent.getService(this@McpService, 1, Intent(this@McpService, McpService::class.java).setAction(StopCloud),
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                }
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(open)
                .build()
            if (Build.VERSION.SDK_INT >= 29) startForeground(NotificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(NotificationId, notification)
        } catch (e: Exception) {
            PhoneTunnel.current?.close()
            PhoneTunnel.message = R.string.am_cloud_error
            android.util.Log.w("AMMcp", "mcp service could not enter the foreground", e)
            stopSelf()
        }
        return if (port == 0) START_NOT_STICKY else START_STICKY
    }

    override fun onDestroy() {
        PhoneTunnel.current?.close()
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    companion object {
        private const val StopCloud = "app.absentmotion.STOP_CLOUD"
        const val Channel = "mcp"
        const val NotificationId = 7102
        const val Port = "port"
    }
}

object McpKeepAlive {
    @androidx.compose.runtime.Composable
    fun CloudControls() {
        val context = androidx.compose.ui.platform.LocalContext.current
        if (!java.io.File(context.applicationInfo.nativeLibraryDir, "libamcloud.so").isFile) return
        var edit by remember { mutableStateOf(false) }
        var preview by remember { mutableStateOf(false) }
        var saved by remember { mutableStateOf(HostedKey.exists(context)) }
        var hosted by remember { mutableStateOf(saved) }
        var deviceInput by remember { mutableStateOf("") }
        var relay by remember { mutableStateOf(false) }
        var full by remember { mutableStateOf(false) }
        val tunnel = PhoneTunnel.current
        var copied by remember(tunnel) { mutableStateOf(false) }
        fun copy(value: String) {
            val clip = android.content.ClipData.newPlainText("AbsentMotion", value)
            if (Build.VERSION.SDK_INT >= 33) {
                clip.description.extras = android.os.PersistableBundle().apply {
                    putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(clip)
            copied = true
        }
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.am_cloud_title), color = Am.Navy)
            if (tunnel == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(hosted, { hosted = it })
                    Text("Hosted MCP · Render", color = Am.Navy)
                }
                if (hosted) {
                    Text(HostedLink.HOST, color = Am.HomeMid)
                    Text("This server can access enabled tools. Use only your own Render device key.", color = Am.HomeMid)
                    if (saved) {
                        Button(onClick = {
                            runCatching { HostedKey.forget(context) }
                            saved = HostedKey.exists(context)
                            deviceInput = ""
                        }) { Text("Forget device key") }
                    } else {
                        androidx.compose.material3.OutlinedTextField(
                            value = deviceInput, onValueChange = { deviceInput = it.trim().take(512) },
                            singleLine = true, label = { Text("DEVICE_KEY") },
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Password)
                        )
                    }
                } else Text(stringResource(R.string.am_cloud_note), color = Am.HomeMid)
                if (PhoneTunnel.message == R.string.am_cloud_error && PhoneTunnel.lastFailure.isNotEmpty()) Text(PhoneTunnel.lastFailure, color = Am.HomeMid)
                if (PhoneTunnel.message != 0) Text(stringResource(PhoneTunnel.message), color = Am.HomeMid)
                if (!hosted) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(relay, { relay = it })
                    Text("Use localhost.run instead of Cloudflare", color = Am.Navy)
                }
                if (!hosted && relay) Text("localhost.run handles HTTPS and can see your session key and project data. Use a test project.", color = Am.HomeMid)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(full, { full = it })
                    Text(stringResource(R.string.am_cloud_full), color = Am.Navy)
                }
                if (full) Text(stringResource(R.string.am_cloud_full_warning), color = Am.HomeMid)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(full || edit, { edit = it }, enabled = !full)
                    Text(stringResource(R.string.am_cloud_edit), color = Am.Navy)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(full || preview, { preview = it }, enabled = !full)
                    Text(stringResource(R.string.am_cloud_preview), color = Am.Navy)
                }
                Button(onClick = {
                    val bridge = McpRuntime.currentBridge()
                    if (bridge == null) PhoneTunnel.message = R.string.am_cloud_error
                    else if (PhoneTunnel.current == null) {
                        val key = if (hosted) runCatching { HostedKey.resolve(context, deviceInput) }.getOrNull() else null
                        if (hosted && key == null) {
                            PhoneTunnel.lastFailure = "Enter a valid DEVICE_KEY or forget and replace the saved key."
                            PhoneTunnel.message = R.string.am_cloud_error
                        } else {
                            if (hosted) saved = true
                            deviceInput = ""
                            PhoneTunnel(context.applicationContext, edit, preview, full, relay && !hosted, key, bridge).begin()
                        }
                    }
                    full = false
                    edit = false
                    preview = false
                }) { Text(stringResource(R.string.am_cloud_start)) }
            } else {
                if (tunnel.fullControl && tunnel.hostname.isNotEmpty()) Text(stringResource(R.string.am_cloud_full_active), color = Am.Navy)
                Button(onClick = { PhoneTunnel.disconnect() }) { Text(stringResource(R.string.am_cloud_stop)) }
                if (tunnel.hosted) {
                    Text(tunnel.stage, color = Am.HomeMid)
                    Text(HostedLink.HOST, color = Am.Navy)
                } else if (tunnel.hostname.isEmpty()) {
                    Text((if (tunnel.relay) "Connecting to localhost.run" else stringResource(R.string.am_cloud_connecting)) + " (${tunnel.attempt}/2) · ${tunnel.seconds}s", color = Am.HomeMid)
                    Text(tunnel.stage, color = Am.HomeMid)
                } else {
                    Text(stringResource(if (tunnel.fullControl) R.string.am_cloud_full_ready else R.string.am_cloud_ready), color = Am.HomeMid)
                    Text(tunnel.hostname, color = Am.Navy)
                    Button(onClick = { copy(tunnel.hostname) }) { Text(stringResource(R.string.am_cloud_host)) }
                    Button(onClick = { copy(tunnel.secret) }) { Text(stringResource(R.string.am_cloud_secret)) }
                    if (copied) Text(stringResource(R.string.am_cloud_copied), color = Am.HomeMid)
                }
            }
        }
    }

    fun start(context: Context, port: Int) {
        try {
            ContextCompat.startForegroundService(context, Intent(context, McpService::class.java).putExtra(McpService.Port, port))
        } catch (e: Exception) {
            if (port == 0) {
                PhoneTunnel.current?.close()
                PhoneTunnel.message = R.string.am_cloud_error
            }
            android.util.Log.w("AMMcp", "cannot start the mcp foreground service", e)
        }
    }

    fun stop(context: Context) {
        PhoneTunnel.current?.close()
        runCatching { context.stopService(Intent(context, McpService::class.java)) }
    }
}

private class PhoneTunnel(val app: Context, edit: Boolean, preview: Boolean, val fullControl: Boolean, val relay: Boolean, deviceKey: String?, bridge: McpBridge) {
    private val permission = CloudScope(edit, preview, fullControl)
    private val closed get() = !permission.active()
    val secret = McpServer.newToken() + McpServer.newToken()
    private val server = McpServer(0, secret, McpMethods(McpTools(bridge)), permission)
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    var attempt by mutableStateOf(0)
        private set
    var stage by mutableStateOf("")
        private set
    var seconds by mutableStateOf(75)
        private set
    private var deadline = 0L
    private val tick = object : Runnable {
        override fun run() {
            if (closed || current !== this@PhoneTunnel || hostname.isNotEmpty()) return
            seconds = ((deadline - android.os.SystemClock.uptimeMillis() + 999) / 1000).toInt().coerceIn(0, 75)
            if (seconds > 0) main.postDelayed(this, 1000L)
        }
    }
    val hosted = deviceKey != null
    private val link = deviceKey?.let { key ->
        HostedLink(server, key) { detail, connected, failed ->
            if (!closed && current === this) {
                stage = detail
                hostname = if (connected) HostedLink.HOST else ""
                if (failed) finish(R.string.am_cloud_error)
            }
        }
    }
    private val startupTimeout = Runnable { failed(attempt) }

    private fun report(id: Int, detail: String) {
        main.post {
            if (!closed && current === this && attempt == id && hostname.isEmpty()) stage = detail
        }
    }
    private var child: Process? = null
    var hostname by mutableStateOf("")
        private set

    private fun finish(reason: Int) {
        if (current === this) {
            close()
            lastFailure = if (reason == R.string.am_cloud_error) stage else ""
            message = reason
            if (McpRuntime.running) McpKeepAlive.start(app, McpRuntime.boundPort) else app.stopService(Intent(app, McpService::class.java))
        }
    }

    @Synchronized
    fun close() {
        permission.stop()
        link?.stop()
        if (current === this) current = null
        main.removeCallbacks(startupTimeout)
        main.removeCallbacks(tick)
        server.stop()
        child?.destroyForcibly()
        child = null
    }

    @Synchronized
    private fun launchProcess(): Process? {
        if (closed) return null
        val binary = java.io.File(app.applicationInfo.nativeLibraryDir, if (relay) "libamrelay.so" else "libamcloud.so")
        val builder = if (relay) ProcessBuilder(binary.absolutePath, server.actualPort.toString())
        else ProcessBuilder(binary.absolutePath, "tunnel", "--no-autoupdate",
            "--metrics", "127.0.0.1:0", "--url", "http://127.0.0.1:" + server.actualPort)
        if (!relay && attempt == 2) builder.command().addAll(2, listOf("--protocol", "http2"))
        builder.environment()["HOME"] = app.cacheDir.absolutePath
        builder.environment()["TMPDIR"] = app.cacheDir.absolutePath
        builder.environment()["GODEBUG"] = "netdns=cgo"
        return builder.directory(app.cacheDir).redirectErrorStream(true).start().also { child = it }
    }

    fun begin() {
        lastFailure = ""
        message = 0
        current = this
        McpKeepAlive.start(app, 0)
        if (closed) return
        if (link != null) link.open() else startAttempt()
    }

    private fun failed(id: Int) {
        if (closed || current !== this || id != attempt) return
        if (hostname.isNotEmpty() || id >= 2) {
            finish(R.string.am_cloud_error)
            return
        }
        main.removeCallbacks(startupTimeout)
        main.removeCallbacks(tick)
        synchronized(this) {
            child?.destroyForcibly()
            child = null
            startAttempt()
        }
    }

    private var serverReady = false

    @Synchronized
    private fun startAttempt() {
        val id = attempt + 1
        attempt = id
        stage = if (relay) "Opening SSH tunnel on port 22" else if (id == 2) "Retrying over HTTP/2" else "Starting tunnel"
        seconds = 75
        deadline = android.os.SystemClock.uptimeMillis() + 75000L
        main.post(tick)
        main.postDelayed(startupTimeout, 75000L)
        kotlin.concurrent.thread(isDaemon = true, name = "AMCloud") {
            try {
                val tunnel = synchronized(this) {
                    if (closed || id != attempt) return@thread
                    if (!serverReady && !server.start()) {
                        main.post { finish(R.string.am_cloud_error) }
                        return@thread
                    }
                    serverReady = true
                    launchProcess() ?: return@thread
                }
                report(id, if (relay) "Waiting for localhost.run hostname" else "Waiting for a Cloudflare hostname")
                var checking = false
                val pattern = Regex("""https://([a-z0-9-]+\.trycloudflare\.com)\b""")
                val relayHost = Regex("""[a-z0-9][a-z0-9-]{0,62}\.(?:app\.)?lhr\.life""")
                tunnel.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (closed) break
                        if (checking) continue
                        val host = if (relay) {
                            if (line.contains("host key mismatch")) report(id, "SSH host identity changed")
                            if (line.contains("dial tcp")) report(id, "Cannot reach localhost.run on port 22")
                            val event = runCatching { org.json.JSONObject(line) }.getOrNull() ?: continue
                            if (event.optString("type") == "run.localhost.tunnel.denied") {
                                report(id, "localhost.run refused the tunnel")
                                break
                            }
                            if (event.optString("type") != "run.localhost.tunnel.registered") continue
                            val address = event.optJSONObject("data")?.optString("address") ?: continue
                            if (!relayHost.matches(address)) continue
                            address
                        } else pattern.find(line)?.groupValues?.get(1) ?: continue
                        checking = true
                        report(id, "Checking public DNS and HTTPS")
                        verify(tunnel, host, id)
                    }
                }
            } catch (e: Exception) {
                report(id, "Tunnel startup failed (${e.javaClass.simpleName})")
            } finally {
                main.post { failed(id) }
            }
        }
    }

    private fun verify(process: Process, host: String, id: Int) {
        kotlin.concurrent.thread(isDaemon = true, name = "AMCloudCheck") {
            while (!closed && process.isAlive) {
                val problem = probe(host)
                if (problem == null) {
                    main.post {
                        if (!closed && current === this && attempt == id && process.isAlive) {
                            main.removeCallbacks(startupTimeout)
                            main.removeCallbacks(tick)
                            hostname = host
                        }
                    }
                    return@thread
                }
                report(id, problem)
                Thread.sleep(4000L)
            }
        }
    }

    private fun probe(host: String): String? {
        return try {
            val conn = java.net.URL("https://$host/mcp").openConnection() as java.net.HttpURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.useCaches = false
                conn.connectTimeout = if (relay) 9000 else 4000
                conn.readTimeout = if (relay) 12000 else 4000
                conn.requestMethod = "GET"
                val status = conn.responseCode
                if (status != 401) return "Public endpoint returned HTTP $status"
                val error = conn.errorStream ?: return "HTTP 401 without an MCP response body"
                val body = ByteArray(1024)
                var count = 0
                error.use {
                    while (count < body.size) {
                        val n = it.read(body, count, body.size - count)
                        if (n <= 0) break
                        count += n
                    }
                }
                if (String(body, 0, count, Charsets.UTF_8).contains("-32001")) null
                else "HTTP 401 from an unrecognized endpoint"
            } finally {
                conn.disconnect()
            }
        } catch (_: java.net.UnknownHostException) {
            "DNS could not resolve the tunnel hostname"
        } catch (_: java.net.SocketTimeoutException) {
            "Public endpoint timed out"
        } catch (_: javax.net.ssl.SSLException) {
            "TLS handshake failed"
        } catch (e: Exception) {
            "Public check failed (${e.javaClass.simpleName})"
        }
    }

    companion object {
        var current by mutableStateOf<PhoneTunnel?>(null)
        var message by mutableStateOf(0)
        var lastFailure by mutableStateOf("")
        fun disconnect() {
            current?.finish(R.string.am_cloud_stopped)
        }
    }
}
