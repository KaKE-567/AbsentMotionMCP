package app.absentmotion.mcp

import app.absentmotion.audio.BeatBand
import app.absentmotion.audio.BeatMode
import app.absentmotion.audio.audioDeclaration
import app.absentmotion.audio.soundUri
import app.absentmotion.editor.analyzeLayerBeats
import app.absentmotion.editor.audioLayer
import app.absentmotion.editor.imageLayer
import app.absentmotion.editor.keepCopy
import app.absentmotion.editor.videoLayer
import app.absentmotion.export.Codec
import app.absentmotion.export.Container
import app.absentmotion.export.ExportKind
import app.absentmotion.export.ExportRun
import app.absentmotion.export.Exporter
import app.absentmotion.export.MediaStoreExport
import app.absentmotion.export.defaultSettings
import app.absentmotion.model.Animations
import app.absentmotion.model.Layer
import app.absentmotion.model.MotionSlot
import app.absentmotion.model.Scene
import app.absentmotion.model.TransitionKind
import app.absentmotion.model.XmlNode
import app.absentmotion.model.addEffect
import app.absentmotion.model.formatColor
import app.absentmotion.model.formatFloats
import app.absentmotion.model.parseColor
import app.absentmotion.model.withAnimation
import app.absentmotion.model.withContent
import app.absentmotion.model.withTransition
import app.absentmotion.platform.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

internal object AmvTools {

    private class Style(
        val transitions: List<String>,
        val inAnimations: List<String>,
        val outAnimations: List<String>,
        val effects: List<Pair<String, JSONObject>>,
        val beatEffect: String?,
        val beatParams: JSONObject,
        val titleSize: Float,
        val titleColor: String,
        val titleStroke: String?,
        val titleFont: String,
    )

    private val styles: Map<String, Style> = mapOf(
        "amv" to Style(
            transitions = listOf("flash", "cross-dissolve", "zoom-in", "whip-pan", "glitch", "slide-left", "flash-cut"),
            inAnimations = listOf("zoom-in", "fade", "whip-zoom", "pop"),
            outAnimations = listOf("zoom-out", "fade", "blur"),
            effects = listOf(
                "absent.exposure" to JSONObject().put("stops", 0.15f),
                "absent.vignette" to JSONObject().put("strength", 0.45f),
            ),
            beatEffect = "absent.beatflash",
            beatParams = JSONObject().put("strength", 0.55f).put("color", "#ffffff").put("decay", 0.35f),
            titleSize = 56f, titleColor = "#ffffffff", titleStroke = "#ff000000", titleFont = "googlefonts?name=Roboto&weight=900",
        ),
        "hyper" to Style(
            transitions = listOf("flash-cut", "glitch-snap", "zoom-punch", "whip-pan-shake", "spin-whip", "shake", "flash"),
            inAnimations = listOf("hard-impact", "impact-flash", "whip-zoom", "flash-pop", "pop"),
            outAnimations = listOf("zoom-out", "blur", "fade"),
            effects = listOf(
                "absent.exposure" to JSONObject().put("stops", 0.25f),
                "absent.vignette" to JSONObject().put("strength", 0.5f),
                "absent.autoshake" to JSONObject().put("magnitude", 6f).put("frequency", 3f),
            ),
            beatEffect = "absent.beatflash",
            beatParams = JSONObject().put("strength", 0.85f).put("color", "#ffffff").put("decay", 0.3f),
            titleSize = 64f, titleColor = "#ffffffff", titleStroke = "#ff110000", titleFont = "googlefonts?name=Roboto&weight=900",
        ),
        "glitch" to Style(
            transitions = listOf("glitch", "glitch-snap", "pixelate", "shake", "flash-cut"),
            inAnimations = listOf("twitch", "hard-impact", "pop", "fade"),
            outAnimations = listOf("glitch-snap", "fade"),
            effects = listOf(
                "absent.rgbsplit" to JSONObject().put("strength", 0.02f),
                "absent.glitch" to JSONObject().put("intensity", 0.25f),
                "absent.vignette" to JSONObject().put("strength", 0.55f),
            ),
            beatEffect = "absent.beatglitch",
            beatParams = JSONObject().put("strength", 0.6f).put("slices", 10f).put("decay", 0.3f),
            titleSize = 60f, titleColor = "#ff00f0ff", titleStroke = "#ffff00a0", titleFont = "googlefonts?name=Roboto&weight=900",
        ),
        "cinematic" to Style(
            transitions = listOf("cross-dissolve", "dip-black", "push-left", "wipe-right", "blur"),
            inAnimations = listOf("fade", "zoom-in"),
            outAnimations = listOf("fade", "zoom-out"),
            effects = listOf(
                "absent.exposure" to JSONObject().put("stops", -0.1f),
                "absent.vignette" to JSONObject().put("strength", 0.6f).put("feather", 0.7f),
            ),
            beatEffect = "absent.beatzoom",
            beatParams = JSONObject().put("strength", 0.06f).put("decay", 0.5f),
            titleSize = 48f, titleColor = "#fff4f0e6", titleStroke = null, titleFont = "googlefonts?name=Lora&weight=700",
        ),
        "clean" to Style(
            transitions = listOf("cross-dissolve", "push-left", "slide-up", "zoom-in"),
            inAnimations = listOf("fade", "slide-up", "zoom-in"),
            outAnimations = listOf("fade", "slide-down"),
            effects = emptyList(),
            beatEffect = null,
            beatParams = JSONObject(),
            titleSize = 52f, titleColor = "#ffffffff", titleStroke = null, titleFont = "googlefonts?name=Roboto&weight=900",
        ),
    )

