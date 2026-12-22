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
                Text(stringResource(R.string.am_cloud_note), color = Am.HomeMid)
                if (PhoneTunnel.message != 0) Text(stringResource(PhoneTunnel.message), color = Am.HomeMid)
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
                    else if (PhoneTunnel.current == null) PhoneTunnel(context.applicationContext, edit, preview, full, bridge).begin()
                    full = false
                    edit = false
                    preview = false
                }) { Text(stringResource(R.string.am_cloud_start)) }
            } else {
                if (tunnel.fullControl) Text(stringResource(R.string.am_cloud_full_active), color = Am.Navy)
                Button(onClick = { PhoneTunnel.disconnect() }) { Text(stringResource(R.string.am_cloud_stop)) }
                if (tunnel.hostname.isEmpty()) Text(stringResource(R.string.am_cloud_connecting), color = Am.HomeMid)
                else {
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

private class PhoneTunnel(val app: Context, edit: Boolean, preview: Boolean, val fullControl: Boolean, bridge: McpBridge) {
    private val permission = CloudScope(edit, preview, fullControl)
    private val closed get() = !permission.active()
    val secret = McpServer.newToken() + McpServer.newToken()
    private val server = McpServer(0, secret, McpMethods(McpTools(bridge)), permission)
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val startupTimeout = Runnable { if (hostname.isEmpty()) finish(R.string.am_cloud_error) }
    private var child: Process? = null
    var hostname by mutableStateOf("")
        private set

    private fun finish(reason: Int) {
        if (current === this) {
            close()
            message = reason
            if (McpRuntime.running) McpKeepAlive.start(app, McpRuntime.boundPort) else app.stopService(Intent(app, McpService::class.java))
        }
    }

    @Synchronized
    fun close() {
        permission.stop()
        if (current === this) current = null
        main.removeCallbacks(startupTimeout)
        server.stop()
        child?.destroyForcibly()
        child = null
    }

    @Synchronized
    private fun launchProcess(): Process? {
        if (closed) return null
        val binary = java.io.File(app.applicationInfo.nativeLibraryDir, "libamcloud.so")
        val builder = ProcessBuilder(binary.absolutePath, "tunnel", "--no-autoupdate",
            "--metrics", "127.0.0.1:0", "--url", "http://127.0.0.1:" + server.actualPort)
        builder.environment()["HOME"] = app.cacheDir.absolutePath
        builder.environment()["TMPDIR"] = app.cacheDir.absolutePath
        builder.environment()["GODEBUG"] = "netdns=cgo"
        return builder.directory(app.cacheDir).redirectErrorStream(true).start().also { child = it }
    }

    fun begin() {
        message = 0
        current = this
        McpKeepAlive.start(app, 0)
        if (closed) return
        main.postDelayed(startupTimeout, 75000L)
        kotlin.concurrent.thread(isDaemon = true, name = "AMCloud") {
            try {
                synchronized(this) { if (closed || !server.start()) return@thread }
                val tunnel = launchProcess() ?: return@thread
                var host = ""
                var registered = false
                val pattern = Regex("""https://([a-z0-9-]+\.trycloudflare\.com)\b""")
                tunnel.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (closed) break
                        pattern.find(line)?.let { host = it.groupValues[1] }
                        if ("Registered tunnel connection" in line) registered = true
                        if (registered && host.isNotEmpty()) {
                            val ready = host
                            main.post {
                                main.removeCallbacks(startupTimeout)
                                if (!closed) hostname = ready
                            }
                            registered = false
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                main.post { finish(R.string.am_cloud_error) }
            }
        }
    }

    companion object {
        var current by mutableStateOf<PhoneTunnel?>(null)
        var message by mutableStateOf(0)
        fun disconnect() {
            current?.finish(R.string.am_cloud_stopped)
        }
    }
}
