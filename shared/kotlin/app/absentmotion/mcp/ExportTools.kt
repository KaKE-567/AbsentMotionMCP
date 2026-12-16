package app.absentmotion.mcp

import app.absentmotion.export.Codec
import app.absentmotion.export.Container
import app.absentmotion.export.ExportKind
import app.absentmotion.export.ExportRun
import app.absentmotion.export.Exporter
import app.absentmotion.export.MediaStoreExport
import app.absentmotion.export.defaultSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object ExportTools {

    val all: List<Tool> = listOf(
        tool("project_export", "Export the open project to the gallery with default settings or chosen options. Returns saved uris.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("kind", JSONObject().put("type", "string").put("description", "video, audio, gif or frame"))
                .put("shortSide", JSONObject().put("type", "integer").put("description", "e.g. 1080, 720"))
                .put("fps", JSONObject().put("type", "integer"))
                .put("quality", JSONObject().put("type", "number").put("description", "0..1"))
                .put("codec", JSONObject().put("type", "string").put("description", "H264, Hevc, Av1, Vp9"))
                .put("container", JSONObject().put("type", "string").put("description", "Mp4, Mov, WebM, Mkv"))
                .put("name", JSONObject().put("type", "string")))) { b, a -> export(b, a) },
    )

    private fun tool(name: String, description: String, input: JSONObject, run: suspend (McpBridge, JSONObject) -> String): Tool =
        Triple(name, description, run)

    private suspend fun export(b: McpBridge, a: JSONObject): String {
        val e = McpTools.editorOf(b)
        val kind = when (McpTools.string(a, "kind", "video").lowercase()) {
            "audio" -> ExportKind.Audio
            "gif" -> ExportKind.Gif
            "frame", "image", "png" -> ExportKind.Frame
            else -> ExportKind.Video
        }
        val scene = e.scene
        if (scene.layers.isEmpty() && kind != ExportKind.Frame) throw ToolStop("the project has no layers")
        var s = defaultSettings(kind, scene)
        McpTools.optInt(a, "shortSide")?.let { s = s.copy(shortSide = it.coerceIn(64, 4320)) }
        McpTools.optInt(a, "fps")?.let { s = s.copy(fps = it.coerceIn(1, 120)) }
        if (a.has("quality")) s = s.copy(quality = McpTools.float(a, "quality", 0.5f).coerceIn(0f, 1f))
        McpTools.optString(a, "codec")?.let { name ->
            Codec.entries.firstOrNull { it.name.equals(name, ignoreCase = true) || it.mime.equals(name, ignoreCase = true) }?.let { s = s.copy(codec = it) }
        }
        McpTools.optString(a, "container")?.let { name ->
            Container.entries.firstOrNull { it.name.equals(name, ignoreCase = true) || it.ext.equals(name, ignoreCase = true) }?.let { s = s.copy(container = it) }
        }
        val name = McpTools.optString(a, "name") ?: scene.title.ifBlank { "Project" }
        withContext(Dispatchers.IO) { e.saver.flush().get() }
        McpTools.need(!ExportRun.running, "another export is running")
        val exporter = Exporter(b.context, e.engine, MediaStoreExport(b.context))
        val frame = e.frame
        val result = withContext(Dispatchers.Default) {
            exporter.export(kind, scene, s, frame, name, note = {}, progress = {})
        }
        return JSONObject().put("kind", kind.name.lowercase()).put("uris", JSONArray(result.uris.map { it.toString() })).put("where", result.where).put("mime", result.mime).toString()
    }
}