    val all: List<Tool> = listOf(
        tool("amv_plan", "Plan an AMV edit without changing the project: detects beats (from musicUri or the project's audio, or a fixed-bpm grid) and returns the beat list, clip segments, style transitions/effects and role tasks for a swarm agent team.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("musicUri", JSONObject().put("type", "string").put("description", "audio uri from device_media_list; optional if the project already has audio"))
                .put("style", JSONObject().put("type", "string").put("description", "amv, hyper, glitch, cinematic or clean"))
                .put("beatMode", JSONObject().put("type", "string").put("description", "beats (detect from audio) or grid (fixed bpm)"))
                .put("bpm", JSONObject().put("type", "number"))
                .put("segmentMs", JSONObject().put("type", "integer").put("description", "segment length for grid mode"))
                .put("sensitivity", JSONObject().put("type", "number"))
                .put("maxSegments", JSONObject().put("type", "integer")))) { b, a -> plan(b, a).toString() },

        tool("amv_auto_edit", "Build an AMV edit in the open project: imports the clips and song, cuts clips to the beat grid, applies style transitions, in/out animations, effects, beat flashes, bookmarks and a title, then saves and returns a summary.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("uris")).put("properties", JSONObject()
                .put("uris", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")).put("description", "video/image uris from device_media_list"))
                .put("musicUri", JSONObject().put("type", "string").put("description", "audio uri for the song"))
                .put("style", JSONObject().put("type", "string").put("description", "amv, hyper, glitch, cinematic or clean"))
                .put("title", JSONObject().put("type", "string"))
                .put("newProject", JSONObject().put("type", "boolean").put("description", "create a fresh project and open it first"))
                .put("projectTitle", JSONObject().put("type", "string"))
                .put("width", JSONObject().put("type", "integer"))
                .put("height", JSONObject().put("type", "integer"))
                .put("fps", JSONObject().put("type", "integer"))
                .put("bgColor", JSONObject().put("type", "string"))
                .put("beatMode", JSONObject().put("type", "string"))
                .put("bpm", JSONObject().put("type", "number"))
                .put("segmentMs", JSONObject().put("type", "integer"))
                .put("sensitivity", JSONObject().put("type", "number"))
                .put("maxSegments", JSONObject().put("type", "integer"))
                .put("transitionMs", JSONObject().put("type", "integer"))
                .put("effectIntensity", JSONObject().put("type", "number"))
                .put("musicVolume", JSONObject().put("type", "number").put("description", "0..5, default 1"))
                .put("markBeats", JSONObject().put("type", "boolean"))
                .put("addTitle", JSONObject().put("type", "boolean"))
                .put("save", JSONObject().put("type", "boolean"))
                .put("planOnly", JSONObject().put("type", "boolean")))) { b, a -> autoEdit(b, a).toString() },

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

    private class Plan(
        val styleName: String,
        val bpm: Double,
        val beats: List<Int>,
        val segments: List<Pair<Int, Int>>,
        val durationMs: Int,
        val source: String,
    )

