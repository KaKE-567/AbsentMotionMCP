package app.absentmotion.mcp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudScopeTest {
    @Test
    fun readOnlyAndStopped() {
        val access = CloudScope(false, false)
        assertTrue(access.allows("project_info"))
        for (tool in listOf("frame_preview", "text_add", "project_save", "media_import", "device_media_list")) {
            assertFalse(access.allows(tool))
        }
        access.requireAccess("project_info", "first")
        access.stop()
        assertThrows(JsonRpcError::class.java) { access.requireAccess("project_info", "first") }
    }

    @Test
    fun stopRevokesEditsAndPreviewsAndCannotReopenOldSession() {
        val access = CloudScope(true, true)
        access.requireAccess("project_info", "first")
        access.requireAccess("project_save", "first")
        access.stop()
        access.stop()
        val next = CloudScope(true, true)
        assertTrue(next.active())
        assertFalse(access.active())
        for (name in listOf("project_info", "project_save", "frame_preview", "keyframes_batch")) {
            assertThrows(JsonRpcError::class.java) { access.requireAccess(name, "first") }
        }
    }

    @Test
    fun fullControlFollowsProjectSwitchesAndStops() {
        val access = CloudScope(false, false, fullControl = true)
        access.requireAccess("projects_list", null)
        access.requireAccess("project_create", null)
        access.requireAccess("project_info", "first")
        access.requireAccess("project_open", "first")
        access.requireAccess("project_info", "gemini")
        for (name in listOf("text_add", "frame_preview", "device_media_list", "layer_delete", "project_export")) {
            access.requireAccess(name, "gemini")
        }
        assertThrows(JsonRpcError::class.java) { access.requireAccess("unregistered", null) }
        access.stop()
        for (tool in McpTools.all) {
            assertFalse(access.allows(tool.name))
            assertThrows(JsonRpcError::class.java) { access.requireAccess(tool.name, "gemini") }
        }
    }

    @Test
    fun fullControlIncludesEveryRegisteredTool() {
        val access = CloudScope(false, false, fullControl = true)
        for (tool in McpTools.all) assertTrue(access.allows(tool.name))
    }

    @Test
    fun projectLock() {
        val access = CloudScope(true, true)
        assertThrows(JsonRpcError::class.java) { access.requireAccess("text_add", "first") }
        assertThrows(JsonRpcError::class.java) { access.requireAccess("project_info", null) }
        access.requireAccess("project_info", "first")
        access.requireAccess("frame_preview", "first")
        access.requireAccess("keyframes_batch", "first")
        assertThrows(JsonRpcError::class.java) { access.requireAccess("project_info", "second") }
        assertThrows(JsonRpcError::class.java) { access.requireAccess("project_save", "second") }
        for (tool in listOf("device_media_list", "media_import", "project_open", "layer_delete", "project_export")) {
            assertFalse(access.allows(tool))
        }
    }
}
