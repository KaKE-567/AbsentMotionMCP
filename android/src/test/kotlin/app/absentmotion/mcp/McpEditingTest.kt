package app.absentmotion.mcp

import app.absentmotion.editor.perspectiveCamera
import app.absentmotion.effects.EffectParam
import app.absentmotion.model.CameraMove
import app.absentmotion.model.Layer
import app.absentmotion.model.PropRef
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.cameraFrame
import app.absentmotion.model.withCameraMove
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class McpEditingTest {
    private fun shape(id: Long, start: Int = 0, end: Int = 2000) = Layer(XmlNode("shape", mapOf(
        "id" to "$id", "startTime" to "$start", "endTime" to "$end", "s" to ".rect", "fillType" to "color",
    ))).withTransform("location", 540f, 960f, 7f)

    private fun scene(vararg layers: Layer) = Scene(XmlNode("scene", mapOf(
        "width" to "1080", "height" to "1920", "fps" to "30", "totalTime" to "3000",
    ), layers.map { it.node }))

    @Test
    fun descriptorsSurviveWireEncoding() {
        val tools = McpTools.all
        assertEquals(tools.size, tools.map { it.name }.distinct().size)
        for (tool in tools) {
            val descriptor = JSONObject(tool.descriptor().toString())
            val schema = descriptor.getJSONObject("inputSchema")
            assertEquals("object", schema.getString("type"))
            val props = schema.getJSONObject("properties")
            for (key in props.keys()) {
                val field = props.getJSONObject(key)
                if (field.getString("type") == "array") assertTrue(field.has("items"))
            }
            val required = schema.optJSONArray("required") ?: continue
            for (i in 0 until required.length()) assertTrue(props.has(required.getString(i)))
        }
        val ramp = tools.single { it.name == "speed_curve" }
        assertThrows(ToolStop::class.java) { ramp.checkRequired(JSONObject().put("layerId", "1")) }
        val track = tools.single { it.name == "keyframes_batch" }.descriptor().getJSONObject("inputSchema")
            .getJSONObject("properties").getJSONObject("tracks").getJSONObject("items")
        assertTrue(track.getJSONObject("properties").getJSONObject("keys").has("items"))
    }

    @Test
    fun destinationCurveAndScreenDegreesRoundTrip() {
        val initial = scene(shape(1, start = 200), shape(2))
        val tracks = JSONArray("""[
            {"layerId":"1","property":"rotation","keys":[{"ms":200,"value":0},{"ms":1200,"value":90,"easing":"cubicBezier 0.22 1 0.36 1"}]},
            {"layerId":"2","property":"location","keys":[{"frame":3,"value":[300,700]}]},
            {"layerId":"2","property":"fillColor","keys":[{"ms":0,"value":"#7854ff"}]}
        ]""")
        val (next, report) = MotionTools.plan(initial, 0, tracks)
        assertEquals(3, report.length())
        assertEquals(3000, next.totalTime)
        assertTrue(next.layerAt(1, 700)!!.rotation > 70f)
        val second = next.layer(2)!!
        assertEquals(7f, second.location[2], 0.001f)
        assertEquals(0xff7854ff.toInt(), second.fillColor)
        assertEquals(next.frameTime(3), second.timeOf(second.keyframes(PropRef.Location).single().t))
        val read = ProjectTools.layerJson(next.layer(1)!!, 1200, 30, detail = true).getJSONArray("keyframes")
        val last = read.getJSONObject(0).getJSONArray("keys").getJSONObject(1)
        assertEquals(90.0, last.getDouble("value"), 0.001)
        assertEquals(1200, last.getInt("ms"))
        assertEquals(0f, initial.layer(1)!!.rotation, 0.001f)
    }

    @Test
    fun mergeKeepsOtherKeysAndClearingFreezesSample() {
        val start = scene(shape(1))
        val first = MotionTools.plan(start, 0, JSONArray("""[{"layerId":"1","property":"opacity",
            "keys":[{"ms":0,"value":0},{"ms":1000,"value":1}]}]""")).first
        val merged = MotionTools.plan(first, 0, JSONArray("""[{"layerId":"1","property":"opacity",
            "keys":[{"ms":500,"value":0.3},{"ms":1000,"value":0.9}]}]""")).first
        assertEquals(3, merged.layer(1)!!.keyframes(PropRef.Opacity).size)
        assertEquals(0.9f, merged.layerAt(1, 1000)!!.opacity, 0.001f)
        val cleared = MotionTools.plan(merged, 500, JSONArray("""[{"layerId":"1","property":"opacity","mode":"replace","keys":[]}]""")).first
        assertTrue(cleared.layer(1)!!.keyframes(PropRef.Opacity).isEmpty())
        assertEquals(0.3f, cleared.layer(1)!!.opacity, 0.001f)
    }

    @Test
    fun badTracksFailBeforeAnyCommit() {
        val initial = scene(shape(1), shape(2).withLock("all"))
        val good = """{"layerId":"1","property":"scale","keys":[{"ms":0,"value":1.2}]}"""
        val first = good.replace("scale", "rotation")
        for (bad in listOf(
            first, good.replace("scale", "typo"), good.replace("\"1\"", "\"2\""),
            good.replace("\"1\"", "\"99\""), good.replace("1.2", "[1]"),
            good.replace("\"ms\":0", "\"ms\":3001"), good.replace("\"ms\":0", "\"ms\":0,\"frame\":0"),
            good.replace("1.2", "1.2,\"easing\":\"easeMagic\""),
            good.replace("\"property\"", "\"effectIndex\":8,\"property\""),
        )) {
            val error = assertThrows(ToolStop::class.java) { MotionTools.plan(initial, 0, JSONArray("[$first,$bad]")) }
            assertTrue(error.message.orEmpty().contains("tracks[1]"))
        }
        assertTrue(initial.layer(1)!!.keyframes(PropRef.Scale).isEmpty())
    }

    @Test
    fun effectTrackIsAddressableAndReadable() {
        val param = XmlNode("property", mapOf("name" to "strength", "type" to "float", "value" to "0.3"))
        val effect = XmlNode("effect", mapOf("id" to "sample"), listOf(param))
        val layer = shape(1)
        val before = scene(layer.copy(node = layer.node.copy(children = layer.node.children + effect)))
        val track = """[{"layerId":"1","effectIndex":0,"property":"strength","keys":[{"ms":0,"value":0.1},{"ms":500,"value":0.9}]}]"""
        val after = MotionTools.plan(before, 0, JSONArray(track)).first
        val info = ProjectTools.layerJson(after.layer(1)!!, 500, 30, true)
        assertEquals(0, info.getJSONArray("keyframes").getJSONObject(0).getInt("effectIndex"))
        assertEquals(0.9, info.getJSONArray("effects").getJSONObject(0).getJSONObject("params").getDouble("strength"), 0.001)
        assertThrows(ToolStop::class.java) { MotionTools.plan(before, 0, JSONArray(track.replace("strength", "strngth"))) }
        val gain = EffectParam("gain", "Gain", "float", "0", min = 0f, max = 1f)
        assertThrows(ToolStop::class.java) { effectValue(gain, 2.0) }
    }

    @Test
    fun previewMaintainsAspectAndRejectsOversizedRequests() {
        val s = scene(shape(1))
        val one = PreviewTools.request(s, 150, JSONObject().put("width", 270))
        assertEquals(480, one.height)
        assertEquals(listOf(150), one.times)
        val many = JSONObject("""{"timesMs":[-1,400,3001]}""")
        val seq = PreviewTools.request(s, 0, many)
        assertEquals(listOf(0, 400, 3000), seq.times)
        assertEquals(270, seq.width)
        assertThrows(ToolStop::class.java) { PreviewTools.request(s, 0, many.put("width", 1080)) }
        assertThrows(ToolStop::class.java) { PreviewTools.request(s, 0, JSONObject("""{"timesMs":[]}""")) }
    }

    @Test
    fun cutsAreContiguousAndDoNotSplitOtherLayers() {
        val s = scene(shape(1), shape(2))
        val (next, parts) = TimelineTools.split(s, 1, JSONArray("[1000,500]"))
        assertEquals(3, parts.length())
        assertEquals(4, next.layers.size)
        assertEquals(499, parts.getJSONObject(0).getInt("endMs"))
        assertEquals(500, parts.getJSONObject(1).getInt("startMs"))
        assertEquals(999, parts.getJSONObject(1).getInt("endMs"))
        assertEquals(1000, parts.getJSONObject(2).getInt("startMs"))
        assertEquals(s.layer(2), next.layer(2))
        assertThrows(ToolStop::class.java) { TimelineTools.split(s, 1, JSONArray("[500,501]")) }
        assertThrows(ToolStop::class.java) { TimelineTools.split(s, 1, JSONArray("[0]")) }
    }

    @Test
    fun speedNormalizationHoldsAnExistingCut() {
        val video = Layer(XmlNode("shape", mapOf("id" to "1", "startTime" to "500", "endTime" to "2499",
            "fillType" to "media", "fillVideo" to "movie", "inTime" to "100", "outTime" to "2100")))
        val points = JSONArray("""[{"u":0,"speed":0.4},{"u":0.7,"speed":0.5},{"u":1,"speed":2}]""")
        val free = TimelineTools.ramp(video, points, false)
        val fixed = TimelineTools.ramp(video, points, true)
        assertTrue(free.endTime > video.endTime)
        assertEquals(video.endTime, fixed.endTime)
        assertEquals(video.startTime, fixed.startTime)
        assertEquals(video.mediaFill?.inTime, fixed.mediaFill?.inTime)
        assertEquals(3, TimelineTools.curveJson(fixed).length())
        assertThrows(ToolStop::class.java) { TimelineTools.ramp(video, JSONArray("""[{"u":0,"speed":1},{}]"""), false) }
    }

    @Test
    fun cameraStartsFittedAndPushInReducesFraming() {
        val s = scene(shape(1))
        val cam = Layer(s.perspectiveCamera(mapOf("id" to "3", "startTime" to "0", "endTime" to "2000"), 48f))
        assertEquals(1080f, cam.cameraFrame(1080, 1920).first, 0.1f)
        assertEquals(540f, cam.location[0], 0.01f)
        val moved = s.add(cam).withCameraMove(3, CameraMove.PushIn, 0, 1000)
        assertTrue(moved.layerAt(3, 1000)!!.cameraFrame(1080, 1920).first < 1080f)
    }

    @Test
    fun parentingKeepsWorldPlacementAndRejectsCycles() {
        val source = scene(shape(1), shape(2))
        val linked = with(TimelineTools) { source.reparent(listOf(2L), 1L, 0) }
        assertEquals("1", linked.layer(2)!!.node["parent"])
        assertEquals(0f, linked.layer(2)!!.location[0], 0.01f)
        assertThrows(ToolStop::class.java) { with(TimelineTools) { linked.reparent(listOf(1L), 2L, 0) } }
        assertFalse(source.layer(2)!!.node.attrs.containsKey("parent"))
    }
}