    private fun normalizeStyle(a: JSONObject): String {
        val raw = McpTools.string(a, "style", "amv").lowercase()
        return when {
            raw in styles -> raw
            raw.contains("anime") || raw.contains("edit") -> "amv"
            raw.contains("fast") || raw.contains("hype") -> "hyper"
            raw.contains("glitch") || raw.contains("vhs") -> "glitch"
            raw.contains("movie") || raw.contains("film") -> "cinematic"
            raw.contains("simple") || raw.contains("minimal") -> "clean"
            else -> "amv"
        }
    }

    private suspend fun plan(b: McpBridge, a: JSONObject): JSONObject {
        val styleName = normalizeStyle(a)
        val maxSegments = McpTools.int(a, "maxSegments", 60).coerceIn(1, 400)
        val sensitivity = McpTools.float(a, "sensitivity", 0.5f)
        val gridMode = McpTools.string(a, "beatMode", "beats").lowercase() == "grid"
        val musicUri = McpTools.optString(a, "musicUri")
        var source = "grid"
        var bpm = McpTools.float(a, "bpm", 120f).toDouble()
        var beats: List<Int> = emptyList()
        var durationMs = 0
        val editor = b.host.editor
        if (musicUri != null) {
            val media = audioDeclaration(b.context, Uri.parse(musicUri)) ?: throw ToolStop("musicUri is not readable audio")
            val temp = Scene.create("mcp-beats", 1080, 1920, 30, 0)
            val layer = temp.audioLayer(media, 0) ?: throw ToolStop("could not build an audio layer for beats")
            val analysis = withContext(Dispatchers.IO) { analyzeLayerBeats(b.context, temp.add(layer, listOf(media)), layer) }
            bpm = analysis.bpm.takeIf { it > 0 } ?: bpm
            durationMs = (media.duration / 1000).toInt().takeIf { it > 0 } ?: analysis.durationMs.roundToInt()
            if (!gridMode) {
                val hits = analysis.pick(BeatBand.All, BeatMode.Beats, sensitivity).map { it.atMs.roundToInt() }.filter { it >= 0 }.distinct().sorted()
                if (hits.size >= 2) {
                    beats = hits
                    source = "audio"
                }
            }
        } else if (editor != null && !gridMode) {
            val s = editor.scene
            val layer = s.layers.firstOrNull { it.soundUri != null && it.kind == "audio" } ?: s.layers.firstOrNull { it.soundUri != null }
            if (layer != null) {
                val analysis = withContext(Dispatchers.IO) { analyzeLayerBeats(b.context, s, layer) }
                bpm = analysis.bpm.takeIf { it > 0 } ?: bpm
                val hits = analysis.pick(BeatBand.All, BeatMode.Beats, sensitivity).map { (layer.startTime + it.atMs).roundToInt() }.filter { it >= 0 }.distinct().sorted()
                if (hits.size >= 2) {
                    beats = hits
                    source = "project"
                    durationMs = s.layers.maxOfOrNull { it.endTime } ?: 0
                }
            }
        }
        if (beats.isEmpty()) {
            val perBeat = if (bpm > 0) (60000.0 / bpm).roundToInt().coerceAtLeast(60) else 500
            val segment = McpTools.int(a, "segmentMs", (perBeat / 2).coerceAtLeast(120)).coerceIn(60, 10_000)
            val total = if (durationMs > 0) durationMs else segment * 16
            beats = (0..total step segment).toList()
            source = "grid"
        }
        val trimmed = beats.distinct().sorted().let { if (it.size > maxSegments + 1) it.take(maxSegments + 1) else it }
        val segments = trimmed.zipWithNext { x, y -> x to y }.filter { it.second - it.first >= 40 }
        val p = Plan(styleName, bpm, trimmed, segments, durationMs.takeIf { it > 0 } ?: (trimmed.lastOrNull() ?: 0), source)
        val style = styles.getValue(styleName)
        val out = JSONObject()
        val segs = JSONArray()
        p.segments.forEachIndexed { i, (from, to) -> segs.put(JSONObject().put("index", i).put("fromMs", from).put("toMs", to).put("lengthMs", to - from)) }
        out.put("style", styleName).put("beatSource", p.source).put("bpm", p.bpm).put("durationMs", p.durationMs)
            .put("beats", JSONArray(p.beats)).put("segments", segs).put("segmentCount", p.segments.size)
            .put("transitions", JSONArray(style.transitions))
            .put("inAnimations", JSONArray(style.inAnimations))
            .put("outAnimations", JSONArray(style.outAnimations))
            .put("effects", JSONArray(style.effects.map { it.first }))
            .put("beatEffect", style.beatEffect ?: JSONObject.NULL)
            .put("swarm", swarmTasks(styleName, p.segments.size))
        return out
    }

