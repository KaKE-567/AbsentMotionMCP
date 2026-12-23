package app.absentmotion.mcp

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AssetUploadTest {
    private val bytes = "RIFF0000WAVEfake".toByteArray()
    private val key = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } + ".wav"
    private fun request(start: Int, end: Int) = JSONObject().put("assetId", key).put("size", bytes.size)
        .put("offset", start).put("data", Base64.getEncoder().encodeToString(bytes.copyOfRange(start, end)))

    @Test
    fun stageAndRetry() {
        val dir = Files.createTempDirectory("mcp-stage").toFile()
        try {
            fun send(a: JSONObject) = AssetTools.receive(dir, a)
            assertThrows(ToolStop::class.java) { send(request(8, 16)) }
            assertFalse(send(request(0, 8)).getBoolean("ready"))
            assertEquals(8, send(request(0, 8)).getInt("nextOffset"))
            assertFalse(File(dir, key).exists())
            assertThrows(ToolStop::class.java) { send(request(0, 8).put("data", "YWJj")) }
            assertTrue(send(request(8, 16)).getBoolean("ready"))
            assertTrue(send(request(8, 16)).getBoolean("ready"))
            assertTrue(File(dir, key).readBytes().contentEquals(bytes))
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun rejectsBadTransfers() {
        val dir = Files.createTempDirectory("mcp-reject").toFile()
        try {
            for (id in listOf("../$key", "0".repeat(64) + ".wav", key.replace(".wav", ".jpg"), key + ".apk")) {
                assertThrows(ToolStop::class.java) { AssetTools.receive(dir, request(0, 16).put("assetId", id)) }
            }
            assertThrows(ToolStop::class.java) { AssetTools.receive(dir, request(0, 16).put("size", 70000000)) }
            assertThrows(ToolStop::class.java) { AssetTools.receive(dir, request(0, 16).put("data", "???")) }
            assertTrue(dir.listFiles().orEmpty().isEmpty())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun onlyFullCloudCanStage() {
        val bounded = CloudScope(true, true)
        val full = CloudScope(false, false, fullControl = true)
        for (tool in AssetTools.all) {
            assertFalse(bounded.allows(tool.name))
            assertTrue(full.allows(tool.name))
        }
    }
}
