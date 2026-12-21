package app.absentmotion.mcp

import app.absentmotion.effects.EffectDefinition
import app.absentmotion.mcp.McpTools.Companion.need
import app.absentmotion.model.CAMERA_FOV_MAX
import app.absentmotion.model.CAMERA_FOV_MIN
import app.absentmotion.model.CameraFov
import app.absentmotion.model.Easing
import app.absentmotion.model.Keyframe
import app.absentmotion.model.Layer
import app.absentmotion.model.PropRef
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.effects
import app.absentmotion.model.formatColor
import app.absentmotion.model.formatFloats
import app.absentmotion.model.keyframes
import app.absentmotion.model.valueAt
import app.absentmotion.model.withKeyframes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

internal object MotionTools {
    private const val MAX_TRACKS = 128
    private const val MAX_KEYS = 2048
    private val properties = listOf(PropRef.Location, PropRef.Pivot, PropRef.Scale, PropRef.Rotation, PropRef.Skew,
        PropRef.Tilt, PropRef.Opacity, PropRef.FillColor, CameraFov).associateBy { it.name }

    private fun trackSchema(mode: String): JSONObject {
        val key = JSONObject().put("type", "object").put("required", JSONArray().put("value"))
            .put("description", "Use exactly one of ms (project time) or frame (zero-based project frame, sampled at its centre).")
            .put("properties", JSONObject()
                .put("ms", JSONObject().put("type", "integer"))
                .put("frame", JSONObject().put("type", "integer").put("minimum", 0))
                .put("value", JSONObject().put("description", "Number, numeric vector, colour string or effect parameter value."))
                .put("easing", JSONObject().put("type", "string")
                    .put("description", "Curve INTO this key, e.g. cubicBezier 0.22 1 0.36 1, bounce 0.3 0.8, elastic 0.25 1 0.5 1 or linear.")))
        return JSONObject().put("type", "object").put("required", JSONArray(listOf("layerId", "property", "keys")))
            .put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("property", JSONObject().put("type", "string").put("description",
                    "location or pivot [x,y,z?], scale [x,y] or factor, rotation degrees, tilt or skew [x,y] degrees, opacity 0..1, fillColor, camera fov, or effect parameter id."))
                .put("effectIndex", JSONObject().put("type", "integer").put("minimum", 0))
                .put("mode", JSONObject().put("type", "string").put("enum", JSONArray(listOf("merge", "replace"))).put("default", mode))
                .put("keys", JSONObject().put("type", "array").put("items", key).put("maxItems", MAX_KEYS)))
    }

    val all = listOf(
        tool("keyframes_set", "Replace one property track. Use mode=merge to keep other times. Empty keys with replace freezes the value at the playhead. Easing goes on the destination key.", trackSchema("replace")) { b, a ->
            apply(b, JSONArray().put(a), single = true, dryRun = false)
        },
        tool("keyframes_batch", "Coordinate up to 128 tracks and 2048 keys across layers in one undo step. Default merge keeps keys at other times. Each track targets one distinct property. dryRun validates without writing.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("tracks"))
            .put("properties", JSONObject()
                .put("tracks", JSONObject().put("type", "array").put("minItems", 1).put("maxItems", MAX_TRACKS).put("items", trackSchema("merge")))
                .put("dryRun", JSONObject().put("type", "boolean")))) { b, a ->
            val tracks = a.optJSONArray("tracks") ?: throw ToolStop("tracks must be an array")
            need(!a.has("dryRun") || a.opt("dryRun") is Boolean, "dryRun must be boolean")
            apply(b, tracks, single = false, dryRun = a.optBoolean("dryRun"))
        },
    )

    private suspend fun apply(b: McpBridge, tracks: JSONArray, single: Boolean, dryRun: Boolean): String {
        val editor = McpTools.editorOf(b)
        val before = editor.scene
        val now = editor.sampleMs
        val catalog = editor.engine.effects.value
        val (next, report) = withContext(Dispatchers.Default) {
            plan(before, now, tracks, if (single) "replace" else "merge", catalog::find)
        }
        need(b.host.editor === editor && editor.scene.node === before.node, "scene changed during planning, inspect and retry")
        val changed = next != before
        if (!dryRun && changed) {
            need(!editor.playing, "pause playback before editing keyframes")
            editor.edit { current ->
                need(current.node === before.node, "edit in progress, inspect and retry")
                next
            }
            need(editor.scene != before, "keyframes refused, check group and layer locks")
        }
        return (if (single) report.getJSONObject(0) else JSONObject().put("tracks", report))
            .put("dryRun", dryRun).put("changed", changed && !dryRun).toString()
    }

    internal fun plan(
        scene: Scene, sampleMs: Int, tracks: JSONArray, defaultMode: String = "merge",
        effect: (String) -> EffectDefinition? = { null },
    ): Pair<Scene, JSONArray> {
        need(tracks.length() in 1..MAX_TRACKS, "expected 1..$MAX_TRACKS tracks")
        val changed = mutableMapOf<Long, Layer>()
        val targets = mutableSetOf<Pair<Long, PropRef>>()
        val report = JSONArray()
        var total = 0
        for (i in 0 until tracks.length()) {
            try {
                val track = tracks.optJSONObject(i) ?: throw ToolStop("expected a track object")
                val id = track.optString("layerId").toLongOrNull() ?: throw ToolStop("invalid layerId")
                val layer = changed[id] ?: scene.layer(id) ?: throw ToolStop("no layer $id")
                need(!layer.locked, "layer $id is locked")
                val name = track.optString("property")
                val index = if (track.has("effectIndex")) integer(track.opt("effectIndex"), "effectIndex") else null
                val ref = if (index != null) PropRef.effect(index, name) else properties[name]
                    ?: throw ToolStop("unknown property $name, supply effectIndex for effect parameters")
                need(targets.add(id to ref), "duplicate target $id/$name, combine the keys")
                need(ref != CameraFov || layer.kind == "camera", "fov requires a camera")
                need(ref != PropRef.FillColor || layer.fillType == "color", "fillColor requires a solid fill")
                val old = layer.element(ref)
                val param = if (index != null) {
                    val instance = layer.effects.getOrNull(index) ?: throw ToolStop("no effect at index $index")
                    val def = effect(instance["id"].orEmpty())
                    val p = def?.params?.firstOrNull { it.id == name }
                    need(p != null || (def == null && old != null), "unknown parameter $name at effect $index, check effects_list")
                    p
                } else null
                val element = old ?: if (param == null) XmlNode(name) else XmlNode("property", mapOf("name" to name, "type" to param.type))
                val mode = track.optString("mode", defaultMode)
                need(mode == "replace" || mode == "merge", "mode must be replace or merge")
                val raw = track.optJSONArray("keys") ?: throw ToolStop("keys must be an array")
                total += raw.length()
                need(total <= MAX_KEYS, "too many keys, maximum $MAX_KEYS")
                val edited = if (raw.length() == 0) {
                    need(mode == "replace", "empty keys require mode=replace")
                    if (element.keyframes.isEmpty()) layer else {
                        val at = layer.at(sampleMs.coerceIn(layer.startTime, layer.endTime), scene.fps)
                        val value = element.valueAt(at.t) ?: throw ToolStop("no value at playhead")
                        layer.withElement(ref, element.withKeyframes(emptyList()).with("value", value))
                    }
                } else {
                    val keys = buildKeys(scene, layer, ref, element, raw, mode == "merge") { value, ms ->
                        if (param != null) effectValue(param, value) else formatValue(ref, value, layer.at(ms, scene.fps))
                    }
                    layer.withElement(ref, element.withKeyframes(keys))
                }
                changed[id] = edited
                val keys = edited.element(ref)?.keyframes.orEmpty()
                val result = JSONObject().put("layerId", "$id").put("property", name).put("count", keys.size).put("mode", mode)
                if (index != null) result.put("effectIndex", index)
                if (keys.firstOrNull()?.e?.let { !Easing.parse(it).isLinear } == true) {
                    result.put("warning", "The first key has no incoming segment. Put its curve on the next key.")
                }
                report.put(result)
            } catch (e: ToolStop) {
                throw ToolStop("tracks[$i]: ${e.message}")
            }
        }
        if (changed.all { (id, layer) -> layer == scene.layer(id) }) return scene to report
        val next = scene.updateAll(changed.keys) { changed.getValue(it.id) }
        return Scene(next.node.with("totalTime", scene.node["totalTime"])) to report
    }

    private fun buildKeys(
        scene: Scene, layer: Layer, ref: PropRef, element: XmlNode, raw: JSONArray, merge: Boolean,
        format: (Any, Int) -> String,
    ): List<Keyframe> {
        val span = layer.endTime - layer.startTime
        need(span > 0, "layer has no duration")
        val kept = if (merge) element.keyframes else emptyList()
        val byMs = kept.associateBy { layer.timeOf(it.t) }
        val byFrame = kept.associateBy { scene.frameAt(layer.timeOf(it.t)) }
        val times = mutableSetOf<Int>()
        val frames = mutableSetOf<Int>()
        val occupied = mutableSetOf<Int>()
        val added = List(raw.length()) { j ->
            val key = raw.optJSONObject(j) ?: throw ToolStop("keys[$j] must be an object")
            need(key.has("ms") != key.has("frame"), "keys[$j] needs either ms or frame")
            val frameKey = key.has("frame")
            val ms = if (frameKey) {
                val f = integer(key.opt("frame"), "frame")
                need(f in 0..scene.lastFrame, "frame $f outside scene")
                scene.frameTime(f)
            } else integer(key.opt("ms"), "ms")
            need(ms in layer.startTime..layer.endTime, "keys[$j] at $ms ms outside ${layer.startTime}..${layer.endTime} ms")
            val frame = scene.frameAt(ms)
            need(times.add(ms) && frame !in frames && (!frameKey || frame !in occupied), "conflicting keys at $ms ms")
            if (frameKey) frames.add(frame)
            occupied.add(frame)
            val previous = if (frameKey) byFrame[frame] else byMs[ms]
            val easing = if (key.has("easing")) validatedEase(key.opt("easing")) else previous?.e
            need(!key.isNull("value"), "keys[$j] needs a value for ${ref.name}")
            Keyframe((ms - layer.startTime).toFloat() / span, format(key.get("value"), ms), easing, extra = previous?.extra.orEmpty())
        }
        val result = kept.filterNot {
            val ms = layer.timeOf(it.t)
            ms in times || scene.frameAt(ms) in frames
        } + added
        need(result.distinctBy { (it.t * 1_000_000.0).roundToInt() }.size == result.size, "keys too close for this layer length")
        return result
    }

    private fun formatValue(ref: PropRef, raw: Any, layer: Layer): String {
        fun scalar() = number(raw, ref.name)
        fun vector(min: Int, max: Int = min): FloatArray {
            val items = when (raw) {
                is JSONArray -> raw
                is String -> JSONArray(raw.split(',').map { it.trim() })
                else -> throw ToolStop("${ref.name} needs a vector")
            }
            need(items.length() in min..max, "${ref.name} needs $min..$max components")
            return FloatArray(items.length()) { number(items.opt(it), "${ref.name}[$it]") }
        }
        val values = when (ref) {
            PropRef.Location, PropRef.Pivot -> vector(2, 3).let {
                if (it.size == 3) it else it + (if (ref == PropRef.Location) layer.location else layer.pivot).getOrElse(2) { 0f }
            }
            PropRef.Scale -> if (raw is Number) floatArrayOf(scalar(), scalar()) else vector(2)
            PropRef.Rotation -> floatArrayOf(-scalar())
            PropRef.Skew -> vector(2).also { v -> for (i in v.indices) v[i] = Math.toRadians(v[i].toDouble()).toFloat() }
            PropRef.Tilt -> vector(2)
            PropRef.Opacity -> floatArrayOf(scalar().also { need(it in 0f..1f, "opacity must be 0..1") })
            CameraFov -> floatArrayOf(scalar().also { need(it in CAMERA_FOV_MIN..CAMERA_FOV_MAX, "fov must be 0.1..179.9") })
            PropRef.FillColor -> return formatColor(color(raw.toString()))
            else -> return when (raw) {
                is JSONArray -> formatFloats(vector(1, 4))
                is Number -> formatFloats(floatArrayOf(scalar()))
                else -> raw.toString()
            }
        }
        return formatFloats(values)
    }
}

internal fun validatedEase(raw: Any?): String {
    val text = (raw as? String)?.trim() ?: throw ToolStop("expected an easing string")
    val parsed = Easing.parse(text)
    val tokens = text.split(Regex("\\s+"))
    val prefix = parsed.prefixes.size
    if (tokens.getOrNull(prefix) != parsed.type || tokens.size != prefix + 1 + parsed.p.size) {
        throw ToolStop("invalid easing '$text', try cubicBezier 0.22 1 0.36 1")
    }
    if (parsed.type == "cubicBezier" && (parsed.p[0] !in 0f..1f || parsed.p[2] !in 0f..1f)) {
        throw ToolStop("cubicBezier x handles must be 0..1")
    }
    return text
}
