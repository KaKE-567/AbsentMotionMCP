package app.absentmotion.mcp

import app.absentmotion.mcp.McpTools.Companion.need
import app.absentmotion.model.Scene
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Base64
import kotlin.math.roundToInt

internal object PreviewTools {
    private const val MAX_FRAMES = 8
    private const val MAX_PIXELS = 2_500_000L

    val all = listOf(
        Tool("frame_preview", "Render a PNG at atMs or 1–8 PNGs in timesMs order from the same scene. Use times just before, on and after a cut. The text block lists actual times. Omit dimensions to preserve aspect ratio.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("atMs", JSONObject().put("type", "integer"))
                .put("timesMs", JSONObject().put("type", "array").put("minItems", 1).put("maxItems", MAX_FRAMES)
                    .put("items", JSONObject().put("type", "integer")))
                .put("width", dimension())
                .put("height", dimension()))) { b, a ->
            val e = McpTools.editorOf(b)
            val scene = e.scene
            val request = request(scene, e.timeMs, a)
            val blocks = JSONArray()
            val dir = File(b.context.cacheDir, "mcp-previews")
            for (ms in request.times) {
                val file = withContext(Dispatchers.IO) {
                    dir.mkdirs()
                    File.createTempFile("frame-", ".png", dir)
                }
                try {
                    val ok = e.engine.stillPng(scene, ms, request.width, request.height, file)
                    need(ok && file.length() > 0, "could not render the preview at $ms ms")
                    val data = withContext(Dispatchers.IO) { Base64.getEncoder().encodeToString(file.readBytes()) }
                    blocks.put(JSONObject().put("type", "image").put("mimeType", "image/png").put("data", data))
                } finally {
                    file.delete()
                }
            }
            val summary = JSONObject().put("width", request.width).put("height", request.height)
            if (a.has("timesMs")) summary.put("timesMs", JSONArray(request.times)) else summary.put("atMs", request.times.single())
            blocks.put(textBlock(summary.toString()))
        },
    )

    private fun dimension() = JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 4096)

    internal data class Preview(val times: List<Int>, val width: Int, val height: Int)

    internal fun request(scene: Scene, playhead: Int, args: JSONObject): Preview {
        val times = if (args.has("timesMs")) {
            need(!args.has("atMs"), "choose atMs or timesMs")
            val array = args.optJSONArray("timesMs") ?: throw ToolStop("timesMs must be an array")
            need(array.length() in 1..MAX_FRAMES, "request 1..$MAX_FRAMES frames")
            List(array.length()) { i -> integer(array.opt(i), "timesMs[$i]") }
        } else listOf(if (args.has("atMs")) integer(args.opt("atMs"), "atMs") else playhead)
        fun size(key: String) = if (!args.has(key)) null else integer(args.opt(key), key).also {
            need(it in 1..4096, "$key must be 1..4096")
        }
        val w = size("width")
        val h = size("height")
        val side = if (times.size > 1) 480 else 720
        val fit = when {
            w != null -> w.toDouble() / scene.width
            h != null -> h.toDouble() / scene.height
            else -> minOf(1.0, side.toDouble() / maxOf(scene.width, scene.height, 1))
        }
        val width = w ?: maxOf(1, (scene.width * fit).roundToInt())
        val height = h ?: maxOf(1, (scene.height * fit).roundToInt())
        need(width <= 4096 && height <= 4096 && width.toLong() * height * times.size <= MAX_PIXELS,
            "preview too large, reduce dimensions or request fewer frames")
        return Preview(times.map { it.coerceIn(0, maxOf(0, scene.totalTime)) }, width, height)
    }
}
