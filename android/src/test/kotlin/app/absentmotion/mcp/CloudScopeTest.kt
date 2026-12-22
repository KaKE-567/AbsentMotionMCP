package app.absentmotion.mcp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudScopeTest {
    @Test
    fun readOnlyAndExpired() {
        var live = true
        val access = CloudScope(false, false) { live }
        assertTrue(access.allows("project_info"))
        for (tool in listOf("frame_preview", "text_add", "project_save", "media_import", "device_media_list")) {
            assertFalse(access.allows(tool))
        }
        access.requireAccess("project_info", "first")
        live = false
        assertThrows(JsonRpcError::class.java) { access.requireAccess("project_info", "first") }
    }

    @Test
    fun projectLock() {
        val access = CloudScope(true, true) { true }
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
