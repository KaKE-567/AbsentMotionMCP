package app.absentmotion.mcp

import app.absentmotion.globalState
import app.absentmotion.library.AppSettings
import app.absentmotion.library.ProjectStore
import app.absentmotion.platform.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object McpRuntime {
    @Volatile private var server: McpServer? = null
    @Volatile private var host: McpHost? = null
    @Volatile private var bridge: McpBridge? = null

    var running by globalState { mutableStateOf(false) }
        private set
    var boundPort by globalState { mutableStateOf(0) }
        private set
    var lastError by globalState { mutableStateOf<String?>(null) }
        private set
    var toolCount by globalState { mutableStateOf(0) }
        private set

    internal fun currentBridge(): McpBridge? = bridge

    fun attach(context: app.absentmotion.platform.Context, store: ProjectStore, settings: AppSettings, host: McpHost) {
        if (this.host === host && this.bridge != null) return
        if (this.host != null) stop()
        this.host = host
        this.bridge = McpBridge(context, store, settings, host)
        if (settings.mcpEnabled) start(settings)
    }

    fun detach(host: McpHost) {
        if (this.host === host) {
            stop()
            this.host = null
            this.bridge = null
        }
    }

    @Synchronized
    fun apply(settings: AppSettings) {
        if (settings.mcpEnabled) start(settings) else stop()
    }

    @Synchronized
    fun start(settings: AppSettings) {
        val b = bridge ?: return
        if (host == null) return
        stop()
        val port = settings.mcpPort
        val tools = McpTools(b)
        val candidate = McpServer(port, settings.mcpToken, McpMethods(tools))
        if (candidate.start()) {
            server = candidate
            running = true
            boundPort = port
            lastError = null
            toolCount = tools.descriptors().length()
            McpKeepAlive.start(b.context, port)
            Log.i("AMMcp", "server started on 0.0.0.0:$port with $toolCount tools")
        } else {
            running = false
            boundPort = 0
            lastError = "port $port is not free"
            Log.w("AMMcp", "cannot start on port $port")
        }
    }

    @Synchronized
    fun stop() {
        server?.stop()
        server = null
        bridge?.context?.let { McpKeepAlive.stop(it) }
        if (running) {
            running = false
            boundPort = 0
            lastError = null
        }
    }

    fun restart(settings: AppSettings) {
        stop()
        if (settings.mcpEnabled && bridge != null) start(settings)
    }
}
