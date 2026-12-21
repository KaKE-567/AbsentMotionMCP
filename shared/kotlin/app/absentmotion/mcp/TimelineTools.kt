package app.absentmotion.mcp

import app.absentmotion.editor.parented
import app.absentmotion.editor.perspectiveCamera
import app.absentmotion.mcp.McpTools.Companion.need
import app.absentmotion.model.CAMERA_MOVE_MAX_MS
import app.absentmotion.model.CAMERA_MOVE_MIN_MS
import app.absentmotion.model.CameraMove
import app.absentmotion.model.CurvePoint
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.cameraMoveSpan
import app.absentmotion.model.mediaTimed
import app.absentmotion.model.remapped
import app.absentmotion.model.speedCurve
import app.absentmotion.model.timeStretchedTo
import app.absentmotion.model.withCameraMove
import app.absentmotion.model.withSpeedCurve
import app.absentmotion.model.withSplit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object TimelineTools {
    private const val MAX_CUTS = 64

    private fun ids() = JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))

    val all = listOf(
        tool("layer_split_many", "Split a clip at selected project times in one undo step. Use selected snappedMs from beats_analyze. Returns ordered clips with actual frame boundaries and ids. Never changes the soundtrack unless it is the target.", JSONObject()
            .put("type", "object").put("required", JSONArray(listOf("layerId", "timesMs"))).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("timesMs", JSONObject().put("type", "array").put("minItems", 1).put("maxItems", MAX_CUTS)
                    .put("items", JSONObject().put("type", "integer"))))) { b, a ->
            val e = McpTools.editorOf(b)
            val before = e.scene
            val id = id(a)
            val times = a.optJSONArray("timesMs") ?: throw ToolStop("timesMs must be an array")
            val (next, clips) = withContext(Dispatchers.Default) { split(before, id, times) }
            need(b.host.editor === e && !e.playing, "pause playback and check the open project")
            e.edit { current ->
                need(current.node === before.node, "scene changed during planning, inspect and retry")
                next
            }
            need(e.scene != before, "split refused, check group and mask locks")
            JSONObject().put("clips", clips).toString()
        },

        tool("speed_curve", "Set 2–10 speed points across source media from u=0 to 1. Ease into each point. keepDuration normalizes speeds to preserve the cut. Empty points reset speed. Returns actual timings and curve.", JSONObject()
            .put("type", "object").put("required", JSONArray(listOf("layerId", "points"))).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("keepDuration", JSONObject().put("type", "boolean"))
                .put("points", JSONObject().put("type", "array").put("maxItems", 10).put("items", JSONObject()
                    .put("type", "object").put("required", JSONArray(listOf("u", "speed"))).put("properties", JSONObject()
                        .put("u", JSONObject().put("type", "number").put("minimum", 0).put("maximum", 1))
                        .put("speed", JSONObject().put("type", "number").put("minimum", 0.1).put("maximum", 10))
                        .put("ease", JSONObject().put("type", "string"))))))) { b, a ->
            val e = McpTools.editorOf(b)
            val id = id(a)
            val layer = e.scene.layer(id) ?: throw ToolStop("no layer $id")
            val raw = a.optJSONArray("points") ?: throw ToolStop("points must be an array")
            need(!a.has("keepDuration") || a.opt("keepDuration") is Boolean, "keepDuration must be boolean")
            val updated = ramp(layer, raw, a.optBoolean("keepDuration"))
            e.edit { it.update(id) { updated } }
            need(e.scene.layer(id)?.node == updated.node, "speed change refused, check locks")
            timing(updated).put("points", raw.length()).put("curve", curveJson(updated)).toString()
        },

        tool("layer_parent", "Parent layers while preserving placement at the playhead. Use parent='none' to unparent.", JSONObject()
            .put("type", "object").put("required", JSONArray(listOf("ids", "parent"))).put("properties", JSONObject()
                .put("ids", ids())
                .put("parent", JSONObject().put("type", "string")))) { b, a ->
            val e = McpTools.editorOf(b)
            val ids = targets(a, "ids")
            val parent = if (a.optString("parent") == "none") null else id(a, "parent")
            e.edit { it.reparent(ids, parent, e.sampleMs) }
            JSONObject().put("parented", JSONArray(ids.map { it.toString() })).put("parent", parent?.toString() ?: JSONObject.NULL).toString()
        },

        tool("camera_add", "Add a centred, canvas-fitted perspective camera. Leave parentIds empty for ordinary scene movement. Parent only objects that should follow the camera.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("fov", JSONObject().put("type", "number").put("minimum", 10).put("maximum", 150))
                .put("parentIds", ids())
                .put("startMs", JSONObject().put("type", "integer"))
                .put("endMs", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            need(!e.inGroup, "add a camera at the root of the project")
            val s = e.scene
            val start = if (a.has("startMs")) integer(a.opt("startMs"), "startMs") else 0
            val end = if (a.has("endMs")) integer(a.opt("endMs"), "endMs") else if (s.totalTime > start) s.totalTime else start + 3000
            need(start >= 0 && end > start, "invalid camera span")
            val fov = if (a.has("fov")) number(a.opt("fov"), "fov") else 60f
            need(fov in 10f..150f, "fov must be 10..150")
            val attrs = mapOf("id" to s.freeLayerId().toString(), "label" to "Camera", "startTime" to "$start", "endTime" to "$end")
            val camera = Layer(s.perspectiveCamera(attrs, fov))
            val children = if (a.has("parentIds")) targets(a, "parentIds", allowEmpty = true) else emptyList()
            e.edit { it.add(camera).reparent(children, camera.id, start) }
            need(e.scene.layer(camera.id) != null, "camera was not added, check locks")
            timing(camera).put("fov", fov).put("z", camera.location[2]).toString()
        },

        tool("camera_move", "Generate editable native camera keyframes. Replaces affected camera keys inside the interval and keeps outside keys. Duration 500–10000 ms, clipped to the camera end.", JSONObject()
            .put("type", "object").put("required", JSONArray(listOf("layerId", "move"))).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("move", JSONObject().put("type", "string").put("enum", JSONArray(CameraMove.entries.map { it.id })))
                .put("startMs", JSONObject().put("type", "integer"))
                .put("durationMs", JSONObject().put("type", "integer").put("minimum", CAMERA_MOVE_MIN_MS).put("maximum", CAMERA_MOVE_MAX_MS)))) { b, a ->
            val e = McpTools.editorOf(b)
            val id = id(a)
            val camera = e.scene.layer(id)?.takeIf { it.kind == "camera" && !it.locked } ?: throw ToolStop("select an unlocked camera")
            val move = CameraMove.entries.firstOrNull { it.id == a.optString("move") } ?: throw ToolStop("unknown camera move")
            val start = if (a.has("startMs")) integer(a.opt("startMs"), "startMs") else camera.startTime
            val ms = if (a.has("durationMs")) integer(a.opt("durationMs"), "durationMs") else 1000
            need(start in camera.startTime until camera.endTime, "startMs outside camera")
            need(ms in CAMERA_MOVE_MIN_MS..CAMERA_MOVE_MAX_MS, "durationMs must be 500..10000")
            val span = e.scene.cameraMoveSpan(id, start, ms) ?: throw ToolStop("empty camera span")
            e.edit { it.withCameraMove(id, move, start, ms) }
            JSONObject().put("layerId", "$id").put("move", move.id).put("startMs", start).put("endMs", span.second).toString()
        },
    )

    private fun id(a: JSONObject, key: String = "layerId") = a.optString(key).toLongOrNull() ?: throw ToolStop("invalid $key")

    private fun targets(a: JSONObject, key: String, allowEmpty: Boolean = false): List<Long> {
        val ids = a.optJSONArray(key) ?: throw ToolStop("$key must be an array")
        need(allowEmpty || ids.length() > 0, "no layers specified")
        return List(ids.length()) { i -> ids.optString(i).toLongOrNull() ?: throw ToolStop("invalid $key[$i]") }.distinct()
    }

    internal fun Scene.reparent(ids: List<Long>, parent: Long?, at: Int): Scene {
        need(parent == null || layer(parent) != null, "no parent $parent")
        need(ids.all { it != parent && layer(it)?.locked == false }, "missing, locked or self-parented layer")
        val (next, skipped) = parented(ids, parent, at)
        need(skipped == 0 && ids.all { next.layer(it)?.node?.get("parent") == parent?.toString() },
            "parenting would create a cycle or cannot preserve position")
        return next
    }

    internal fun split(scene: Scene, id: Long, times: JSONArray): Pair<Scene, JSONArray> {
        need(times.length() in 1..MAX_CUTS, "expected 1..$MAX_CUTS cut times")
        val layer = scene.layer(id) ?: throw ToolStop("no layer $id")
        need(!layer.timingLocked, "layer timing is locked")
        val frames = List(times.length()) { i ->
            val ms = integer(times.opt(i), "timesMs[$i]")
            need(ms in layer.startTime..layer.endTime, "cut $ms ms outside layer")
            scene.frameAt(ms)
        }.sorted()
        need(frames.distinct().size == frames.size, "multiple cuts in the same frame")
        val newId = scene.freeLayerIds()
        var next = scene
        var current = layer
        val clips = JSONArray()
        for (frame in frames) {
            val right = newId()
            next = next.withSplit(current, frame, right, newId) ?: throw ToolStop("cannot split at frame $frame")
            clips.put(timing(next.layer(current.id) ?: throw ToolStop("missing left clip")))
            current = next.layer(right) ?: throw ToolStop("missing right clip")
        }
        return next to clips.put(timing(current))
    }

    private fun timing(layer: Layer) = JSONObject().put("layerId", layer.id.toString())
        .put("startMs", layer.startTime).put("endMs", layer.endTime)

    internal fun ramp(layer: Layer, raw: JSONArray, keep: Boolean): Layer {
        need(layer.mediaTimed && !layer.remapped, "select video or audio without time remapping")
        need(!layer.locked && layer.endTime > layer.startTime, "locked or empty layer")
        need(raw.length() == 0 || raw.length() in 2..10, "use 2..10 points or [] to reset")
        need(!keep || raw.length() > 0, "omit keepDuration when resetting")
        val points = List(raw.length()) { i ->
            val p = raw.optJSONObject(i) ?: throw ToolStop("invalid point $i")
            val u = number(p.opt("u"), "points[$i].u")
            val speed = number(p.opt("speed"), "points[$i].speed")
            need(u in 0f..1f && speed in 0.1f..10f, "u must be 0..1 and speed 0.1..10")
            CurvePoint(u, speed, if (p.has("ease")) validatedEase(p.opt("ease")) else null)
        }.sortedBy { it.u }
        if (points.isNotEmpty()) {
            need(points.first().u == 0f && points.last().u == 1f && points.zipWithNext().all { it.first.u < it.second.u },
                "use unique u positions including 0 and 1")
        }
        val curved = layer.withSpeedCurve(points.ifEmpty { null })
        val next = if (keep) curved.timeStretchedTo(layer.endTime) else curved
        need(next.endTime == layer.endTime || (!keep && !layer.timingLocked), "cannot preserve clip timing with these speeds")
        return next
    }

    internal fun curveJson(layer: Layer) = JSONArray().apply {
        layer.speedCurve()?.forEach { point ->
            put(JSONObject().put("u", point.u).put("speed", point.speed).put("ease", point.ease ?: "linear"))
        }
    }
}
