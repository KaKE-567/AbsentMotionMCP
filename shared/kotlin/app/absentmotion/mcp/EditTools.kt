package app.absentmotion.mcp

import app.absentmotion.audio.BeatBand
import app.absentmotion.audio.soundUri
import app.absentmotion.audio.BeatMode
import app.absentmotion.editor.analyzeLayerBeats
import app.absentmotion.editor.applyBeatMarkers
import app.absentmotion.effects.EffectDefinition
import app.absentmotion.effects.EffectParam
import app.absentmotion.model.Animations
import app.absentmotion.model.Layer
import app.absentmotion.model.MotionSlot
import app.absentmotion.model.TransitionKind
import app.absentmotion.model.XmlNode
import app.absentmotion.model.addEffect
import app.absentmotion.model.cutBetween
import app.absentmotion.model.effectProperty
import app.absentmotion.model.effects
import app.absentmotion.model.mediaLengthMs
import app.absentmotion.model.mediaTimed
import app.absentmotion.model.trimmedTo
import app.absentmotion.model.withAnimation
import app.absentmotion.model.withEffect
import app.absentmotion.model.withEffectProperty
import app.absentmotion.model.takesEffects
import app.absentmotion.model.withLayerSpeed
import app.absentmotion.model.withNormalSpeed
import app.absentmotion.model.withSplit
import app.absentmotion.model.withTransition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

internal object EditTools {

    val all: List<Tool> = listOf(
        tool("effects_list", "Search effects by name, id or category. Returns supported params, ranges and presets. Use a specific query and small limit.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("query", JSONObject().put("type", "string"))
                .put("category", JSONObject().put("type", "string"))
                .put("limit", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            val catalog = e.engine.effects.value
            val query = McpTools.optString(a, "query")?.lowercase()
            val category = McpTools.optString(a, "category")?.lowercase()
            val list = catalog.definitions.filter { d ->
                (category == null || d.category == category) &&
                    (query == null || d.name.lowercase().contains(query) || d.id.lowercase().contains(query) || d.aliases.any { it.lowercase().contains(query) })
            }.take(McpTools.int(a, "limit", 40).coerceIn(1, 200))
            JSONObject()
                .put("categories", JSONArray(catalog.definitions.mapNotNull { it.category }.distinct()))
                .put("effects", JSONArray().apply {
                    list.forEach { d ->
                        put(JSONObject().put("id", d.id).put("name", d.name).put("category", d.category ?: "").put("description", d.description)
                            .put("available", d.available).put("presets", JSONArray(d.presets.map { it.slug }))
                            .put("params", JSONArray().apply {
                                d.params.forEach { p ->
                                    val param = JSONObject().put("id", p.id).put("label", p.label).put("type", p.kind)
                                        .put("default", p.default).put("options", JSONArray(p.options))
                                    if (p.min > -Float.MAX_VALUE) param.put("min", p.min)
                                    if (p.max < Float.MAX_VALUE) param.put("max", p.max)
                                    if (p.unit.isNotEmpty()) param.put("unit", p.unit)
                                    put(param)
                                }
                            }))
                    }
                }).toString()
        },

        tool("effect_add", "Add an effect to a layer by effect id (from effects_list). Optionally set parameters and a preset.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("layerId").put("effectId")).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("effectId", JSONObject().put("type", "string"))
                .put("params", JSONObject().put("type", "object").put("description", "param id -> value"))
                .put("preset", JSONObject().put("type", "string")))) { b, a ->
            val e = McpTools.editorOf(b)
            val layerId = McpTools.layerIds(a, "layerId")?.firstOrNull() ?: throw ToolStop("layerId is required")
            val catalog = e.engine.effects.value
            val rawId = McpTools.string(a, "effectId")
            val def = catalog.find(rawId) ?: catalog.find("absent.$rawId")
                ?: catalog.definitions.firstOrNull { it.name.equals(rawId, ignoreCase = true) }
                ?: throw ToolStop("unknown effect $rawId; call effects_list")
            val layer = e.scene.layer(layerId) ?: throw ToolStop("no layer $layerId")
            McpTools.need(def.available, "effect ${def.id} unavailable")
            McpTools.need(!layer.locked && layer.takesEffects, "layer $layerId cannot take effects or is locked")
            val preset = McpTools.optString(a, "preset")?.let { name ->
                def.presets.firstOrNull { it.name.equals(name, ignoreCase = true) || it.slug == name }
                    ?: throw ToolStop("unknown preset $name for ${def.id}, check effects_list")
            }
            val lengthMs = (layer.endTime - layer.startTime).coerceAtLeast(1)
            var instance = if (preset != null) def.instance(preset, lengthMs) else def.instance()
            if (a.has("params")) {
                val params = a.optJSONObject("params") ?: throw ToolStop("params must be an object")
                if (params.length() > 0) instance = applyParams(def, instance, params, layer)
            }
            var index = -1
            e.edit { s -> s.update(layerId) { l -> index = l.effects.size; l.addEffect(instance) } }
            JSONObject().put("layerId", layerId.toString()).put("effectId", def.id).put("index", index).toString()
        },

        tool("effect_update", "Change effect parameters by index or effect id. Animated parameters update at the playhead.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("layerId").put("params")).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("index", JSONObject().put("type", "integer"))
                .put("effectId", JSONObject().put("type", "string"))
                .put("params", JSONObject().put("type", "object")))) { b, a ->
            val e = McpTools.editorOf(b)
            val layerId = McpTools.layerIds(a, "layerId")?.firstOrNull() ?: throw ToolStop("layerId is required")
            val layer = e.scene.layer(layerId) ?: throw ToolStop("no layer $layerId")
            val index = McpTools.optInt(a, "index") ?: McpTools.optString(a, "effectId")?.let { id ->
                layer.effects.indexOfFirst { it["id"] == id || it["id"] == "absent.$id" }.takeIf { it >= 0 }
            } ?: throw ToolStop("index or effectId is required")
            McpTools.need(index in layer.effects.indices, "no effect at index $index")
            val def = e.engine.effects.value.find(layer.effects[index]["id"] ?: "")
            McpTools.need(!layer.locked, "layer $layerId is locked")
            val params = a.optJSONObject("params") ?: throw ToolStop("params must be an object")
            val at = layer.at(e.sampleMs.coerceIn(layer.startTime, layer.endTime), e.scene.fps)
            val updated = applyParams(def, layer.effects[index], params, at)
            e.edit { s -> s.update(layerId) { l -> l.withEffect(index) { updated } } }
            JSONObject().put("layerId", layerId.toString()).put("index", index).toString()
        },