    private fun swarmTasks(style: String, segments: Int): JSONArray = JSONArray().apply {
        fun task(role: String, goal: String, vararg tools: String) =
            JSONObject().put("role", role).put("goal", goal).put("tools", JSONArray(tools.toList()))
        put(task("scout", "Pick the best clips from the gallery for a $style AMV and pass their uris to the assembler", "device_media_list", "projects_list", "amv_plan"))
        put(task("beat-syncer", "Detect the song's beats and confirm the cut grid (beats_analyze / amv_plan)", "beats_analyze", "amv_plan"))
        put(task("assembler", "Place and cut $segments clips on the beat grid (amv_auto_edit) or manually (media_import, layer_trim, layer_split, layer_update)", "amv_auto_edit", "media_import", "layer_trim", "layer_split", "layer_update"))
        put(task("fx-artist", "Style the cut: transitions, in/out animations, effects and beat-flash accents", "transition_add", "animation_add", "effect_add", "effect_update", "effects_list"))
        put(task("typographer", "Add the title card and any callouts", "text_add", "text_update", "layer_update"))
        put(task("qa", "Check preview frames, fix overlaps, save and export", "frame_preview", "playhead_set", "project_info", "project_save", "project_export"))
    }

    private suspend fun autoEdit(b: McpBridge, a: JSONObject): JSONObject {
        val styleName = normalizeStyle(a)
        val style = styles.getValue(styleName)
        val uris = McpTools.strings(a, "uris")
        McpTools.need(uris.isNotEmpty(), "uris is required")
        val planArgs = JSONObject()
        for (k in listOf("style", "beatMode", "bpm", "segmentMs", "sensitivity", "maxSegments", "musicUri")) a.opt(k)?.let { planArgs.put(k, it) }
        val plan = plan(b, planArgs)
        if (McpTools.bool(a, "planOnly", false)) return plan
        val segments = (plan.optJSONArray("segments")?.let { arr -> List(arr.length()) { i -> arr.getJSONObject(i).let { it.getInt("fromMs") to it.getInt("toMs") } } }) ?: emptyList()
        McpTools.need(segments.isNotEmpty(), "no usable segments: provide a longer song or a smaller segmentMs")
        if (McpTools.bool(a, "newProject", false)) {
            val title = McpTools.string(a, "projectTitle", McpTools.string(a, "title", "AMV Edit")).take(80)
            val w = McpTools.int(a, "width", 1080).coerceIn(16, 8192)
            val h = McpTools.int(a, "height", 1920).coerceIn(16, 8192)
            val fps = McpTools.int(a, "fps", 30).coerceIn(1, 120)
            val bg = parseColor(McpTools.optString(a, "bgColor")) ?: 0xFF000000.toInt()
            val id = withContext(Dispatchers.IO) { b.store.create(Scene.create(title, w, h, fps, bg)) }
            b.host.open(id)
            waitFor(b, id)
        }
        val editor = McpTools.editorOf(b)
        val before = editor.scene.layers.mapTo(HashSet()) { it.id }
        val transitionMs = McpTools.int(a, "transitionMs", 420).coerceIn(100, 2000)
        val intensity = McpTools.float(a, "effectIntensity", 1f).coerceIn(0.1f, 3f)
        val mediaList = uris.map { uri ->
            val parsed = Uri.parse(uri)
            val declared = withContext(Dispatchers.IO) { app.absentmotion.media.videoDeclaration(b.context, parsed) }
                ?: withContext(Dispatchers.IO) { app.absentmotion.media.imageDeclaration(b.context, parsed) }
                ?: throw ToolStop("unsupported clip uri $uri")
            withContext(Dispatchers.IO) { editor.keepCopy(b.context, declared, always = true) }
        }
        val music = McpTools.optString(a, "musicUri")?.let { mu ->
            val decl = audioDeclaration(b.context, Uri.parse(mu)) ?: throw ToolStop("musicUri is not readable audio")
            withContext(Dispatchers.IO) { editor.keepCopy(b.context, decl, always = true) }
        }
        val catalog = editor.engine.effects.value
        val title = McpTools.optString(a, "title")
        val addTitle = McpTools.bool(a, "addTitle", true) && title != null
        val markBeats = McpTools.bool(a, "markBeats", true)
        val useBeats = plan.optString("beatSource") != "grid"
        val beatTimes = (plan.optJSONArray("beats")?.let { arr -> List(arr.length()) { arr.optInt(it) } } ?: emptyList()).filter { it > 0 }
        val firstFrame = editor.scene.frameAt(segments.first().first)
        val alignedStart = editor.scene.frameStart(firstFrame)
        val alignedEnd = editor.scene.frameStart(editor.scene.frameAt(segments.last().second))
        val musicVolume = McpTools.float(a, "musicVolume", 1f).coerceIn(0f, 5f)

        withContext(Dispatchers.Main) {
            editor.edit { s0 ->
                var s = s0
                var audioId = 0L
                if (music != null && s.media(music.uri) == null) {
                    val base = s.audioLayer(music, s.frameAt(alignedStart)) ?: return@edit s
                    var node = base.node
                        .with("startTime", "$alignedStart")
                        .with("endTime", "${maxOf(base.endTime, alignedEnd + 1000)}")
                    if (!useBeats) node = node.with("loop", "true")
                    node = node.withChild("gain", XmlNode("gain", mapOf("value" to formatFloats(floatArrayOf(musicVolume)))))
                    val aLayer = base.copy(node = node)
                    audioId = aLayer.id
                    s = s.add(aLayer, listOf(music))
                }
                val clips = ArrayList<Long>()
                for ((i, seg) in segments.withIndex()) {
                    val media = mediaList[i % mediaList.size]
                    val rawFrom = seg.first + alignedStart
                    val rawTo = seg.second + alignedStart
                    val from = s.frameStart(s.frameAt(rawFrom)).coerceAtLeast(alignedStart)
                    val to = s.frameStart(s.frameAt(rawTo)).coerceAtLeast(from + 1)
                    val length = to - from
                    val isVideo = media.type.startsWith("video/") && media.duration > 0
                    val base = if (isVideo) s.videoLayer(media, s.frameAt(from)) else s.imageLayer(media, s.frameAt(from), 1)
                    if (base == null) continue
                    var layer = base.withLabel("Clip ${i + 1}")
                    if (isVideo) {
                        val mediaMs = (media.duration / 1000).toInt().coerceAtLeast(1)
                        val cycle = i / mediaList.size
                        val srcFrom = ((cycle * length) % mediaMs).coerceIn(0, (mediaMs - 1).coerceAtLeast(0))
                        layer = layer.copy(node = layer.node
                            .with("startTime", "$from").with("endTime", "${to - 1}")
                            .with("inTime", "$srcFrom").with("outTime", "$mediaMs")
                            .with("loop", "true").with("speed", null))
                    } else {
                        layer = layer.copy(node = layer.node.with("startTime", "$from").with("endTime", "${to - 1}"))
                    }
                    val id = layer.id
                    clips += id
                    s = s.add(layer, listOf(media))
                }
                for (id in clips) {
                    s = s.update(id) { l0 ->
                        var l = l0
                        for ((fxId, fxParams) in style.effects) {
                            val def = catalog.definitions.firstOrNull { it.id == fxId } ?: continue
                            val params = scaledParams(fxParams, intensity)
                            l = l.addEffect(EditTools.applyParams(def, def.instance(), params))
                        }
                        if (style.beatEffect != null && useBeats) {
                            catalog.definitions.firstOrNull { it.id == style.beatEffect }?.let { def ->
                                val params = scaledParams(style.beatParams, intensity)
                                l = l.addEffect(EditTools.applyParams(def, def.instance(), params))
                            }
                        }
                        l
                    }
                }
                for ((idx, id) in clips.withIndex()) {
                    val inAnim = style.inAnimations[idx % style.inAnimations.size]
                    val outAnim = style.outAnimations[idx % style.outAnimations.size]
                    if (Animations.find(inAnim) != null) s = s.withAnimation(id, MotionSlot.In, inAnim, minOf(transitionMs, 800))
                    if (Animations.find(outAnim) != null) s = s.withAnimation(id, MotionSlot.Out, outAnim, minOf(transitionMs, 800))
                }
                for (idx in 1 until clips.size) {
                    val kindName = style.transitions[(idx - 1) % style.transitions.size]
                    val kind = TransitionKind.of(kindName) ?: TransitionKind.CrossDissolve
                    s = s.withTransition(clips[idx - 1], clips[idx], kind, transitionMs).scene
                }
                if (addTitle && clips.isNotEmpty()) {
                    val endTitle = minOf(alignedEnd, alignedStart + (segments.firstOrNull()?.let { it.second - it.first } ?: 2000) * 2).coerceAtLeast(alignedStart + 300)
                    val heading = title
                    var tl = Layer(XmlNode("text", linkedMapOf(
                        "id" to "${Layer.newId()}", "label" to heading.take(40),
                        "startTime" to "$alignedStart", "endTime" to "$endTitle",
                        "fillType" to "color", "mediaFillMode" to "fill",
                        "size" to formatFloats(floatArrayOf(style.titleSize)),
                        "font" to style.titleFont,
                        "wrapWidth" to "${s.width - 80}", "align" to "center", "textMetrics" to "pixel",
                    )))
                        .withTransform("location", s.width / 2f, s.height * 0.14f, 0f)
                        .withFill("color", parseColor(style.titleColor) ?: 0xFFFFFFFF.toInt())
                        .withContent(heading)
                    style.titleStroke?.let { sc ->
                        parseColor(sc)?.let { c ->
                            tl = tl.copy(node = tl.node.copy(children = tl.node.children + XmlNode("border", mapOf("direction" to "outside", "id" to "1"),
                                listOf(XmlNode("color", mapOf("value" to formatColor(c))), XmlNode("size", mapOf("value" to "7.0"))))))
                        }
                    }
                    s = s.add(tl).withAnimation(tl.id, MotionSlot.In, "pop", 500).withAnimation(tl.id, MotionSlot.Out, "fade", 400)
                }
                if (markBeats && beatTimes.isNotEmpty()) {
                    val end = maxOf(alignedEnd, s.layers.maxOfOrNull { it.endTime } ?: 0)
                    val times = beatTimes.filter { it in 0..end }.distinct().sorted()
                    s = s.withoutBookmarks().withBookmarks(times, beat = true)
                }
                s
            }
        }
        if (McpTools.bool(a, "save", true)) {
            withContext(Dispatchers.IO) { editor.saver.flush().get() }
        }
        val sceneNow = editor.scene
        val added = sceneNow.layers.filter { it.id !in before }
        val clipIds = added.filter { it.kind == "shape" }.map { it.id.toString() }
        val audioId = added.firstOrNull { it.kind == "audio" }?.id?.toString()
        val textIds = added.filter { it.kind == "text" }.map { it.id.toString() }
        return JSONObject()
            .put("projectId", editor.projectId)
            .put("style", styleName)
            .put("bpm", plan.optDouble("bpm", 0.0))
            .put("beatSource", plan.optString("beatSource"))
            .put("segmentCount", segments.size)
            .put("clipLayerIds", JSONArray(clipIds))
            .put("audioLayerId", audioId ?: JSONObject.NULL)
            .put("textLayerIds", JSONArray(textIds))
            .put("durationMs", sceneNow.totalTime)
            .put("title", title ?: JSONObject.NULL)
            .put("clips", mediaList.size)
    }

    private fun scaledParams(params: JSONObject, intensity: Float): JSONObject {
        val out = JSONObject()
        val keys = params.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val raw = params.opt(k)
            val v = raw as? Number
            if (v != null && intensity != 1f) {
                val f = v.toFloat()
                val scaled = when (k) {
                    "stops", "strength", "magnitude", "intensity", "zoom", "amount" -> f * intensity
                    else -> f
                }
                out.put(k, if (f % 1f == 0f && scaled % 1f == 0f) scaled.roundToInt() else scaled)
            } else out.put(k, raw)
        }
        return out
    }

    private suspend fun waitFor(b: McpBridge, id: String) {
        var tries = 0
        while (b.host.editor?.projectId != id && tries++ < 100) delay(100)
        McpTools.need(b.host.editor?.projectId == id, "project $id did not open")
    }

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
