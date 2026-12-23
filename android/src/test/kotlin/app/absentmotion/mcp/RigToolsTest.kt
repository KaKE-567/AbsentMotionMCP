package app.absentmotion.mcp

import app.absentmotion.editor.perspectiveCamera
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RigToolsTest {
    private val base = Scene(XmlNode("scene", mapOf("width" to "1080", "height" to "1920", "fps" to "60", "totalTime" to "2000")))
    private fun attrs(id: Int) = mapOf("id" to "$id", "startTime" to "0", "endTime" to "2000")
    private fun layer(id: Int, type: String): Layer {
        if (type == "camera") return Layer(base.perspectiveCamera(attrs(id), 48f))
        val effects = listOf("exposure" to "stops", "motionblur" to "tune").map { (name, prop) ->
            XmlNode("effect", mapOf("id" to "absent.$name"), listOf(XmlNode("property", mapOf("name" to prop, "type" to "float", "value" to "0"))))
        }
        return Layer(XmlNode(type, attrs(id), effects)).withTransform("location", 540f, 960f, 0f).withRotation(11f)
    }
    private fun args(name: String, ids: List<String>) = JSONObject().put("preset", name)
        .put("ids", JSONArray(ids)).put("startFrame", 0).put("endFrame", 36)

    @Test
    fun everyPresetProducesEditableTracks() {
        for (name in RigTools.catalog.keys) {
            val type = when {
                name.startsWith("camera") -> "camera"
                name.startsWith("type") -> "text"
                else -> "shape"
            }
            val pair = name.startsWith("cut") || type == "text"
            val before = base.add(layer(1, type)).let { if (pair) it.add(layer(2, type)) else it }
            val input = args(name, if (pair) listOf("2", "1") else listOf("1"))
            val plan = RigTools.build(before, input)
            assertTrue(plan.getBoolean("dryRun"))
            val tracks = plan.getJSONArray("tracks")
            val after = MotionTools.plan(before, 0, tracks).first
            assertTrue(name, after != before)
            assertThrows(ToolStop::class.java) { RigTools.build(after, input) }
            if (name == "type-cascade") assertEquals(11f, after.layerAt(2, 700)!!.rotation, 0.01f)
        }
    }

    @Test
    fun rejectBadTargets() {
        val s = base.add(layer(1, "shape"))
        for (name in listOf("type-rise", "cut-slide", "camera-bank", "unknown")) {
            assertThrows(ToolStop::class.java) { RigTools.build(s, args(name, listOf("1"))) }
        }
        assertThrows(ToolStop::class.java) { RigTools.build(s, args("cut-slide", listOf("1", "1"))) }
    }
}
