package app.absentmotion.mcp

import android.content.Context

object McpKeepAlive {
    @androidx.compose.runtime.Composable
    fun CloudControls() {}

    fun start(context: Context, port: Int) {}
    fun stop(context: Context) {}
}
