package top.allenxiang.xr.dontlook.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import top.allenxiang.xr.dontlook.domain.model.*
import java.io.File
import java.net.URI
import java.security.MessageDigest

const val GUIDE = "https://github.com/Allen-GX/dont-look-challenge-spatial/blob/main/docs/gallery.md"
const val PRIVACY = "https://xrclub.allenxiang.top/dontlook/privacy"
internal const val MAX_INDEX = 512 * 1024
internal const val MAX_IMAGE = 5 * 1024 * 1024
internal const val MAX_LEVEL = 120L * 1024 * 1024
internal const val MAX_STORAGE = 512L * 1024 * 1024
internal const val MAX_STORED = 24
private val slug = Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,39}")
private val section = Regex("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,99}")
private val hash = Regex("[a-f0-9]{64}")

internal fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

internal data class Source(val input: String, val index: HttpUrl) {
    companion object {
        fun from(text: String): Source {
            val raw = text.trim().trimEnd('/')
            require(raw.length in 3..360 && raw.none { it.isWhitespace() || it.isISOControl() }) { "请填写有效的公开地址" }
            val value = if ("://" !in raw && raw.count { it == '/' } == 1)
                "https://github.com/$raw" else if (raw.startsWith("github.com/")) "https://$raw" else raw
            val uri = URI(value)
            require(uri.scheme == "https" && uri.host != null && uri.host.contains('.') && !uri.host.contains(':') &&
                uri.port in setOf(-1, 443) && uri.userInfo == null && uri.query == null && uri.fragment == null)
            if (uri.host.all { it.isDigit() || it == '.' }) {
                val octets = uri.host.split('.')
                require(octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 && it == it.toInt().toString() })
                require(publicAddress(java.net.InetAddress.getByAddress(octets.map { it.toInt().toByte() }.toByteArray())))
            }
            val parts = uri.rawPath.removePrefix("/").split('/')
            require(parts.all(section::matches))
            if (uri.host.equals("github.com", ignoreCase = true)) {
                require(parts.size == 2)
                val repo = parts[0] + "/" + parts[1].removeSuffix(".git")
                require(section.matches(repo.substringAfter('/')))
                return Source(repo, "https://raw.githubusercontent.com/$repo/main/dontlook.json".toHttpUrl())
            }
            require(parts.last().endsWith(".json"))
            val url = value.toHttpUrl()
            return Source(url.toString(), url)
        }
    }
}

internal data class Item(val path: String, val sha: String, val ratio: String, val zones: List<Zone>) {
    val frame: Frame get() = when (ratio) {
        "16:9" -> Frame.WIDE
        "9:16" -> Frame.PORTRAIT
        "3:4" -> Frame.AI
        else -> error("Unsupported ratio")
    }

    companion object {
        fun parse(obj: JSONObject): Item {
            val path = obj.getString("path")
            require(path.length in 5..200 && path.split('/').all(section::matches))
            require(path.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png"))
            val digest = obj.getString("sha256")
            require(hash.matches(digest))
            val ratio = obj.getString("ratio")
            require(ratio in setOf("9:16", "16:9", "3:4"))
            val list = obj.getJSONArray("zones")
            require(list.length() in 1..8)
            val zones = List(list.length()) { i ->
                val coords = list.getJSONArray(i)
                require(coords.length() == 4)
                fun value(n: Int) = (coords.get(n) as Number).toFloat()
                Zone(value(0), value(1), value(2), value(3)).also { require(it.valid()) }
            }
            return Item(path, digest, ratio, zones)
        }
    }
}

internal data class RemoteLevel(
    val source: Source, val book: String, val id: String, val name: String,
    val items: List<Item>, val json: String
) {
    val key = sha256((source.index.toString() + "#" + id).toByteArray())
    val panel: Frame = if (items.any { it.frame == Frame.WIDE }) Frame.WIDE else items.first().frame
    fun cached(folder: File): LocalLevel {
        val photos = items.map { item ->
            val file = folder.resolve(item.sha)
            require(file.isFile && file.length() in 1..MAX_IMAGE.toLong())
            val frame = if (panel == Frame.WIDE && item.frame == Frame.PORTRAIT) Frame.INSET else item.frame
            Photo(item.path, frame, item.zones, file)
        }
        return LocalLevel(key, source.input, book, name, panel, photos)
    }
}

internal data class LocalLevel(
    val key: String, val source: String, val book: String, val name: String,
    val panel: Frame, val photos: List<Photo>
)

internal object Catalog {
    private fun title(raw: String): String {
        require(raw.isNotBlank() && raw.length <= 24 && cleanName(raw) == raw)
        return raw
    }

    // The Android JSON reader is permissive. Bound recursion before handing it untrusted input.
    // The protocol only uses double-quoted strings and disallows comments.
    private fun checkDepth(raw: String) {
        var depth = 0
        var quoted = false
        var escaped = false
        for (c in raw) {
            if (quoted) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> quoted = false
                }
            } else when (c) {
                '"' -> quoted = true
                '{', '[' -> depth++
                '}', ']' -> depth--
                '/', '#', '\'', '(', ')' -> error("Unsupported JSON")
            }
            require(depth in 0..12)
        }
        require(!quoted && depth == 0 && raw.trim().let { it.startsWith('{') && it.endsWith('}') })
    }

    fun parse(source: Source, raw: String): List<RemoteLevel> {
        require(raw.toByteArray().size in 1..MAX_INDEX)
        checkDepth(raw)
        val root = JSONObject(raw)
        require(root.get("version") == 1)
        val book = title(root.getString("name"))
        val levels = root.getJSONArray("levels")
        require(levels.length() in 1..12)
        val ids = mutableSetOf<String>()
        return List(levels.length()) { n ->
            val value = levels.getJSONObject(n)
            val id = value.getString("id")
            require(slug.matches(id) && ids.add(id))
            val name = title(value.getString("name"))
            val images = value.getJSONArray("photos")
            require(images.length() in ROUNDS..60)
            val items = List(images.length()) { Item.parse(images.getJSONObject(it)) }
            require(items.distinctBy { it.sha }.size == items.size && items.distinctBy { it.path }.size == items.size)
            // Preserve the legacy 16:9 chapter's portrait insets. A 3:4 chapter is always uniform.
            require(items.none { it.ratio == "3:4" } || items.all { it.ratio == "3:4" })
            val json = JSONObject().put("version", 1).put("name", book)
                .put("levels", org.json.JSONArray().put(value)).toString()
            require(json.toByteArray().size <= MAX_INDEX)
            RemoteLevel(source, book, id, name, items, json)
        }
    }
}
