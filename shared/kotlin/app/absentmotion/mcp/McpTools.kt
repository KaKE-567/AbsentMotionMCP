package app.absentmotion.mcp

import app.absentmotion.editor.EditorState
import app.absentmotion.library.AppSettings
import app.absentmotion.library.ProjectStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class McpBridge(
    val context: app.absentmotion.platform.Context,
    val store: ProjectStore,
    val settings: AppSettings,
    val host: McpHost,
)

interface McpHost {
    val editor: EditorState?
    fun open(id: String)
}

class McpTools(private val bridge: McpBridge) {

    fun descriptors(cloud: CloudScope? = null): JSONArray = JSONArray().apply {
        for (tool in all) if (cloud == null || cloud.allows(tool.name)) put(tool.descriptor())
    }

    suspend fun dispatch(name: String, args: JSONObject, cloud: CloudScope? = null): JSONArray = withContext(Dispatchers.Main) {
        cloud?.requireAccess(name, bridge.host.editor?.projectId)
        val tool = all.firstOrNull { it.name == name } ?: throw JsonRpcError(-32602, "unknown tool $name")
        tool.checkRequired(args)
        tool.execute(bridge, args)
    }

    companion object {
        internal val all by lazy {
            ProjectTools.all + EditTools.all + MotionTools.all + TimelineTools.all + PreviewTools.all + ExportTools.all + AssetTools.all + RigTools.all
        }

        fun need(condition: Boolean, message: String) {
            if (!condition) throw ToolStop(message)
        }

        fun editorOf(bridge: McpBridge): EditorState =
            bridge.host.editor ?: throw ToolStop("no project is open; call project_open or project_create first")

        fun string(args: JSONObject, key: String, fallback: String = ""): String =
            args.opt(key)?.toString()?.takeIf { it.isNotBlank() } ?: fallback

        fun optString(args: JSONObject, key: String): String? =
            args.opt(key)?.toString()?.takeIf { it.isNotBlank() }

        fun int(args: JSONObject, key: String, fallback: Int): Int = optInt(args, key) ?: fallback

        fun optInt(args: JSONObject, key: String): Int? = args.opt(key)?.let { raw ->
            when (raw) {
                is Number -> raw.toInt()
                is String -> raw.toDoubleOrNull()?.toInt()
                else -> null
            }
        }

        fun float(args: JSONObject, key: String, fallback: Float): Float = args.opt(key)?.let { raw ->
            when (raw) {
                is Number -> raw.toFloat()
                is String -> raw.toFloatOrNull()
                else -> null
            }
        } ?: fallback

        fun bool(args: JSONObject, key: String, fallback: Boolean): Boolean = when (val raw = args.opt(key)) {
            null -> fallback
            is Boolean -> raw
            is String -> raw.lowercase() in listOf("true", "1", "yes", "on")
            is Number -> raw.toDouble() != 0.0
            else -> fallback
        }

        fun strings(args: JSONObject, key: String): List<String> = when (val raw = args.opt(key)) {
            null -> emptyList()
            is JSONArray -> List(raw.length()) { raw.optString(it) }.filter { it.isNotBlank() }
            is String -> raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }

        fun objects(args: JSONObject, key: String): List<JSONObject> = when (val raw = args.opt(key)) {
            null -> emptyList()
            is JSONArray -> List(raw.length()) { raw.optJSONObject(it) }.filterNotNull()
            is JSONObject -> listOf(raw)
            else -> emptyList()
        }

        fun layerIds(args: JSONObject, key: String = "ids"): List<Long>? = when (val raw = args.opt(key)) {
            null -> null
            is JSONArray -> List(raw.length()) { raw.optLong(it) }.filter { it != 0L }
            is String -> raw.split(',').mapNotNull { it.trim().toLongOrNull() }.filter { it != 0L }
            is Number -> listOf(raw.toLong())
            else -> null
        }
    }
}

class ToolStop(message: String) : Exception(message)

internal class Tool(
    val name: String,
    private val description: String,
    private val inputSchema: JSONObject,
    val execute: suspend (McpBridge, JSONObject) -> JSONArray,
) {
    fun descriptor(): JSONObject = JSONObject()
        .put("name", name).put("description", description).put("inputSchema", inputSchema)

    fun checkRequired(args: JSONObject) {
        val required = inputSchema.optJSONArray("required") ?: return
        for (i in 0 until required.length()) {
            val key = required.getString(i)
            if (args.isNull(key)) throw ToolStop("$name requires $key")
        }
    }
}

internal fun textBlock(text: String): JSONObject = JSONObject().put("type", "text").put("text", text)

internal fun tool(name: String, description: String, input: JSONObject, run: suspend (McpBridge, JSONObject) -> String): Tool =
    Tool(name, description, input) { bridge, args -> JSONArray().put(textBlock(run(bridge, args))) }

internal fun schema(prop: String? = null, type: String = "string", required: List<String> = emptyList()): JSONObject {
    val props = JSONObject()
    if (prop != null) {
        val spec = JSONObject().put("type", type)
        if (type == "array") spec.put("items", JSONObject().put("type", if (prop == "times") "integer" else "string"))
        props.put(prop, spec)
    }
    return JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(required))
}

internal fun integer(raw: Any?, name: String): Int {
    val n = (raw as? Number)?.toDouble() ?: throw ToolStop("$name must be an integer")
    if (n != n.toInt().toDouble()) throw ToolStop("$name must be an integer")
    return n.toInt()
}

internal fun number(raw: Any?, name: String): Float =
    raw?.toString()?.toFloatOrNull()?.takeIf { it.isFinite() } ?: throw ToolStop("$name must be a finite number")

internal fun color(text: String): Int {
    val hex = text.removePrefix("#")
    return app.absentmotion.model.parseColor(if (hex.length == 6) "ff$hex" else hex)
        ?: throw ToolStop("expected #RRGGBB or #AARRGGBB, got $text")
}
