package app.absentmotion.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.ui.AppDialog
import app.absentmotion.library.AppSettings
import app.absentmotion.mcp.McpRuntime
import app.absentmotion.ui.theme.Am
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString

@Composable
internal fun McpSettingsRows(settings: AppSettings) {
    var show by remember { mutableStateOf(false) }
    val running = McpRuntime.running
    SwitchRow(stringResource(R.string.mcp_server), settings.mcpEnabled, enabled = true) { on ->
        settings.mcpEnabled = on
        McpRuntime.apply(settings)
    }
    Text(
        stringResource(R.string.mcp_server_note), Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, bottom = 6.dp),
        color = Am.HomeMid, fontSize = 12.sp, lineHeight = 16.sp,
    )
    if (settings.mcpEnabled) {
        Divider(10.dp)
        ActionRow(stringResource(R.string.mcp_status), if (running && McpRuntime.lastError == null) stringResource(R.string.mcp_status_running, McpRuntime.boundPort) else if (McpRuntime.lastError != null) stringResource(R.string.mcp_status_error, McpRuntime.lastError ?: "") else stringResource(R.string.mcp_status_stopped), chevron = true) { show = true }
        Divider(10.dp)
        ActionRow(stringResource(R.string.mcp_connection), stringResource(R.string.mcp_connection_short), chevron = true) { show = true }
    }
    app.absentmotion.mcp.McpKeepAlive.CloudControls()
    if (show) McpConnectionDialog(settings) { show = false; McpRuntime.apply(settings) }
}

@Suppress("DEPRECATION")
@Composable
private fun McpConnectionDialog(settings: AppSettings, onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val hosts = remember { app.absentmotion.library.lanHosts().ifEmpty { listOf("127.0.0.1") } }
    val port = settings.mcpPort
    val token = settings.mcpToken
    var portText by remember { mutableStateOf(port.toString()) }
    var copied by remember { mutableStateOf(false) }
    val url = "http://${hosts.first()}:$port/mcp"
    val config = """{
  "mcpServers": {
    "absentmotion": {
      "type": "http",
      "url": "$url",
      "headers": { "Authorization": "Bearer $token" }
    }
  }
}"""
    AppDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.mcp_connection), color = Am.Navy) },
        text = {
            Column {
                Text(stringResource(R.string.mcp_connection_help), color = Am.Navy)
                OutlinedTextField(
                    portText, { portText = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth().padding(top = 10.dp), singleLine = true,
                    label = { Text(stringResource(R.string.mcp_port)) },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Number),
                )
                Text(stringResource(R.string.mcp_address), Modifier.padding(top = 10.dp), color = Am.HomeMid)
                Text(url, color = Am.Navy)
                Text(stringResource(R.string.mcp_token), Modifier.padding(top = 10.dp), color = Am.HomeMid)
                Text(token, color = Am.Navy)
                Text(stringResource(R.string.mcp_config), Modifier.padding(top = 10.dp), color = Am.HomeMid)
                Text(config, color = Am.Navy)
                if (copied) Text(stringResource(R.string.report_copied), Modifier.padding(top = 8.dp), color = Am.HomeAccent)
            }
        },
        confirmButton = {
            DialogPill(stringResource(R.string.mcp_copy_config)) {
                clipboard.setText(AnnotatedString(config))
                copied = true
            }
        },
        dismissButton = {
            DialogPill(stringResource(R.string.ok), primary = false) {
                portText.toIntOrNull()?.takeIf { it in 1024..65535 }?.let { if (it != settings.mcpPort) settings.mcpPort = it }
                onClose()
            }
        },
        containerColor = Am.Card,
    )
}
