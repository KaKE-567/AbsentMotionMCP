package app.absentmotion.mcp

import app.absentmotion.mcp.McpTools.Companion.need
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.effects
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import org.json.JSONArray
import org.json.JSONObject

internal object RigTools {
    internal val catalog = linkedMapOf(
        "camera-bank" to "XY arc with roll recovery on a free camera. Stage content beyond the canvas.",
        "camera-crane" to "Diagonal rise over foreground scenery. Mirror reverses travel.",
        "camera-dolly" to "Approach the Z=0 plane at fixed lens. Mirror pulls away. Check near planes.",
        "camera-drift" to "Slow closed XY path with slight roll on a free camera.",
        "cut-crossfade" to "Fade the upper outgoing layer to reveal the opaque lower layer.",
        "cut-slide" to "Synchronized side push between full-frame layers. Mirror reverses.",
        "cut-lift" to "Synchronized vertical push between full-frame layers. Mirror reverses.",
        "cut-iris" to "Shrink an upper outgoing graphic over the incoming layer while fading.",
        "type-rise" to "Stagger text layers from below and settle on their baselines.",
        "type-cascade" to "Side entrances with a slight tilt in the supplied reading order.",
        "type-punch" to "Stagger an overshoot and settle at the designed text scale.",
        "fx-contact" to "Contact exposure and shutter pulse on a moving layer.",
        "fx-focus" to "Clear exposure and motion blur as movement settles.",
    )
    private const val land = "cubicBezier 0.22 1 0.36 1"
    private const val smooth = "cubicBezier 0.42 0 0.58 1"
    private fun input() = JSONObject().put("type", "object").put("properties", JSONObject()
        .put("preset", JSONObject().put("type", "string").put("enum", JSONArray(catalog.keys.toList())))
        .put("ids", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
        .put("startFrame", JSONObject().put("type", "integer"))
        .put("endFrame", JSONObject().put("type", "integer"))
        .put("intensity", JSONObject().put("type", "number"))
        .put("mirror", JSONObject().put("type", "boolean"))
        .put("staggerFrames", JSONObject().put("type", "integer")))
        .put("required", JSONArray(listOf("preset", "ids", "startFrame", "endFrame")))

    val all = listOf(
        tool("motion_presets", "List reusable editable camera, transition, text and effect plans.", schema()) { _, _ ->
            JSONObject(catalog).toString()
        },
        tool("motion_plan", "Read-only. Return dryRun arguments for keyframes_batch. Use unparented layers with free target tracks. IDs in outgoing/incoming or text reading order. Frames inclusive. Intensity 0.1 to 2. FX requires exposure and motionblur.", input()) { b, a ->
            val e = McpTools.editorOf(b)
            val scene = e.scene
            val catalog = e.engine.effects.value
            val plan = build(scene, a)
            MotionTools.plan(scene, e.sampleMs, plan.getJSONArray("tracks"), effect = catalog::find)
            plan.toString()
        },
    )

    internal fun build(s: Scene, a: JSONObject): JSONObject {
        val name = a.optString("preset")
        need(name in catalog, "unknown preset")
        val start = integer(a.opt("startFrame"), "startFrame")
        val end = integer(a.opt("endFrame"), "endFrame")
        need(start >= 0 && end <= s.lastFrame && end - start in 6..1800, "use 6 to 1800 intervals inside the scene")
        val amount = number(a.opt("intensity") ?: 1, "intensity").toDouble()
        need(amount in 0.1..2.0, "intensity outside 0.1..2")
        val dir = if (a.optBoolean("mirror")) -1.0 else 1.0
        val ids = McpTools.strings(a, "ids")
        val count = when {
            name.startsWith("type-") -> 1..24
            name.startsWith("cut-") -> 2..2
            else -> 1..1
        }
        need(ids.size in count, "wrong layer count")
        val layers = ids.map { id ->
            val layer = s.layer(id.toLongOrNull() ?: throw ToolStop("invalid layer id")) ?: throw ToolStop("no layer $id")
            need(!layer.hidden && !layer.locked && layer.node["parent"].isNullOrEmpty(), "use visible unlocked unparented layers")
            need(s.frameTime(start) >= layer.startTime && s.frameTime(end) <= layer.endTime, "all layers must span the interval")
            layer
        }
        need(layers.map { it.id }.distinct().size == layers.size, "duplicate layer")
        val span = end - start
        val stagger = integer(a.opt("staggerFrames") ?: maxOf(1, s.fps / 20), "staggerFrames")
        need(stagger in 0..span, "invalid stagger")
        val tracks = JSONArray()
        fun track(layer: Layer, prop: String, index: Int? = null, keys: JSONArray) {
            val old = ProjectTools.layerJson(layer, s.frameTime(start), s.fps, true).optJSONArray("keyframes")
            if (old != null) for (i in 0 until old.length()) {
                val t = old.getJSONObject(i)
                need(t.optString("property") != prop || t.optInt("effectIndex", -1) != (index ?: -1), "occupied $prop track, use a fresh target")
            }
            val row = JSONObject().put("layerId", layer.id.toString()).put("property", prop).put("mode", "merge").put("keys", keys)
            if (index != null) row.put("effectIndex", index)
            tracks.put(row)
        }
        fun key(f: Int, v: Any, curve: String = "linear") = JSONObject().put("frame", f).put("value", v).put("easing", curve)
        fun pos(l: Layer, dx: Double, dy: Double, dz: Double = 0.0) = JSONArray().put(l.location[0] + dx)
            .put(l.location[1] + dy).put(l.location.getOrElse(2) { 0f } + dz)
        fun scale(l: Layer, factor: Double) = JSONArray().put(l.scale[0] * factor).put(l.scale[1] * factor)
        val first = layers.first()
        val mid = start + span / 2
        if (name.startsWith("camera-")) {
            need(first.kind == "camera" && span <= 900, "use a camera over at most 900 intervals")
            val path = JSONArray()
            val turns = JSONArray()
            for (i in 0..span) {
                val u = i.toDouble() / span
                val t = u * u * (3 - 2 * u)
                val wave = sin(PI * t)
                val x = s.width * amount * dir
                val y = s.height * amount
                val value = when (name) {
                    "camera-bank" -> pos(first, x * 0.48 * t, -y * 0.08 * wave)
                    "camera-crane" -> pos(first, x * 0.12 * t, -dir * y * 0.35 * t)
                    "camera-drift" -> pos(first, x * 0.025 * sin(2 * PI * t), y * 0.012 * (1 - cos(2 * PI * t)))
                    else -> {
                        val z = first.location.getOrElse(2) { 0f }.toDouble()
                        need(z < 0, "dolly expects a camera facing the zero plane from negative Z")
                        pos(first, 0.0, 0.0, z * (1.5.pow(-dir * amount * t) - 1))
                    }
                }
                path.put(key(start + i, value))
                val roll = if (name == "camera-bank") 4 * wave else 0.45 * sin(2 * PI * t)
                turns.put(key(start + i, first.rotation.toDouble() + dir * amount * roll))
            }
            track(first, "location", keys = path)
            if (name == "camera-bank" || name == "camera-drift") track(first, "rotation", keys = turns)
        } else if (name.startsWith("type-")) {
            val duration = span - stagger * (layers.size - 1)
            need(duration >= 6, "reduce stagger or extend the interval")
            layers.forEachIndexed { i, l ->
                need(l.kind == "text", "use text layers in reading order")
                val f = start + i * stagger
                val last = f + duration
                val hit = f + duration * 2 / 3
                track(l, "opacity", keys = JSONArray().put(key(f, 0)).put(key(f + duration / 2, l.opacity, land)))
                if (name == "type-punch") {
                    track(l, "scale", keys = JSONArray().put(key(f, scale(l, 1 - 0.28 * amount)))
                        .put(key(hit, scale(l, 1 + 0.065 * amount), land)).put(key(last, scale(l, 1.0), smooth)))
                } else {
                    val side = name == "type-cascade"
                    val dx = if (side) -dir * amount * s.width * 0.13 else 0.0
                    val dy = if (side) 0.0 else dir * amount * s.height * 0.07
                    track(l, "location", keys = JSONArray().put(key(f, pos(l, dx, dy))).put(key(last, pos(l, 0.0, 0.0), land)))
                    if (side) track(l, "rotation", keys = JSONArray().put(key(f, l.rotation.toDouble() + dir * amount * 5))
                        .put(key(last, l.rotation.toDouble(), land)))
                }
            }
        } else if (name.startsWith("cut-")) {
            need(layers.none { it.kind == "camera" || it.kind == "audio" }, "use two visual layers")
            if (name == "cut-crossfade" || name == "cut-iris") {
                need(s.layers.indexOf(first) > s.layers.indexOf(layers[1]), "outgoing layer must be on top")
                track(first, "opacity", keys = JSONArray().put(key(start, first.opacity)).put(key(end, 0, smooth)))
                if (name == "cut-iris") track(first, "scale", keys = JSONArray().put(key(start, scale(first, 1.0)))
                    .put(key(end, scale(first, 1 - 0.45 * amount), smooth)))
            } else {
                val dx = if (name == "cut-slide") s.width * dir else 0.0
                val dy = if (name == "cut-lift") s.height * dir else 0.0
                val incoming = layers[1]
                track(first, "location", keys = JSONArray().put(key(start, pos(first, 0.0, 0.0))).put(key(end, pos(first, -dx, -dy), smooth)))
                track(incoming, "location", keys = JSONArray().put(key(start, pos(incoming, dx, dy))).put(key(end, pos(incoming, 0.0, 0.0), smooth)))
            }
        } else {
            fun pulse(id: String, prop: String, peak: Double) {
                val matches = first.effects.withIndex().filter { it.value["id"] == id && it.value["hidden"] != "true" }
                need(matches.size == 1, "add exactly one visible $id first")
                val values = if (name == "fx-contact") JSONArray().put(key(start, 0)).put(key(mid, amount * peak, smooth)).put(key(end, 0, land))
                    else JSONArray().put(key(start, amount * peak)).put(key(end, 0, land))
                track(first, prop, matches.single().index, values)
            }
            pulse("absent.exposure", "stops", 0.32)
            pulse("absent.motionblur", "tune", 0.5)
        }
        return JSONObject().put("dryRun", true).put("tracks", tracks)
    }
}
