package app.absentmotion.mcp

import app.absentmotion.fonts.FontLibrary
import app.absentmotion.mcp.McpTools.Companion.need
import app.absentmotion.platform.Uri
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object AssetTools {
    private const val chunk = 512 * 1024
    private const val maxFile = 64 * 1024 * 1024
    private const val quota = 256L * 1024 * 1024
    private val valid = Regex("[a-f0-9]{64}[.](png|jpg|jpeg|webp|wav|mp3|m4a|aac|ogg|flac|ttf|otf)")
    private val lock = Any()
    private fun kind(id: String) = when (id.substringAfterLast('.')) {
        "ttf", "otf" -> "font"
        "png", "jpg", "jpeg", "webp" -> "image"
        else -> "audio"
    }
    private fun directory(b: McpBridge) = File(b.context.cacheDir, "mcp-assets-v1")
    private fun id(a: JSONObject) = a.optString("assetId").also { need(valid.matches(it), "expected lowercase SHA-256.extension") }
    private fun describe(file: File) = JSONObject().put("assetId", file.name).put("kind", kind(file.name)).put("bytes", file.length())
    private fun header(file: File, ext: String): Boolean {
        val h = ByteArray(12)
        if (file.inputStream().use { it.read(h) } != h.size) return false
        val s = String(h, Charsets.ISO_8859_1)
        return when (ext) {
            "png" -> s.startsWith("\u0089PNG\r\n\u001a\n")
            "jpeg", "jpg" -> s.startsWith("\u00ff\u00d8\u00ff")
            "webp" -> s.startsWith("RIFF") && s.endsWith("WEBP")
            "wav" -> s.startsWith("RIFF") && s.endsWith("WAVE")
            "mp3" -> s.startsWith("ID3") || (h[0].toInt() == -1 && h[1].toInt() and 224 == 224)
            "aac" -> h[0].toInt() == -1 && h[1].toInt() and 246 == 240
            "m4a" -> s.substring(4, 8) == "ftyp"
            "ogg" -> s.startsWith("OggS")
            "flac" -> s.startsWith("fLaC")
            "ttf" -> s.startsWith("\u0000\u0001\u0000\u0000") || s.startsWith("true")
            "otf" -> s.startsWith("OTTO")
            else -> false
        }
    }

    internal fun receive(dir: File, a: JSONObject): JSONObject = synchronized(lock) {
        val key = id(a)
        val size = integer(a.opt("size"), "size")
        val offset = integer(a.opt("offset"), "offset")
        need(size in 12..maxFile && offset in 0 until size, "invalid offset or file size (64 MiB maximum)")
        val encoded = a.optString("data")
        need(encoded.length in 1..((chunk + 2) / 3 * 4), "expected up to 512 KiB per chunk")
        val bytes = try { Base64.getDecoder().decode(encoded) } catch (_: IllegalArgumentException) { throw ToolStop("invalid base64") }
        need(bytes.size in 1..minOf(chunk, size - offset), "invalid chunk size")
        need(dir.isDirectory || dir.mkdirs(), "asset cache unavailable")
        val final = File(dir, key)
        if (final.isFile) {
            need(final.length() == size.toLong(), "size mismatch")
            return@synchronized describe(final).put("ready", true).put("nextOffset", size)
        }
        val part = File(dir, "$key.part")
        val files = dir.listFiles() ?: throw ToolStop("cannot list asset cache")
        files.filter { it.extension == "part" && System.currentTimeMillis() - it.lastModified() > 86400000L }.forEach { it.delete() }
        need(part.exists() || files.size < 256, "asset cache full")
        need(offset <= part.length(), "missing earlier chunk, resume at ${part.length()}")
        RandomAccessFile(part, "rw").use { out ->
            out.seek(offset.toLong())
            if (offset.toLong() == out.length()) {
                need(files.sumOf { it.length() } + bytes.size <= quota, "asset cache exceeds 256 MiB")
                out.write(bytes)
            } else {
                need(offset + bytes.size <= out.length(), "overlapping chunk")
                val prior = ByteArray(bytes.size)
                out.readFully(prior)
                need(prior.contentEquals(bytes), "conflicting retry")
            }
        }
        need(part.length() <= size, "inconsistent upload size")
        if (part.length() < size) return@synchronized JSONObject().put("assetId", key).put("ready", false).put("nextOffset", part.length())
        val hash = MessageDigest.getInstance("SHA-256")
        part.inputStream().buffered().use { input ->
            val buf = ByteArray(65536)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                hash.update(buf, 0, n)
            }
        }
        val hex = hash.digest().joinToString("") { "%02x".format(it) }
        if (hex != key.substringBefore('.') || !header(part, final.extension)) {
            part.delete()
            throw ToolStop("asset checksum or file type mismatch")
        }
        need(part.renameTo(final), "could not commit asset")
        describe(final).put("ready", true).put("nextOffset", size)
    }

    private fun input(vararg keys: String, optional: List<String> = emptyList()): JSONObject {
        val props = JSONObject()
        for (key in keys.toList() + optional) {
            props.put(key, JSONObject().put("type", if (key in listOf("assetId", "data", "label")) "string" else "integer"))
        }
        return JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(keys.toList()))
    }

    val all = listOf(
        tool("asset_upload", "Stage one base64 chunk in private cache. assetId is lowercase SHA-256 plus extension. size and offset are bytes. Send at most 512 KiB per chunk. Resume at nextOffset until ready.", input("assetId", "size", "offset", "data")) { b, a ->
            withContext(Dispatchers.IO) { receive(directory(b), a).toString() }
        },
        tool("asset_library", "List completed staged assets and installed custom font references.", schema()) { b, _ ->
            withContext(Dispatchers.IO) {
                val items = JSONArray()
                directory(b).listFiles()?.filter { valid.matches(it.name) && it.isFile }?.forEach { items.put(describe(it)) }
                JSONObject().put("assets", items).put("fonts", JSONArray(FontLibrary(b.context).importedFonts().map { it.xml })).toString()
            }
        },
        tool("asset_discard", "Discard a staged file or partial transfer. Does not remove imported layers or installed fonts.", input("assetId")) { b, a ->
            val key = id(a)
            withContext(Dispatchers.IO) {
                synchronized(lock) {
                    val files = listOf(File(directory(b), key), File(directory(b), "$key.part"))
                    JSONObject().put("removed", files.count { it.delete() }).toString()
                }
            }
        },
        Tool("asset_import", "Install a staged TTF/OTF and return font for text_add, or copy staged image/audio to the open project as an editable layer. Use once, then verify.", input("assetId", optional = listOf("startMs", "durationMs", "fromMs", "toMs", "label"))) { b, a ->
            val key = id(a)
            val file = File(directory(b), key)
            need(file.isFile, "upload missing or incomplete")
            val uri = Uri.parse(file.toURI().toASCIIString())
            if (kind(key) == "font") {
                val font = withContext(Dispatchers.IO) { FontLibrary(b.context).import(uri).xml }
                JSONArray().put(textBlock(JSONObject().put("font", font).toString()))
            } else {
                val args = JSONObject(a.toString()).put("uri", uri.toString()).put("kind", kind(key))
                ProjectTools.all.first { it.name == "media_import" }.execute(b, args)
            }
        },
    )
}
