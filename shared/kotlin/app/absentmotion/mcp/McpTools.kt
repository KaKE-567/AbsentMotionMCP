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

    fun descriptors(): JSONArray {
        val tools = JSONArray()
        for ((name, description, schema) in all) {
            tools.put(JSONObject().put("name", name).put("description", description).put("inputSchema", schema))
        }
        return tools
    }

    suspend fun dispatch(name: String, args: JSONObject): String = withContext(Dispatchers.Main) {
        val tool = all.firstOrNull { it.first == name } ?: throw JsonRpcError(-32602, "unknown tool $name")
        try {
            tool.third.invoke(bridge, args)
        } catch (e: JsonRpcError) {
            throw e
        } catch (e: ToolStop) {
            throw JsonRpcError(-32000, e.message ?: "failed")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw JsonRpcError(-32000, e.message?.takeIf { it.isNotBlank() } ?: (e.toString() + " in $name"))
        }
    }

    private val all: List<Triple<String, String, suspend (McpBridge, JSONObject) -> String>> =
        ProjectTools.all + EditTools.all + ExportTools.all

    companion object {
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

typealias Tool = Triple<String, String, suspend (McpBridge, JSONObject) -> String>
