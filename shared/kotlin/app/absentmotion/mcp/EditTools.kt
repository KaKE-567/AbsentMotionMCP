package app.absentmotion.mcp

import app.absentmotion.audio.BeatBand
import app.absentmotion.audio.soundUri
import app.absentmotion.audio.BeatMode
import app.absentmotion.editor.analyzeLayerBeats
import app.absentmotion.editor.applyBeatMarkers
import app.absentmotion.effects.EffectDefinition
import app.absentmotion.effects.EffectParam
import app.absentmotion.model.Animations
import app.absentmotion.model.Keyframe
import app.absentmotion.model.Layer
import app.absentmotion.model.MotionSlot
import app.absentmotion.model.PropRef
import app.absentmotion.model.TransitionKind
import app.absentmotion.model.XmlNode
import app.absentmotion.model.addEffect
import app.absentmotion.model.effectProperty
import app.absentmotion.model.effects
import app.absentmotion.model.formatFloats
import app.absentmotion.model.mediaLengthMs
import app.absentmotion.model.mediaTimed
import app.absentmotion.model.trimmedTo
import app.absentmotion.model.withAnimation
import app.absentmotion.model.withEffect
import app.absentmotion.model.withKeyframes
import app.absentmotion.model.withLayerSpeed
import app.absentmotion.model.withNormalSpeed
import app.absentmotion.model.withSplit
import app.absentmotion.model.withSpeedCurve
import app.absentmotion.model.withTransition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

internal object EditTools {

