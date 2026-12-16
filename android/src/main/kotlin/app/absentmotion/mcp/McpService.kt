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

class McpService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val port = intent?.getIntExtra(Port, 8615) ?: 8615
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
                .setContentText(getString(R.string.mcp_status_running, port))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(open)
                .build()
            if (Build.VERSION.SDK_INT >= 29) startForeground(NotificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(NotificationId, notification)
        } catch (e: Exception) {
            android.util.Log.w("AMMcp", "mcp service could not enter the foreground", e)
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    companion object {
        const val Channel = "mcp"
        const val NotificationId = 7102
        const val Port = "port"
    }
}

object McpKeepAlive {
    fun start(context: Context, port: Int) {
        try {
            ContextCompat.startForegroundService(context, Intent(context, McpService::class.java).putExtra(McpService.Port, port))
        } catch (e: Exception) {
            android.util.Log.w("AMMcp", "cannot start the mcp foreground service", e)
        }
    }

    fun stop(context: Context) {
        runCatching { context.stopService(Intent(context, McpService::class.java)) }
    }
}