        tool("effect_remove", "Remove an effect from a layer by index.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("layerId").put("index")).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("index", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            val layerId = McpTools.layerIds(a, "layerId")?.firstOrNull() ?: throw ToolStop("layerId is required")
            val index = McpTools.int(a, "index", -1)
            val layer = e.scene.layer(layerId) ?: throw ToolStop("no layer $layerId")
            McpTools.need(index in layer.effects.indices, "no effect at index $index")
            e.edit { s ->
                s.update(layerId) { l ->
                    var seen = -1
                    l.copy(node = l.node.copy(children = l.node.children.filterNot { child ->
                        if (child.name == "effect") { seen++; seen == index } else false
                    }))
                }
            }
            JSONObject().put("removed", index).toString()
        },

        tool("animation_add", "Add a built-in entrance/out/loop animation to a layer. slot: in, out or loop. durationMs 100..2000 (loops 200..4000).", JSONObject()
            .put("type", "object").put("required", JSONArray().put("animation")).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("ids", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
                .put("slot", JSONObject().put("type", "string"))
                .put("animation", JSONObject().put("type", "string"))
                .put("durationMs", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            val ids = McpTools.layerIds(a) ?: McpTools.layerIds(a, "layerId") ?: throw ToolStop("layerId is required")
            val slot = when (McpTools.string(a, "slot", "in").lowercase()) {
                "out", "outro", "exit" -> MotionSlot.Out
                "loop", "looping" -> MotionSlot.Loop
                else -> MotionSlot.In
            }
            val name = McpTools.string(a, "animation")
            val id = if (slot == MotionSlot.Loop) {
                Animations.Loops.firstOrNull { it.first.equals(name, ignoreCase = true) }?.first
            } else {
                Animations.InOut.firstOrNull { it.id.equals(name, ignoreCase = true) }?.id
            } ?: throw ToolStop("unknown animation $name; use animations_list")
            val duration = McpTools.int(a, "durationMs", 600)
            e.edit { s -> ids.fold(s) { acc, layerId -> acc.withAnimation(layerId, slot, id, duration) } }
            JSONObject().put("layers", JSONArray(ids.map { it.toString() })).put("slot", slot.xml).put("animation", id).put("durationMs", duration).toString()
        },

        tool("animations_list", "List available in/out animations and loop animations.", schema()) { _, _ ->
            JSONObject()
                .put("animations", JSONArray().apply { Animations.InOut.forEach { put(JSONObject().put("id", it.id).put("category", it.category.name)) } })
                .put("loops", JSONArray().apply { Animations.Loops.forEach { put(it.first) } }).toString()
        },

        tool("transition_add", "Add a transition between two clip layers that share a cut. kind examples: cross-dissolve, slide-left, push-up, zoom-in, blur, glitch, flash, whip-pan, shake, pixelate. durationMs 100..2000.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("firstId").put("secondId")).put("properties", JSONObject()
                .put("firstId", JSONObject().put("type", "string"))
                .put("secondId", JSONObject().put("type", "string"))
                .put("kind", JSONObject().put("type", "string"))
                .put("durationMs", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            val from = McpTools.layerIds(a, "firstId")?.firstOrNull() ?: throw ToolStop("firstId is required")
            val to = McpTools.layerIds(a, "secondId")?.firstOrNull() ?: throw ToolStop("secondId is required")
            val kindName = McpTools.string(a, "kind", "cross-dissolve")
            val kind = TransitionKind.of(kindName)
                ?: TransitionKind.entries.firstOrNull { it.id.replace("-", "").equals(kindName.replace("-", ""), ignoreCase = true) }
                ?: throw ToolStop("unknown transition $kindName; call transitions_list")
            val ms = McpTools.int(a, "durationMs", 500)
            val cut = e.scene.cutBetween(from, to) ?: throw ToolStop("need distinct, consecutive visual layers")
            McpTools.need(!cut.first.locked && !cut.second.locked, "transition layer locked")
            var note: String? = null
            e.edit { s -> val r = s.withTransition(from, to, kind, ms); note = r.note?.toString(); r.scene }
            JSONObject().put("kind", kind.id).put("durationMs", ms).put("note", note ?: JSONObject.NULL).toString()
        },

        tool("transitions_list", "List available transition kinds.", schema()) { _, _ ->
            JSONObject().put("transitions", JSONArray().apply { TransitionKind.entries.forEach { put(JSONObject().put("id", it.id).put("category", it.category.name)) } }).toString()
        },

        tool("layer_split", "Split a layer at a time in ms into two layers on the same track.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("layerId").put("atMs")).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("atMs", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            val layerId = McpTools.layerIds(a, "layerId")?.firstOrNull() ?: throw ToolStop("layerId is required")
            val atMs = McpTools.int(a, "atMs", e.timeMs)
            val frame = e.scene.frameAt(atMs.coerceAtLeast(0))
            val before = e.scene.layers.mapTo(HashSet()) { it.id }
            var changed = false
            e.edit { s ->
                val layer = s.layer(layerId) ?: return@edit s
                s.withSplit(layer, frame, Layer.newId())?.also { changed = true } ?: s
            }
            val added = e.scene.layers.filter { it.id !in before }.map { it.id.toString() }
            McpTools.need(changed && added.isNotEmpty(), "cannot split layer $layerId at $atMs ms")
            JSONObject().put("layerId", layerId.toString()).put("newIds", JSONArray(added)).toString()
        },

        tool("layer_trim", "Trim a layer: keep only the part between startMs and endMs (adjusts media in/out points).", JSONObject()
            .put("type", "object").put("required", JSONArray().put("layerId")).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("startMs", JSONObject().put("type", "integer"))
                .put("endMs", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            val layerId = McpTools.layerIds(a, "layerId")?.firstOrNull() ?: throw ToolStop("layerId is required")
            McpTools.need(e.scene.layer(layerId) != null, "no layer $layerId")
            e.edit { s ->
                val l = s.layer(layerId) ?: return@edit s
                val st = (McpTools.optInt(a, "startMs") ?: l.startTime).coerceIn(l.startTime, (l.endTime - 1).coerceAtLeast(l.startTime))
                val en = (McpTools.optInt(a, "endMs") ?: l.endTime).coerceIn(st + 1, l.endTime)
                s.update(layerId) { it.trimmedTo(st, en, s.mediaLengthMs(it)) }
            }
            JSONObject().put("trimmed", layerId.toString()).toString()
        },

        tool("layer_speed", "Set a layer's playback speed (video/audio/layer). 1.0 normal, 0.5 half, 2.0 double.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("layerId").put("speed")).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("speed", JSONObject().put("type", "number")))) { b, a ->
            val e = McpTools.editorOf(b)
            val layerId = McpTools.layerIds(a, "layerId")?.firstOrNull() ?: throw ToolStop("layerId is required")
            val speed = McpTools.float(a, "speed", 1f).coerceIn(0.05f, 100f)
            McpTools.need(e.scene.layer(layerId) != null, "no layer $layerId")
            e.edit { s ->
                s.update(layerId) { l -> if (l.mediaTimed) l.withNormalSpeed(speed) else l.withLayerSpeed(speed) }
            }
            JSONObject().put("layerId", layerId.toString()).put("speed", speed).toString()
        },

        tool("layer_color", "Set a layer's solid fill colour (shapes, text and filled layers).", JSONObject()
            .put("type", "object").put("required", JSONArray().put("layerId").put("color")).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("color", JSONObject().put("type", "string")))) { b, a ->
            val e = McpTools.editorOf(b)
            val layerId = McpTools.layerIds(a, "layerId")?.firstOrNull() ?: throw ToolStop("layerId is required")
            val c = McpTools.string(a, "color")
            val argb = color(c)
            McpTools.need(e.scene.layer(layerId) != null, "no layer $layerId")
            e.edit { s -> s.update(layerId) { it.withFill("color", argb) } }
            JSONObject().put("layerId", layerId.toString()).put("color", app.absentmotion.model.formatColor(argb)).toString()
        },

        tool("beats_analyze", "Analyse a layer's sound (or the project's main audio) and return beatMs, beatFrames, snappedMs, strength and bpm. Select accents for layer_split_many.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("sensitivity", JSONObject().put("type", "number"))
                .put("band", JSONObject().put("type", "string"))
                .put("mode", JSONObject().put("type", "string")))) { b, a ->
            val e = McpTools.editorOf(b)
            val s = e.scene
            val layer = audioLayerOf(s, a)
            val analysis = withContext(Dispatchers.IO) { analyzeLayerBeats(b.context, s, layer) }
            val hits = analysis.pick(bandOf(a), modeOf(a), McpTools.float(a, "sensitivity", 0.5f))
            val frames = hits.map { ((layer.startTime + it.atMs) * s.fps / 1000.0).roundToInt() }
            JSONObject().put("layerId", layer.id.toString()).put("bpm", analysis.bpm).put("durationMs", analysis.durationMs)
                .put("beatMs", JSONArray(hits.map { (layer.startTime + it.atMs).roundToInt() }))
                .put("beatFrames", JSONArray(frames)).put("snappedMs", JSONArray(frames.map(s::frameStart)))
                .put("strength", JSONArray(hits.map { it.strength })).toString()
        },

        tool("beats_mark", "Detect beats of a layer's sound and add beat bookmarks to the project (they drive the Beat effects).", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("sensitivity", JSONObject().put("type", "number"))
                .put("band", JSONObject().put("type", "string"))
                .put("mode", JSONObject().put("type", "string"))
                .put("replace", JSONObject().put("type", "boolean")))) { b, a ->
            val e = McpTools.editorOf(b)
            val s = e.scene
            val layer = audioLayerOf(s, a)
            val analysis = withContext(Dispatchers.IO) { analyzeLayerBeats(b.context, s, layer) }
            val hits = analysis.pick(bandOf(a), modeOf(a), McpTools.float(a, "sensitivity", 0.5f))
            McpTools.need(b.host.editor === e && e.scene.node === s.node, "scene changed during analysis, retry")
            val added = e.applyBeatMarkers(layer, hits, replaceInClip = McpTools.bool(a, "replace", true))
            JSONObject().put("added", added).put("bpm", analysis.bpm).put("bookmarks", JSONArray(e.scene.bookmarks)).toString()
        },

        tool("layer_blend", "Set a layer's blending mode. modes: normal, multiply, darken, darker-color, color-burn, linear-burn, screen, lighten, lighter-color, color-dodge, linear-dodge, overlay, soft-light, hard-light, soft-overlay, vivid-light, linear-light, pin-light, diff, exclusion, subtract, divide, hue, saturation, color, luminance, mask, exclude.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("ids").put("mode")).put("properties", JSONObject()
                .put("ids", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
                .put("mode", JSONObject().put("type", "string")))) { b, a ->
            val e = McpTools.editorOf(b)
            val ids = McpTools.layerIds(a)?.takeIf { it.isNotEmpty() } ?: throw ToolStop("ids are required")
            val mode = McpTools.string(a, "mode", "normal").lowercase()
            val known = setOf("normal","multiply","darken","darker-color","color-burn","linear-burn","screen","lighten","lighter-color","color-dodge","linear-dodge","overlay","soft-light","hard-light","soft-overlay","vivid-light","linear-light","pin-light","diff","exclusion","subtract","divide","hue","saturation","color","luminance","mask","exclude")
            McpTools.need(mode in known, "unknown blend mode $mode")
            e.edit { s -> ids.fold(s) { acc, id -> acc.update(id) { l -> l.copy(node = l.node.with("blending", mode.takeUnless { it == "normal" })) } } }
            JSONObject().put("blended", JSONArray(ids.map { it.toString() })).put("mode", mode).toString()
        },

        tool("layer_mask", "Make a layer a clipping mask (it clips to the layer directly below) or clear it.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("id")).put("properties", JSONObject()
                .put("id", JSONObject().put("type", "string"))
                .put("on", JSONObject().put("type", "boolean")))) { b, a ->
            val e = McpTools.editorOf(b)
            val id = McpTools.layerIds(a, "id")?.firstOrNull() ?: throw ToolStop("id is required")
            val on = McpTools.bool(a, "on", true)
            e.edit { s -> s.update(id) { l -> l.copy(node = l.node.with("clippingMask", if (on) "true" else null)) } }
            JSONObject().put("id", id.toString()).put("clippingMask", on).toString()
        },