    val all: List<Tool> = listOf(
        tool("effects_list", "Search built-in and installed effects by name, id or category. Returns id, name, category and parameters.", JSONObject()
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
                            .put("params", JSONArray().apply {
                                d.params.forEach { p ->
                                    put(JSONObject().put("id", p.id).put("label", p.label).put("type", p.kind).put("default", p.missingDefault).put("options", JSONArray(p.options)))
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
                ?: catalog.definitions.firstOrNull { it.name.lowercase().contains(rawId.lowercase()) }
                ?: throw ToolStop("unknown effect $rawId; call effects_list")
            val layer = e.scene.layer(layerId) ?: throw ToolStop("no layer $layerId")
            val preset = McpTools.optString(a, "preset")?.let { name ->
                def.presets.firstOrNull { it.name.equals(name, ignoreCase = true) || it.slug == name }
            }
            val lengthMs = (layer.endTime - layer.startTime).coerceAtLeast(1)
            var instance = if (preset != null) def.instance(preset, lengthMs) else def.instance()
            McpTools.objects(a, "params").firstOrNull()?.let { params ->
                instance = applyParams(def, instance, params)
            }
            var index = -1
            e.edit { s -> s.update(layerId) { l -> index = l.effects.size; l.addEffect(instance) } }
            JSONObject().put("layerId", layerId.toString()).put("effectId", def.id).put("index", index).toString()
        },

        tool("effect_update", "Change parameters of an effect on a layer (by index or effect id).", JSONObject()
            .put("type", "object").put("required", JSONArray().put("layerId")).put("properties", JSONObject()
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
            val params = a.optJSONObject("params") ?: McpTools.objects(a, "params").firstOrNull() ?: throw ToolStop("params are required")
            e.edit { s ->
                s.update(layerId) { l ->
                    l.withEffect(index) { child -> if (def != null) applyParams(def, child, params) else patchRaw(child, params) }
                }
            }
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

        tool("keyframes_set", "Set keyframes on a layer property: location ([x,y]), scale ([x,y]), rotation (degrees), opacity (0..1), or an effect parameter with effectIndex. Each key: {ms, value, easing?}. Easing examples: 'cubicBezier 0.42 0 0.58 1', 'bounce 0.3 0.8', 'elastic 0.25 1 0.5 1', 'linear'. Pass an empty keys array to clear keyframes.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("layerId").put("property").put("keys")).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("property", JSONObject().put("type", "string"))
                .put("effectIndex", JSONObject().put("type", "integer").put("description", "set an effect parameter by index"))
                .put("keys", JSONObject().put("type", "array").put("items", JSONObject().put("type", "object"))))) { b, a ->
            val e = McpTools.editorOf(b)
            val layerId = McpTools.layerIds(a, "layerId")?.firstOrNull() ?: throw ToolStop("layerId is required")
            val property = McpTools.string(a, "property")
            val layer = e.scene.layer(layerId) ?: throw ToolStop("no layer $layerId")
            val length = (layer.endTime - layer.startTime).coerceAtLeast(1).toFloat()
            val rawKeys = McpTools.objects(a, "keys")
            val effectIndex = McpTools.optInt(a, "effectIndex")
            val keys = rawKeys.map { k ->
                val ms = McpTools.int(k, "ms", layer.startTime).coerceIn(layer.startTime, layer.endTime)
                val v = k.opt("value") ?: throw ToolStop("each key needs a value")
                val value = when {
                    effectIndex != null -> if (v is JSONArray) formatFloats(FloatArray(v.length()) { v.optDouble(it).toFloat() }) else if (v is Number) formatFloats(floatArrayOf(v.toFloat())) else v.toString()
                    property == "location" -> formatFloats(vec3(v, layer.location))
                    property == "scale" -> formatFloats(vec2(v, layer.scale))
                    property == "rotation" -> formatFloats(floatArrayOf(-numberOf(v)))
                    property == "opacity" -> formatFloats(floatArrayOf(numberOf(v).coerceIn(0f, 1f)))
                    else -> if (v is JSONArray) formatFloats(FloatArray(v.length()) { v.optDouble(it).toFloat() }) else v.toString()
                }
                Keyframe((ms - layer.startTime) / length, value, McpTools.optString(k, "easing"))
            }.sortedBy { it.t }
            e.edit { s ->
                s.update(layerId) { l ->
                    if (effectIndex != null) l.withEffectKeys(effectIndex, property, keys)
                    else {
                        val ref = PropRef(PropRef.Kind.Transform, property)
                        l.withElement(ref, (l.element(ref) ?: XmlNode(property)).withKeyframes(keys))
                    }
                }
            }
            JSONObject().put("layerId", layerId.toString()).put("property", property).put("count", keys.size).toString()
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
            McpTools.need(changed, "cannot split layer $layerId at $atMs ms")
            val added = e.scene.layers.filter { it.id !in before }.map { it.id.toString() }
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
            val argb = app.absentmotion.model.parseColor(if (c.startsWith("#")) c else "#$c") ?: throw ToolStop("bad colour $c")
            McpTools.need(e.scene.layer(layerId) != null, "no layer $layerId")
            e.edit { s -> s.update(layerId) { it.withFill("color", argb) } }
            JSONObject().put("layerId", layerId.toString()).put("color", app.absentmotion.model.formatColor(argb)).toString()
        },

        tool("beats_analyze", "Analyse a layer's sound (or the project's main audio) and return beat times in ms plus bpm.", JSONObject()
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
            JSONObject().put("layerId", layer.id.toString()).put("bpm", analysis.bpm).put("durationMs", analysis.durationMs)
                .put("beatMs", JSONArray(hits.map { (layer.startTime + it.atMs).roundToInt() }))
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
            val added = e.applyBeatMarkers(layer, hits, replaceInClip = McpTools.bool(a, "replace", true))
            JSONObject().put("added", added).put("bpm", analysis.bpm).put("bookmarks", JSONArray(e.scene.bookmarks)).toString()
        },

        tool("frame_preview", "Render the open project at a time (ms). Returns the PNG as an image you can look at, plus a summary text.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("atMs", JSONObject().put("type", "integer"))
                .put("width", JSONObject().put("type", "integer"))
                .put("height", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            val s = e.scene
            val at = McpTools.int(a, "atMs", e.timeMs).coerceIn(0, maxOf(s.totalTime - 1, 0))
            val longSide = maxOf(s.width, s.height, 1)
            val fit = minOf(1f, 720f / longSide)
            val w = McpTools.optInt(a, "width") ?: maxOf(1, (s.width * fit).toInt())
            val h = McpTools.optInt(a, "height") ?: maxOf(1, (s.height * fit).toInt())
            val dir = File(b.context.cacheDir, "mcp-previews").apply { mkdirs() }
            val file = File(dir, "preview-${e.projectId}-$at.png")
            val ok = e.engine.stillPng(s, at, w, h, file)
            McpTools.need(ok && file.isFile, "could not render the preview frame")
            JSONObject().put("image", file.absolutePath).put("mime", "image/png")
                .put("atMs", at).put("width", w).put("height", h).toString()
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

        tool("layer_parent", "Parent layers to a target layer (children follow its transforms).", JSONObject()
            .put("type", "object").put("required", JSONArray().put("ids").put("parent")).put("properties", JSONObject()
                .put("ids", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
                .put("parent", JSONObject().put("type", "string")))) { b, a ->
            val e = McpTools.editorOf(b)
            val ids = McpTools.layerIds(a)?.takeIf { it.isNotEmpty() } ?: throw ToolStop("ids are required")
            val parent = McpTools.layerIds(a, "parent")?.firstOrNull() ?: throw ToolStop("parent is required")
            McpTools.need(e.scene.layer(parent) != null, "no parent layer $parent")
            e.edit { s -> ids.fold(s) { acc, id -> if (id == parent) acc else acc.update(id) { l -> l.copy(node = l.node.with("parent", "$parent")) } } }
            JSONObject().put("parented", JSONArray(ids.map { it.toString() })).put("parent", parent.toString()).toString()
        },

        tool("speed_curve", "Set a speed ramp on a video/audio layer: points like {u:0..1, speed} (1 = normal). Great for slow-mo into a cut: [{\"u\":0,\"speed\":0.3},{\"u\":0.6,\"speed\":0.3},{\"u\":0.62,\"speed\":1.6},{\"u\":1,\"speed\":1.6}]. Pass empty points to reset.", JSONObject()
            .put("type", "object").put("required", JSONArray().put("layerId")).put("properties", JSONObject()
                .put("layerId", JSONObject().put("type", "string"))
                .put("points", JSONObject().put("type", "array").put("items", JSONObject().put("type", "object"))))) { b, a ->
            val e = McpTools.editorOf(b)
            val layerId = McpTools.layerIds(a, "layerId")?.firstOrNull() ?: throw ToolStop("layerId is required")
            val raw = McpTools.objects(a, "points")
            val layer = e.scene.layer(layerId) ?: throw ToolStop("no layer $layerId")
            McpTools.need(layer.mediaTimed, "speed curves work on video and audio layers")
            val points = if (raw.isEmpty()) null else raw.map { p ->
                val u = McpTools.float(p, "u", 0f).coerceIn(0f, 1f)
                val speed = McpTools.float(p, "speed", 1f).coerceIn(0.1f, 10f)
                app.absentmotion.model.CurvePoint(u, speed, McpTools.optString(p, "ease"))
            }.sortedBy { it.u }
            McpTools.need(points == null || points.size in 2..10, "need 2..10 curve points")
            e.edit { s -> s.update(layerId) { it.withSpeedCurve(points) } }
            JSONObject().put("layerId", layerId.toString()).put("points", points?.size ?: 0).toString()
        },

        tool("camera_add", "Add a 3D camera layer and optionally parent layers to it so camera moves move the scene. fov 10..150.", JSONObject()
            .put("type", "object").put("properties", JSONObject()
                .put("fov", JSONObject().put("type", "number"))
                .put("parentIds", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
                .put("startMs", JSONObject().put("type", "integer"))
                .put("endMs", JSONObject().put("type", "integer")))) { b, a ->
            val e = McpTools.editorOf(b)
            var outId = 0L
            e.edit { s ->
                val start = McpTools.int(a, "startMs", 0).coerceAtLeast(0)
                val end = McpTools.optInt(a, "endMs")?.coerceAtLeast(start + 1) ?: maxOf(s.totalTime, start + 1)
                val cam = Layer(XmlNode("camera", linkedMapOf(
                    "id" to "${Layer.newId()}", "label" to "Camera",
                    "startTime" to "$start", "endTime" to "$end",
                )))
                val fov = McpTools.optInt(a, "fov")
                val withFov = if (fov != null) cam.withValue(app.absentmotion.model.CameraFov, formatFloats(floatArrayOf(fov.toFloat().coerceIn(10f, 150f)))) else cam
                outId = withFov.id
                var next = s.add(withFov)
                McpTools.layerIds(a, "parentIds")?.forEach { childId -> next = next.update(childId) { l -> l.copy(node = l.node.with("parent", "${withFov.id}")) } }
                next
            }
            JSONObject().put("layerId", outId.toString()).toString()
        },

        tool("playhead_set", "Move the editor playhead to a time in ms.", schema("atMs", type = "integer", required = listOf("atMs"))) { b, a ->
            val e = McpTools.editorOf(b)
            val at = McpTools.int(a, "atMs", 0).coerceAtLeast(0)
            e.frame = e.scene.frameAt(at).coerceIn(0, maxOf(e.scene.lastFrame, 0))
            JSONObject().put("timeMs", e.timeMs).toString()
        },
    )

    private fun tool(name: String, description: String, input: JSONObject, run: suspend (McpBridge, JSONObject) -> String): Tool =
        Triple(name, description, run)

    private fun schema(prop: String? = null, type: String = "string", required: List<String> = emptyList()): JSONObject {
        val props = JSONObject()
        if (prop != null) props.put(prop, JSONObject().put("type", type))
        return JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(required))
    }

    private fun numberOf(v: Any?): Float = when (v) {
        is Number -> v.toFloat()
        is String -> v.trim().toFloatOrNull() ?: throw ToolStop("bad number $v")
        else -> throw ToolStop("bad number")
    }

    private fun vec2(v: Any?, fallback: FloatArray): FloatArray = when (v) {
        is JSONArray -> floatArrayOf(numberOf(v.opt(0)), numberOf(v.opt(1)))
        is String -> v.split(',').mapNotNull { it.trim().toFloatOrNull() }.toFloatArray().let { if (it.size == 1) floatArrayOf(it[0], it[0]) else it }
        is Number -> floatArrayOf(v.toFloat(), v.toFloat())
        else -> fallback
    }

    private fun vec3(v: Any?, fallback: FloatArray): FloatArray = when (v) {
        is JSONArray -> floatArrayOf(numberOf(v.opt(0)), numberOf(v.opt(1)), v.opt(2)?.let { numberOf(it) } ?: fallback.getOrElse(2) { 0f })
        is String -> v.split(',').mapNotNull { it.trim().toFloatOrNull() }.toFloatArray()
        is Number -> floatArrayOf(v.toFloat(), fallback.getOrElse(1) { 0f }, fallback.getOrElse(2) { 0f })
        else -> fallback
    }

    private fun bandOf(a: JSONObject): BeatBand = when (McpTools.string(a, "band", "all").lowercase()) {
        "bass" -> BeatBand.Bass
        "mid" -> BeatBand.Mid
        "high" -> BeatBand.High
        else -> BeatBand.All
    }

    private fun modeOf(a: JSONObject): BeatMode = if (McpTools.string(a, "mode", "beats").lowercase() == "hits") BeatMode.Hits else BeatMode.Beats

    private fun audioLayerOf(s: app.absentmotion.model.Scene, a: JSONObject): Layer {
        val layerId = McpTools.layerIds(a, "layerId")?.firstOrNull()
        val layer = layerId?.let { s.layer(it) }
            ?: s.layers.firstOrNull { it.soundUri != null && it.kind == "audio" }
            ?: s.layers.firstOrNull { it.soundUri != null }
            ?: throw ToolStop("no audio layer in the project")
        McpTools.need(layer.soundUri != null, "layer ${layer.id} has no sound")
        return layer
    }

    internal fun applyParams(def: EffectDefinition, instance: XmlNode, params: JSONObject): XmlNode {
        fun param(id: String) = def.params.firstOrNull { it.id == id }
        fun format(p: EffectParam?, value: Any?): String = when (p?.kind) {
            "color" -> {
                val text = value?.toString().orEmpty().lowercase()
                if (text.startsWith("#")) (if (text.length == 7) "#ff" + text.drop(1) else text) else text
            }
            "point" -> if (value is JSONArray) formatFloats(floatArrayOf(numberOf(value.opt(0)), numberOf(value.opt(1)))) else value.toString()
            "switch" -> if (value is Boolean) value.toString() else if (numberOf(value) != 0f) "true" else "false"
            "choice" -> when (value) {
                is Number -> value.toInt().toString()
                is String -> value.toIntOrNull()?.toString() ?: p.options.indexOfFirst { it.equals(value, ignoreCase = true) }.takeIf { it >= 0 }?.toString() ?: value
                else -> value.toString()
            }
            else -> when (value) {
                is Number -> formatFloats(floatArrayOf(value.toFloat()))
                is String -> value
                else -> value.toString()
            }
        }
        return instance.copy(children = instance.children.map { c ->
            val name = c["name"] ?: ""
            if (c.name == "property" && params.has(name)) c.with("value", format(param(name), params.opt(name))) else c
        })
    }

    private fun patchRaw(instance: XmlNode, params: JSONObject): XmlNode = instance.copy(children = instance.children.map { c ->
        val name = c["name"] ?: ""
        if (c.name == "property" && params.has(name)) c.with("value", params.opt(name)?.toString() ?: "") else c
    })

    private fun Layer.withEffectKeys(index: Int, property: String, keys: List<Keyframe>): Layer =
        withEffect(index) { e ->
            val old = e.effectProperty(property)
            val fresh = XmlNode("property", mapOf("name" to property, "type" to if (property == "color") "color" else "float")).withKeyframes(keys)
            e.copy(children = if (old == null) e.children + fresh else e.children.map { if (it === old) old.withKeyframes(keys) else it })
        }
}