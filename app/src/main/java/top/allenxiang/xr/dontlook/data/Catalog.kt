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

/** The address identifies the complete series. Short forms and HTTPS aliases share one cache. */
@ConsistentCopyVisibility
internal data class Source private constructor(val input: String, val index: HttpUrl) {
    val key = sha256((if (index.host == "raw.githubusercontent.com" && input.startsWith("github.com/"))
        input.lowercase() else index.toString()).toByteArray())

    companion object {
        private fun github(owner: String, repo: String): Source {
            val name = repo.removeSuffix(".git")
            require(section.matches(owner) && section.matches(name))
            val path = "$owner/$name"
            return Source("github.com/$path", "https://raw.githubusercontent.com/$path/main/dontlook.json".toHttpUrl())
        }

        fun from(text: String): Source {
            val raw = text.trim().trimEnd('/')
            require(raw.length in 3..360 && raw.none { it.isWhitespace() || it.isISOControl() })
            val value = when {
                "://" in raw -> raw
                raw.startsWith("github/", true) && raw.count { it == '/' } == 2 ->
                    "https://github.com/" + raw.substringAfter('/')
                '.' !in raw.substringBefore('/') && raw.count { it == '/' } == 1 ->
                    "https://github.com/$raw" // V1.1 owner/repository
                else -> "https://$raw"
            }
            val uri = URI(value)
            val host = requireNotNull(uri.host).lowercase()
            require(uri.scheme.equals("https", true) && '.' in host && ':' !in host && !host.endsWith('.') &&
                uri.port in setOf(-1, 443) && uri.userInfo == null && uri.query == null && uri.fragment == null)
            if (host.all { it.isDigit() || it == '.' }) {
                val octets = host.split('.')
                require(octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 && it == it.toInt().toString() })
                require(publicAddress(java.net.InetAddress.getByAddress(octets.map { it.toInt().toByte() }.toByteArray())))
            }
            val parts = if (uri.rawPath.isEmpty()) emptyList() else uri.rawPath.removePrefix("/").split('/')
            require(parts.all(section::matches))
            if (host == "github.com" || host == "www.github.com") {
                require(parts.size == 2)
                return github(parts.first(), parts.last())
            }
            val full = if (parts.lastOrNull()?.endsWith(".json") == true) parts else parts + "dontlook.json"
            if (host == "raw.githubusercontent.com" && full.size == 4 &&
                full[2] == "main" && full[3] == "dontlook.json") return github(full[0], full[1])
            val url = "https://$host/".plus(full.joinToString("/")).toHttpUrl()
            val address = url.toString().removePrefix("https://")
            val directory = address.removeSuffix("/dontlook.json")
            // A folder ending in .json would otherwise be reparsed as a manifest on update.
            return Source(if (directory.endsWith(".json")) address else directory, url)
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

internal data class RemoteLevel(val id: String, val name: String, val items: List<Item>) {
    val panel = if (items.any { it.frame == Frame.WIDE }) Frame.WIDE else items.first().frame

    fun cached(folder: File): LocalLevel {
        val photos = items.map { item ->
            val file = folder.resolve(item.sha)
            require(file.isFile && file.length() in 1..MAX_IMAGE.toLong())
            val frame = if (panel == Frame.WIDE && item.frame == Frame.PORTRAIT) Frame.INSET else item.frame
            Photo(item.path, frame, item.zones, file)
        }
        return LocalLevel(id, name, panel, photos)
    }
}

internal data class RemoteSeries(
    val source: Source, val name: String, val levels: List<RemoteLevel>, val json: String
) {
    val key get() = source.key
    val count = levels.sumOf { it.items.size }
    fun cached(folder: File) = LocalSeries(key, source.input, name, levels.map { it.cached(folder) })
}

internal data class LocalLevel(val id: String, val name: String, val panel: Frame, val photos: List<Photo>)

internal data class LocalSeries(
    val key: String, val source: String, val name: String, val levels: List<LocalLevel>,
    val legacy: Boolean = false
) {
    init { require(levels.isNotEmpty()) }
    val count = levels.sumOf { it.photos.size }
    val summary get() = "${levels.size} 关  ·  $count 张"
}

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

    fun parse(source: Source, raw: String): RemoteSeries {
        require(raw.toByteArray().size in 1..MAX_INDEX)
        checkDepth(raw)
        val root = JSONObject(raw)
        require(root.get("version") == 1)
        val book = title(root.getString("name"))
        val levels = root.getJSONArray("levels")
        require(levels.length() in 1..12)
        val ids = mutableSetOf<String>()
        val chapters = List(levels.length()) { n ->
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
            RemoteLevel(id, name, items)
        }
        return RemoteSeries(source, book, chapters, raw)
    }
}