        tool("playhead_set", "Move the editor playhead to a time in ms.", schema("atMs", type = "integer", required = listOf("atMs"))) { b, a ->
            val e = McpTools.editorOf(b)
            val at = McpTools.int(a, "atMs", 0).coerceAtLeast(0)
            e.frame = e.scene.frameAt(at).coerceIn(0, maxOf(e.scene.lastFrame, 0))
            JSONObject().put("timeMs", e.timeMs).toString()
        },
    )

    private fun bandOf(a: JSONObject): BeatBand = when (McpTools.string(a, "band", "all").lowercase()) {
        "bass" -> BeatBand.Bass
        "mid" -> BeatBand.Mid
        "high" -> BeatBand.High
        else -> BeatBand.All
    }

    private fun modeOf(a: JSONObject): BeatMode = if (McpTools.string(a, "mode", "beats").lowercase() == "hits") BeatMode.Hits else BeatMode.Beats

    private fun audioLayerOf(s: app.absentmotion.model.Scene, a: JSONObject): Layer {
        val layerId = McpTools.layerIds(a, "layerId")?.firstOrNull()
        val layer = if (a.has("layerId")) {
            layerId?.let { s.layer(it) } ?: throw ToolStop("no audio source with the given layerId")
        } else s.layers.firstOrNull { it.soundUri != null && it.kind == "audio" }
            ?: s.layers.firstOrNull { it.soundUri != null }
            ?: throw ToolStop("no audio layer in the project")
        McpTools.need(layer.soundUri != null, "layer ${layer.id} has no sound")
        return layer
    }

    private fun applyParams(def: EffectDefinition?, instance: XmlNode, params: JSONObject, at: Layer): XmlNode {
        McpTools.need(params.length() > 0, "provide at least one parameter")
        var next = instance
        for (name in params.keys()) {
            val p = def?.params?.firstOrNull { it.id == name }
            val old = next.effectProperty(name)
            McpTools.need(p != null || (def == null && old != null), "unknown parameter $name, check effects_list")
            McpTools.need(!params.isNull(name), "missing value for $name")
            val raw = params.get(name)
            val value = if (p != null) effectValue(p, raw) else raw.toString()
            next = next.withEffectProperty(name, p?.type ?: old?.get("type") ?: "float", value, at.t, at.snap)
        }
        return next
    }
}

internal fun effectValue(p: EffectParam, raw: Any): String {
    fun fail(): Nothing = throw ToolStop("invalid ${p.kind} value for ${p.id}")
    return when (p.kind) {
        "color" -> app.absentmotion.model.formatColor(color(raw.toString()))
        "switch" -> when (raw.toString()) {
            "true", "1" -> "true"
            "false", "0" -> "false"
            else -> fail()
        }
        "text" -> raw as? String ?: fail()
        "choice" -> {
            val index = raw.toString().toIntOrNull() ?: p.options.indexOfFirst { it.equals(raw.toString(), ignoreCase = true) }
            if (index !in p.options.indices) fail()
            index.toString()
        }
        "point", "wheel" -> {
            val array = raw as? JSONArray ?: fail()
            if (array.length() != (if (p.kind == "point") 2 else 3)) fail()
            for (i in 0 until array.length()) number(array.opt(i), p.id)
            p.format(array)
        }
        else -> {
            val n = number(raw, p.id)
            McpTools.need(n in p.min..p.max, "${p.id} must be in ${p.min}..${p.max}")
            p.format(n)
        }
    }
}
