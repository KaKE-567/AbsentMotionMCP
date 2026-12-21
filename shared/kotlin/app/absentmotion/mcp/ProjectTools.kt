package app.absentmotion.mcp

import app.absentmotion.audio.audioDeclaration
import app.absentmotion.audio.soundUri
import app.absentmotion.editor.audioLayer
import app.absentmotion.editor.fittedToCanvas
import app.absentmotion.editor.imageLayer
import app.absentmotion.editor.keepCopy
import app.absentmotion.editor.videoLayer
import app.absentmotion.model.Layer
import app.absentmotion.model.MediaDeclaration
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.copyLayers
import app.absentmotion.model.cameraFov
import app.absentmotion.model.effects
import app.absentmotion.model.keyframes
import app.absentmotion.model.mediaTimed
import app.absentmotion.model.valueAt
import app.absentmotion.model.formatColor
import app.absentmotion.model.formatFloats
import app.absentmotion.model.trimmedTo
import app.absentmotion.model.withContent
import app.absentmotion.model.withFont
import app.absentmotion.model.withTextSize
import app.absentmotion.platform.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object ProjectTools {

    val all: List<Tool> = listOf(
        tool("projects_list", "List projects in the library with id, title, size and duration.", schema()) { b, _ ->
            val list = withContext(Dispatchers.IO) { b.store.list() }.sortedByDescending { it.modified }
            JSONObject().put("projects", JSONArray().apply {
                list.take(200).forEach { i ->
                    put(JSONObject().put("id", i.id).put("title", i.title).put("width", i.width).put("height", i.height)
                        .put("fps", i.fps).put("durationMs", i.durationMs).put("modified", i.modified).put("element", i.isElement))
                }
            }).put("open", b.host.editor?.projectId ?: JSONObject.NULL).toString()
        },

        tool("project_info", "Details of the open project: title, size, fps, duration, layers count, media and bookmarks.", schema()) { b, _ ->
            val e = McpTools.editorOf(b)
            val s = e.scene
            JSONObject().put("id", e.projectId).put("title", s.title).put("width", s.width).put("height", s.height).put("fps", s.fps)
                .put("durationMs", s.totalTime).put("playheadMs", e.timeMs).put("selectedId", e.selectedId?.toString() ?: JSONObject.NULL)
                .put("bgColor", formatColor(s.bgColor)).put("layerCount", s.layers.size)
                .put("canUndo", e.canUndo).put("canRedo", e.canRedo).put("groupPath", JSONArray(e.groupPath.map { it.toString() }))
                .put("bookmarks", JSONArray(s.bookmarks)).put("media", mediaArray(s).getJSONArray("media")).toString()
        },

        tool("project_open", "Open a project by id in the editor.", schema("id", required = listOf("id"))) { b, a ->
            val id = McpTools.string(a, "id")
            McpTools.need(b.store.exists(id), "no project with id $id")
            b.host.open(id)
            waitFor(b, id)
            JSONObject().put("opened", id).toString()
        },

        tool("project_create", "Create a new project and open it.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("title", JSONObject().put("type", "string"))
                .put("width", JSONObject().put("type", "integer"))
                .put("height", JSONObject().put("type", "integer"))
                .put("fps", JSONObject().put("type", "integer"))
                .put("bgColor", JSONObject().put("type", "string").put("description", "#AARRGGBB"))
                .put("open", JSONObject().put("type", "boolean")))) { b, a ->
            val title = McpTools.string(a, "title", "MCP Project").take(80)
            val w = McpTools.int(a, "width", 1080).coerceIn(16, 8192)
            val h = McpTools.int(a, "height", 1920).coerceIn(16, 8192)
            val fps = McpTools.int(a, "fps", 30).coerceIn(1, 120)
            val bg = McpTools.optString(a, "bgColor")?.let(::color) ?: 0xFF000000.toInt()
            val scene = Scene.create(title, w, h, fps, bg)
            val id = withContext(Dispatchers.IO) { b.store.create(scene) }
            if (McpTools.bool(a, "open", true)) {
                b.host.open(id)
                waitFor(b, id)
            }
            JSONObject().put("id", id).put("title", title).put("width", w).put("height", h).put("fps", fps).toString()
        },

        tool("project_save", "Save pending edits of the open project to disk.", schema()) { b, _ ->
            val e = McpTools.editorOf(b)
            val id = e.projectId
            withContext(Dispatchers.IO) { e.saver.flush().get() }
            JSONObject().put("saved", id).toString()
        },

        tool("history_step", "Undo or redo one step of the open editor history, including manual edits. Verify project_info.id and the latest edit first.", JSONObject()
            .put("type", "object").put("required", JSONArray(listOf("projectId", "action"))).put("properties", JSONObject()
                .put("projectId", JSONObject().put("type", "string"))
                .put("action", JSONObject().put("type", "string").put("enum", JSONArray(listOf("undo", "redo")))))) { b, a ->
            val e = McpTools.editorOf(b)
            McpTools.need(e.projectId == a.optString("projectId") && !e.playing, "check projectId and pause playback")
            val action = a.optString("action")
            when (action) {
                "undo" -> {
                    McpTools.need(e.canUndo, "nothing to undo")
                    e.undo()
                }
                "redo" -> {
                    McpTools.need(e.canRedo, "nothing to redo")
                    e.redo()
                }
                else -> throw ToolStop("action must be undo or redo")
            }
            JSONObject().put("action", action).put("canUndo", e.canUndo).put("canRedo", e.canRedo).toString()
        },

        tool("project_update", "Change the open project's title, size, fps, background colour or duration.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("title", JSONObject().put("type", "string"))
                .put("width", JSONObject().put("type", "integer"))
                .put("height", JSONObject().put("type", "integer"))
                .put("fps", JSONObject().put("type", "integer"))
                .put("bgColor", JSONObject().put("type", "string"))
                .put("durationMs", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            e.edit { s ->
                var next = s
                McpTools.optString(a, "title")?.let { next = next.withTitle(it.take(120)) }
                val w = McpTools.optInt(a, "width") ?: next.width
                val h = McpTools.optInt(a, "height") ?: next.height
                val fps = McpTools.optInt(a, "fps") ?: next.fps
                val bg = McpTools.optString(a, "bgColor")?.let(::color) ?: next.bgColor
                if (w != next.width || h != next.height || fps != next.fps || bg != next.bgColor) {
                    next = next.withSettings(w.coerceIn(16, 8192), h.coerceIn(16, 8192), fps.coerceIn(1, 120), bg)
                }
                McpTools.optInt(a, "durationMs")?.let { ms ->
                    val longest = next.layers.maxOfOrNull { it.endTime } ?: 0
                    val end = ms.coerceAtLeast(maxOf(longest, 1))
                    next = Scene(next.node.with("totalTime", "$end"))
                }
                next
            }
            JSONObject().put("id", e.projectId).put("title", e.scene.title).put("width", e.scene.width).put("height", e.scene.height)
                .put("fps", e.scene.fps).put("durationMs", e.scene.totalTime).toString()
        },

        tool("layers_list", "List the layers of the open project with transforms, timing, text and effects.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("kind", JSONObject().put("type", "string").put("description", "filter by kind: shape, text, audio, embedScene, camera, model, nullobj, light"))
                .put("includeHidden", JSONObject().put("type", "boolean")))) { b, a ->
            val e = McpTools.editorOf(b)
            val kind = McpTools.optString(a, "kind")
            val hidden = McpTools.bool(a, "includeHidden", true)
            val t = e.sampleMs
            val layers = e.scene.layers.filter { (kind == null || it.kind == kind) && (hidden || !it.hidden) }
            JSONObject().put("timeMs", e.timeMs).put("layers", JSONArray().apply { layers.take(600).forEach { put(layerJson(it, t, e.scene.fps)) } }).toString()
        },

        tool("layer_info", "Get one layer in detail: transforms, text, size, effects with parameters, keyframes.", schema("id", required = listOf("id"))) { b, a ->
            val e = McpTools.editorOf(b)
            val id = McpTools.layerIds(a, "id")?.firstOrNull() ?: throw ToolStop("id is required")
            val layer = e.scene.layer(id) ?: throw ToolStop("no layer $id")
            layerJson(layer, e.sampleMs, e.scene.fps, detail = true).toString()
        },

        tool("layer_fit", "Centre and resize a layer using rendered bounds. fit shows the whole layer, fill covers the canvas, stretch changes aspect ratio. Adjusts all location and scale keys relative to atMs.", JSONObject()
            .put("type", "object").put("required", JSONArray(listOf("id", "mode"))).put("properties", JSONObject()
                .put("id", JSONObject().put("type", "string"))
                .put("mode", JSONObject().put("type", "string").put("enum", JSONArray(listOf("fit", "fill", "stretch"))))
                .put("atMs", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            val scene = e.scene
            val id = a.optString("id").toLongOrNull() ?: throw ToolStop("invalid id")
            val layer = scene.layer(id) ?: throw ToolStop("no layer $id")
            val mode = a.optString("mode")
            McpTools.need(mode in listOf("fit", "fill", "stretch"), "choose fit, fill or stretch")
            val at = if (a.has("atMs")) integer(a.opt("atMs"), "atMs") else e.sampleMs.coerceIn(layer.startTime, layer.endTime)
            McpTools.need(!layer.locked && layer.activeAt(at), "layer must be visible and unlocked at $at ms")
            val bounds = e.engine.layerBounds(id, at) ?: throw ToolStop("cannot measure layer at $at ms")
            McpTools.need(b.host.editor === e && e.scene.node === scene.node && !e.playing, "scene changed or playing, pause and retry")
            e.edit { it.fittedToCanvas(id, bounds, mode, at) ?: throw ToolStop("cannot fit layer $id") }
            JSONObject().put("id", "$id").put("mode", mode).put("atMs", at).toString()
        },

        tool("layer_update", "Update a layer's label, timing, transforms, colour, text content, opacity or lock/hidden state.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("id")).put("properties", JSONObject()
                .put("id", JSONObject().put("type", "string"))
                .put("label", JSONObject().put("type", "string"))
                .put("startMs", JSONObject().put("type", "integer"))
                .put("endMs", JSONObject().put("type", "integer"))
                .put("x", JSONObject().put("type", "number"))
                .put("y", JSONObject().put("type", "number"))
                .put("rotation", JSONObject().put("type", "number"))
                .put("scaleX", JSONObject().put("type", "number"))
                .put("scaleY", JSONObject().put("type", "number"))
                .put("opacity", JSONObject().put("type", "number"))
                .put("color", JSONObject().put("type", "string"))
                .put("text", JSONObject().put("type", "string"))
                .put("font", JSONObject().put("type", "string"))
                .put("textSize", JSONObject().put("type", "number"))
                .put("locked", JSONObject().put("type", "boolean"))
                .put("hidden", JSONObject().put("type", "boolean")))) { b, a ->
            val e = McpTools.editorOf(b)
            val id = McpTools.layerIds(a, "id")?.firstOrNull() ?: throw ToolStop("id is required")
            McpTools.need(e.scene.layer(id) != null, "no layer $id")
            e.edit { s ->
                s.update(id, e.sampleMs) { l ->
                    var n = l
                    McpTools.optString(a, "label")?.let { n = n.withLabel(it.take(80)) }
                    val start = McpTools.optInt(a, "startMs")
                    val end = McpTools.optInt(a, "endMs")
                    if (start != null || end != null) {
                        val st = (start ?: n.startTime).coerceAtLeast(0)
                        val en = (end ?: n.endTime).coerceAtLeast(st + 1)
                        n = n.withTimes(st, en)
                    }
                    if (a.has("x") || a.has("y")) {
                        val loc = n.location
                        n = n.withTransform("location", McpTools.float(a, "x", loc.getOrElse(0) { 0f }), McpTools.float(a, "y", loc.getOrElse(1) { 0f }), loc.getOrElse(2) { 0f })
                    }
                    if (a.has("rotation")) n = n.withRotation(McpTools.float(a, "rotation", n.rotation))
                    if (a.has("scaleX") || a.has("scaleY")) {
                        val sc = n.scale
                        n = n.withTransform("scale", McpTools.float(a, "scaleX", sc.getOrElse(0) { 1f }), McpTools.float(a, "scaleY", sc.getOrElse(1) { 1f }))
                    }
                    if (a.has("opacity")) n = n.withTransform("opacity", McpTools.float(a, "opacity", n.opacity).coerceIn(0f, 1f))
                    McpTools.optString(a, "color")?.let { c -> n = n.withFill("color", color(c)) }
                    if (n.kind == "text") {
                        McpTools.optString(a, "text")?.let { n = n.withContent(it) }
                        McpTools.optString(a, "font")?.let { n = n.withFont(it) }
                        if (a.has("textSize")) n = n.withTextSize(McpTools.float(a, "textSize", 18f))
                    }
                    if (a.has("locked")) n = n.withLock(if (McpTools.bool(a, "locked", false)) "all" else null)
                    if (a.has("hidden")) n = n.withHidden(McpTools.bool(a, "hidden", false))
                    n
                }
            }
            JSONObject().put("updated", id.toString()).toString()
        },

        tool("layer_delete", "Delete layers by id.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("ids")).put("properties", JSONObject()
                .put("ids", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))))) { b, a ->
            val e = McpTools.editorOf(b)
            val ids = McpTools.layerIds(a)?.takeIf { it.isNotEmpty() } ?: throw ToolStop("ids are required")
            e.edit { s -> ids.fold(s) { acc, id -> acc.remove(id) } }
            JSONObject().put("deleted", JSONArray(ids.map { it.toString() })).toString()
        },

        tool("layer_duplicate", "Duplicate one or more layers and return the new ids.", schema("ids", "array", required = listOf("ids"))) { b, a ->
            val e = McpTools.editorOf(b)
            val ids = McpTools.layerIds(a)?.takeIf { it.isNotEmpty() } ?: throw ToolStop("ids are required")
            val made = ArrayList<Long>()
            e.edit { s ->
                val source = ids.mapNotNull { s.layer(it) }
                val copies = copyLayers(source, preserveOutsideParents = true, newId = s.freeLayerIds())
                made += copies.map { it.id }
                copies.fold(s) { acc, l -> acc.add(l) }
            }
            JSONObject().put("ids", JSONArray(made.map { it.toString() })).toString()
        },

        tool("layer_reorder", "Move a layer to a new z-order index (0 = bottom).", JSONObject()
            .put("type", "object").put("required", JSONArray().put("id").put("index")).put("properties", JSONObject()
                .put("id", JSONObject().put("type", "string"))
                .put("index", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            val id = McpTools.layerIds(a, "id")?.firstOrNull() ?: throw ToolStop("id is required")
            val index = McpTools.int(a, "index", 0)
            McpTools.need(e.scene.layer(id) != null, "no layer $id")
            e.edit { it.reorder(id, index) }
            JSONObject().put("moved", id.toString()).put("index", index).toString()
        },

        tool("media_list", "List the project's media (videos, pictures, sounds) with the layer ids that use them.", schema()) { b, _ ->
            mediaArray(McpTools.editorOf(b).scene).toString()
        },

        tool("device_media_list", "List media on the device (gallery videos, pictures and sounds) for import; returns uri, name, kind, durationMs.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("kind", JSONObject().put("type", "string").put("description", "video, image, audio or empty for all"))
                .put("limit", JSONObject().put("type", "integer"))
                .put("query", JSONObject().put("type", "string")))) { b, a ->
            val kind = McpTools.optString(a, "kind")?.lowercase()
            val query = McpTools.optString(a, "query")?.lowercase()
            val limit = McpTools.int(a, "limit", 60).coerceIn(1, 500)
            val out = JSONArray()
            if (kind.isNullOrEmpty() || kind == "video" || kind == "image") {
                val visual = app.absentmotion.media.deviceMedia(b.context).filter { m ->
                    (kind.isNullOrEmpty() || (kind == "video" && m.video) || (kind == "image" && !m.video)) &&
                        (query == null || m.name.lowercase().contains(query))
                }.take(limit)
                visual.forEach { m ->
                    out.put(JSONObject().put("uri", m.uri.toString()).put("name", m.name).put("kind", if (m.video) "video" else "image")
                        .put("durationMs", m.durationMs).put("album", m.album))
                }
            }
            if (kind.isNullOrEmpty() || kind == "audio") {
                val sounds = app.absentmotion.audio.deviceAudio(b.context).filter {
                    query == null || it.title.lowercase().contains(query) || it.name.lowercase().contains(query)
                }.take(limit)
                sounds.forEach { s -> out.put(JSONObject().put("uri", s.uri).put("name", s.title.ifBlank { s.name }).put("kind", "audio").put("durationMs", s.durationMs)) }
            }
            JSONObject().put("media", out).toString()
        },

        tool("media_import", "Add a device media uri to the open project as a new layer. Optional startMs, source trim (fromMs/toMs) and label.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("uri")).put("properties", JSONObject()
                .put("uri", JSONObject().put("type", "string"))
                .put("kind", JSONObject().put("type", "string").put("description", "video, image or audio; auto-detected if omitted"))
                .put("startMs", JSONObject().put("type", "integer"))
                .put("fromMs", JSONObject().put("type", "integer").put("description", "trim source start"))
                .put("toMs", JSONObject().put("type", "integer").put("description", "trim source end"))
                .put("durationMs", JSONObject().put("type", "integer").put("description", "still image duration"))
                .put("label", JSONObject().put("type", "string")))) { b, a ->
            val e = McpTools.editorOf(b)
            val uri = McpTools.string(a, "uri")
            val kind = McpTools.optString(a, "kind")?.lowercase()
            val parsed = Uri.parse(uri)
            val media: MediaDeclaration = when (kind) {
                "audio" -> audioDeclaration(b.context, parsed) ?: throw ToolStop("not an audio file")
                "image" -> app.absentmotion.media.imageDeclaration(b.context, parsed) ?: throw ToolStop("not an image")
                "video" -> app.absentmotion.media.videoDeclaration(b.context, parsed) ?: throw ToolStop("not a video")
                else -> app.absentmotion.media.mediaDeclaration(b.context, parsed) ?: audioDeclaration(b.context, parsed) ?: throw ToolStop("unsupported media")
            }
            val kept = withContext(Dispatchers.IO) { e.keepCopy(b.context, media, always = true) }
            McpTools.need(b.host.editor === e, "project changed during import")
            val start = McpTools.int(a, "startMs", 0).coerceAtLeast(0)
            val sourceFrom = McpTools.int(a, "fromMs", 0).coerceAtLeast(0)
            val sourceTo = McpTools.optInt(a, "toMs")
            var outId = 0L
            e.edit { s ->
                val frameAt = s.frameAt(start)
                val base: Layer? = when {
                    kept.type.startsWith("audio/") -> s.audioLayer(kept, frameAt)
                    kept.type.startsWith("video/") -> s.videoLayer(kept, frameAt)
                    else -> s.imageLayer(kept, frameAt, 1)?.let { image ->
                        val duration = McpTools.int(a, "durationMs", 2000).coerceAtLeast(1)
                        image.withTimes(image.startTime, s.endTimeFor(frameAt, duration))
                    }
                }
                if (base == null) return@edit s
                var layer: Layer = base
                McpTools.optString(a, "label")?.let { layer = layer.withLabel(it.take(80)) }
                val mediaLen = if (kept.duration > 0) (kept.duration / 1000).toInt() else (sourceTo ?: 1)
                if (sourceFrom > 0 || sourceTo != null) {
                    val from = sourceFrom.coerceIn(0, (mediaLen - 1).coerceAtLeast(0))
                    val to = (sourceTo ?: mediaLen).coerceIn(from + 1, mediaLen.coerceAtLeast(from + 1))
                    layer = layer.trimmedTo(layer.startTime, layer.startTime + (to - from), mediaLen)
                    layer = layer.copy(node = layer.node.with("inTime", "$from").with("outTime", "$to"))
                }
                outId = layer.id
                s.add(layer, listOf(kept))
            }
            McpTools.need(outId != 0L, "could not add media (unsupported or unreadable)")
            val imported = e.scene.layer(outId) ?: throw ToolStop("media layer was not added")
            JSONObject().put("layerId", outId.toString()).put("uri", kept.uri).put("type", kept.type)
                .put("startMs", imported.startTime).put("endMs", imported.endTime).toString()
        },

        tool("media_remove", "Remove a media declaration from the open project, plus any layers that use it.", schema("uri", required = listOf("uri"))) { b, a ->
            val e = McpTools.editorOf(b)
            val uri = McpTools.string(a, "uri")
            e.edit { s ->
                val users = s.layers.filter { it.node["src"] == uri || it.mediaFill?.uri == uri }.map { it.id }
                users.fold(s) { acc, id -> acc.remove(id) }
            }
            JSONObject().put("removed", uri).toString()
        },

        tool("bookmarks_list", "List bookmarks (ms) in the open project.", schema()) { b, _ ->
            JSONObject().put("bookmarks", JSONArray(McpTools.editorOf(b).scene.bookmarks)).toString()
        },

        tool("bookmarks_set", "Replace the project bookmarks with the given times in ms.", schema("times", "array", required = listOf("times"))) { b, a ->
            val e = McpTools.editorOf(b)
            val times = when (val raw = a.opt("times")) {
                null -> emptyList()
                is JSONArray -> List(raw.length()) { raw.optInt(it) }
                is String -> raw.split(',').mapNotNull { it.trim().toIntOrNull() }
                else -> emptyList()
            }.filter { it >= 0 }.sorted()
            e.edit { it.withoutBookmarks().withBookmarks(times) }
            JSONObject().put("bookmarks", JSONArray(times)).toString()
        },

        tool("shapes_list", "List parametric shape ids available for shape_add (e.g. .rect, .circle, .star).", schema()) { _, _ ->
            val names = app.absentmotion.model.ShapeCatalog.all
            JSONObject().put("shapes", JSONArray().apply {
                names.take(200).forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("fillType", it.fillType)) }
            }).toString()
        },

        tool("shape_add", "Add a new shape layer to the open project (width/height are full sizes in pixels).", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("shape", JSONObject().put("type", "string").put("description", "shape id like .rect or .circle"))
                .put("x", JSONObject().put("type", "number"))
                .put("y", JSONObject().put("type", "number"))
                .put("width", JSONObject().put("type", "number"))
                .put("height", JSONObject().put("type", "number"))
                .put("color", JSONObject().put("type", "string").put("description", "#RRGGBB or #AARRGGBB"))
                .put("startMs", JSONObject().put("type", "integer"))
                .put("endMs", JSONObject().put("type", "integer"))
                .put("rotation", JSONObject().put("type", "number"))
                .put("label", JSONObject().put("type", "string")))) { b, a ->
            val e = McpTools.editorOf(b)
            val sid = McpTools.string(a, "shape", ".rect")
            val def = app.absentmotion.model.ShapeCatalog.byId(sid) ?: throw ToolStop("unknown shape $sid; call shapes_list")
            val fill = color(McpTools.optString(a, "color") ?: "#ffffffff")
            var outId = 0L
            e.edit { s ->
                val start = McpTools.int(a, "startMs", 0).coerceAtLeast(0)
                val end = McpTools.optInt(a, "endMs")?.coerceAtLeast(start + 1) ?: (start + 3000)
                val layer = Layer(XmlNode("shape", linkedMapOf(
                    "id" to "${Layer.newId()}", "label" to (McpTools.optString(a, "label") ?: def.name),
                    "startTime" to "$start", "endTime" to "$end",
                    "fillType" to def.fillType, "mediaFillMode" to "fill", "s" to def.id,
                )))
                    .withTransform("location", McpTools.float(a, "x", s.width / 2f), McpTools.float(a, "y", s.height / 2f), 0f)
                    .withProp("size", "vec2", McpTools.float(a, "width", 200f) / 2f, McpTools.float(a, "height", 200f) / 2f)
                    .let { l -> if (def.fillType == "color") l.withFill("color", fill) else l }
                    .let { l -> if (a.has("rotation")) l.withRotation(McpTools.float(a, "rotation", 0f)) else l }
                outId = layer.id
                s.add(layer)
            }
            JSONObject().put("layerId", outId.toString()).toString()
        },

        tool("text_add", "Add a text layer to the open project.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("text")).put("properties", JSONObject()
                .put("text", JSONObject().put("type", "string"))
                .put("x", JSONObject().put("type", "number"))
                .put("y", JSONObject().put("type", "number"))
                .put("size", JSONObject().put("type", "number").put("description", "text size in project units, default 18"))
                .put("color", JSONObject().put("type", "string"))
                .put("font", JSONObject().put("type", "string").put("description", "e.g. googlefonts?name=Roboto&weight=700"))
                .put("align", JSONObject().put("type", "string"))
                .put("wrapWidth", JSONObject().put("type", "integer"))
                .put("startMs", JSONObject().put("type", "integer"))
                .put("endMs", JSONObject().put("type", "integer"))
                .put("rotation", JSONObject().put("type", "number"))
                .put("stroke", JSONObject().put("type", "string").put("description", "#RRGGBB outline colour"))
                .put("bold", JSONObject().put("type", "boolean")))) { b, a ->
            val e = McpTools.editorOf(b)
            val fill = color(McpTools.optString(a, "color") ?: "#ffffffff")
            val text = McpTools.string(a, "text")
            var outId = 0L
            e.edit { s ->
                val start = McpTools.int(a, "startMs", 0).coerceAtLeast(0)
                val end = McpTools.optInt(a, "endMs")?.coerceAtLeast(start + 1) ?: (start + 3000)
                val font = McpTools.optString(a, "font") ?: ("googlefonts?name=Roboto&weight=" + (if (McpTools.bool(a, "bold", true)) "900" else "400"))
                var layer = Layer(XmlNode("text", linkedMapOf(
                    "id" to "${Layer.newId()}", "label" to text.take(40),
                    "startTime" to "$start", "endTime" to "$end",
                    "fillType" to "color", "mediaFillMode" to "fill",
                    "size" to formatFloats(floatArrayOf(McpTools.float(a, "size", 18f))),
                    "font" to font, "wrapWidth" to "${McpTools.int(a, "wrapWidth", s.width - 80)}",
                    "align" to McpTools.string(a, "align", "center"), "textMetrics" to "pixel",
                )))
                    .withTransform("location", McpTools.float(a, "x", s.width / 2f), McpTools.float(a, "y", s.height / 2f), 0f)
                    .withFill("color", fill)
                    .withContent(text)
                    .let { l -> if (a.has("rotation")) l.withRotation(McpTools.float(a, "rotation", 0f)) else l }
                McpTools.optString(a, "stroke")?.let { sc ->
                    val c = color(sc)
                    layer = layer.copy(node = layer.node.copy(children = layer.node.children + XmlNode("border", mapOf("direction" to "outside", "id" to "1"),
                        listOf(XmlNode("color", mapOf("value" to formatColor(c))), XmlNode("size", mapOf("value" to "6.0"))))))
                }
                outId = layer.id
                s.add(layer)
            }
            JSONObject().put("layerId", outId.toString()).toString()
        },

        tool("text_update", "Change the text, font, size or colour of a text layer.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("id").put("text")).put("properties", JSONObject()
                .put("id", JSONObject().put("type", "string"))
                .put("text", JSONObject().put("type", "string"))
                .put("font", JSONObject().put("type", "string"))
                .put("size", JSONObject().put("type", "number"))
                .put("color", JSONObject().put("type", "string")))) { b, a ->
            val e = McpTools.editorOf(b)
            val id = McpTools.layerIds(a, "id")?.firstOrNull() ?: throw ToolStop("id is required")
            McpTools.need(e.scene.layer(id)?.kind == "text", "layer $id is not a text layer")
            val text = McpTools.string(a, "text")
            e.edit { s ->
                s.update(id, e.sampleMs) { l ->
                    var n = l.withContent(text)
                    McpTools.optString(a, "font")?.let { n = n.withFont(it) }
                    if (a.has("size")) n = n.withTextSize(McpTools.float(a, "size", 18f))
                    McpTools.optString(a, "color")?.let { c -> n = n.withFill("color", color(c)) }
                    n
                }
            }
            JSONObject().put("updated", id.toString()).toString()
        },
    )

    private suspend fun waitFor(b: McpBridge, id: String) {
        var tries = 0
        while (b.host.editor?.projectId != id && tries++ < 100) delay(100)
        McpTools.need(b.host.editor?.projectId == id, "project $id did not open")
    }

    fun layerJson(layer: Layer, t: Int, fps: Int, detail: Boolean = false): JSONObject {
        val l = layer.at(t, fps)
        val obj = JSONObject()
            .put("id", layer.id.toString())
            .put("kind", layer.kind)
            .put("label", layer.label)
            .put("startMs", layer.startTime)
            .put("endMs", layer.endTime)
            .put("x", l.location.getOrElse(0) { 0f })
            .put("y", l.location.getOrElse(1) { 0f })
            .put("z", l.location.getOrElse(2) { 0f })
            .put("parent", layer.node["parent"] ?: JSONObject.NULL)
            .put("blend", layer.node["blending"] ?: "normal")
            .put("clippingMask", layer.node["clippingMask"] == "true")
            .put("rotation", l.rotation)
            .put("scaleX", l.scale.getOrElse(0) { 1f })
            .put("scaleY", l.scale.getOrElse(1) { 1f })
            .put("opacity", l.opacity)
            .put("hidden", layer.hidden)
            .put("locked", layer.locked)
        if (layer.kind == "text") obj.put("text", layer.node.child("content")?.text ?: "")
        layer.mediaFill?.let { obj.put("mediaUri", it.uri) }
        layer.soundUri?.let { obj.put("soundUri", it) }
        if (layer.effects.isNotEmpty()) obj.put("effects", JSONArray().apply { layer.effects.forEachIndexed { i, e -> put(effectJson(e, l.t).put("index", i)) } })
        if (detail) {
            obj.put("sampleMs", t).put("color", formatColor(l.fillColor))
            obj.put("pivot", JSONArray(l.pivot.toList())).put("tilt", JSONArray(l.tilt.toList())).put("skew", JSONArray(l.skew.toList()))
            if (layer.kind == "camera") obj.put("fov", l.cameraFov)
            if (layer.mediaTimed) {
                obj.put("inTime", layer.node["inTime"]?.toIntOrNull() ?: 0)
                    .put("outTime", layer.node["outTime"]?.toIntOrNull() ?: JSONObject.NULL)
                    .put("speedCurve", TimelineTools.curveJson(layer))
            }
            obj.put("shape", layer.shape)
            if (layer.kind == "text") {
                obj.put("font", layer.node["font"] ?: JSONObject.NULL)
                obj.put("textSize", layer.node["size"]?.toFloatOrNull() ?: JSONObject.NULL)
            }
            val size = l.prop("size")
            obj.put("size", JSONObject().put("width", (size?.getOrNull(0) ?: 0f) * 2f).put("height", (size?.getOrNull(1) ?: 0f) * 2f))
            val keys = JSONArray()
            fun addTrack(n: XmlNode, index: Int? = null) {
                if (n.keyframes.isEmpty()) return
                val name = if (index == null) n.name else n["name"].orEmpty()
                val track = JSONObject().put("property", name).put("layerId", layer.id.toString())
                if (index != null) track.put("effectIndex", index)
                keys.put(track.put("keys", JSONArray(n.keyframes.map { k ->
                    val ms = layer.timeOf(k.t)
                    val value: Any = when {
                        n["type"] == "string" -> k.v
                        index == null && name == "rotation" -> k.v.toFloatOrNull()?.let { -it } ?: k.v
                        index == null && name == "skew" -> JSONArray(k.v.split(',').map { Math.toDegrees(it.toDoubleOrNull() ?: 0.0) })
                        ',' in k.v -> JSONArray(k.v.split(',').map { it.toFloatOrNull() ?: it })
                        else -> k.v.toFloatOrNull() ?: k.v.toBooleanStrictOrNull() ?: k.v
                    }
                    JSONObject().put("atMs", ms).put("ms", ms).put("value", value).put("easing", k.e ?: "linear")
                })))
            }
            layer.node.child("transform")?.children?.forEach { addTrack(it) }
            layer.node.child("fov")?.let { addTrack(it) }
            layer.node.child("fillColor")?.let { addTrack(it) }
            layer.effects.forEachIndexed { i, effect ->
                effect.children.filter { it.name == "property" }.forEach { addTrack(it, i) }
            }
            if (keys.length() > 0) obj.put("keyframes", keys)
        }
        return obj
    }

    private fun effectJson(e: XmlNode, t: Float): JSONObject {
        val obj = JSONObject().put("id", e["id"] ?: "").put("hidden", e["hidden"] == "true")
        val props = JSONObject()
        e.children.forEach { c -> if (c.name == "property") props.put(c["name"] ?: "", c.valueAt(t) ?: "") }
        if (props.length() > 0) obj.put("params", props)
        return obj
    }

    fun mediaArray(s: Scene): JSONObject = JSONObject().put("media", JSONArray().apply {
        s.media.forEach { m ->
            val users = s.layers.filter { it.node["src"] == m.uri || it.mediaFill?.uri == m.uri }.map { it.id.toString() }
            put(JSONObject().put("uri", m.uri).put("name", m.title.ifEmpty { m.filename }).put("type", m.type)
                .put("durationMs", m.duration / 1000).put("width", m.width).put("height", m.height).put("layers", JSONArray(users)))
        }
    })
}
