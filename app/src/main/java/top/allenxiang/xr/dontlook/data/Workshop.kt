package top.allenxiang.xr.dontlook.data

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

internal fun publicAddress(address: InetAddress): Boolean {
    if (address.isAnyLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress ||
        address.isSiteLocalAddress || address.isMulticastAddress) return false
    val bytes = address.address.map { it.toInt() and 255 }
    if (bytes.size == 16) {
        // Globally routable unicast only. Exclude 6to4, Teredo and documentation prefixes.
        return bytes[0] in 0x20..0x3f && !(bytes[0] == 0x20 && (bytes[1] == 2 ||
            (bytes[1] == 1 && (bytes[2] == 0 || bytes[2] == 13 && bytes[3] == 184))))
    }
    val (a, b, c) = bytes
    return a in 1..223 && !(a == 100 && b in 64..127) &&
        !(a == 192 && b == 0 && c in setOf(0, 2)) &&
        !(a == 198 && (b in 18..19 || b == 51 && c == 100)) &&
        !(a == 203 && b == 0 && c == 113)
}

internal interface Fetcher {
    suspend fun get(url: HttpUrl, max: Int): ByteArray
}

internal object PublicFetch : Fetcher {
    private val client by lazy {
        OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .dns(object : Dns {
                // Filter the actual connection candidates, without a separate DNS pre-check.
                override fun lookup(hostname: String): List<InetAddress> =
                    Dns.SYSTEM.lookup(hostname).filter(::publicAddress).ifEmpty { throw UnknownHostException() }
            })
            .followRedirects(false).followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS).readTimeout(18, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS).build()
    }

    override suspend fun get(url: HttpUrl, max: Int): ByteArray {
        try {
            return request(url, max)
        } catch (e: IOException) {
            if (e is javax.net.ssl.SSLException || e.message == "Size" ||
                e.message?.startsWith("HTTP 4") == true) throw e
            // One short retry per transient failure. Never retry a failed integrity check.
            delay(650)
            return request(url, max)
        }
    }

    private suspend fun request(url: HttpUrl, max: Int): ByteArray = suspendCancellableCoroutine { waiter ->
        require(url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty())
        val call = client.newCall(Request.Builder().url(url).header("Accept-Encoding", "identity").build())
        waiter.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (waiter.isActive) waiter.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val bytes = response.use { res ->
                        if (res.code != 200) throw IOException("HTTP " + res.code)
                        val body = res.body ?: throw IOException()
                        if (body.contentLength() > max) throw IOException("Size")
                        val data = ByteArrayOutputStream()
                        val input = body.byteStream()
                        val chunk = ByteArray(16 * 1024)
                        while (true) {
                            val count = input.read(chunk)
                            if (count < 0) break
                            if (!waiter.isActive || data.size() + count > max) throw IOException("Size")
                            data.write(chunk, 0, count)
                        }
                        data.toByteArray()
                    }
                    if (waiter.isActive) waiter.resume(bytes)
                } catch (e: Exception) {
                    if (waiter.isActive) waiter.resumeWithException(e)
                }
            }
        })
    }
}

internal fun checkPicture(file: File, item: Item) {
    val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, info)
    val format = if (item.path.endsWith(".png", true)) "image/png" else "image/jpeg"
    require(info.outMimeType == format && info.outWidth in 360..4608 && info.outHeight in 360..4608)
    require(info.outWidth.toLong() * info.outHeight <= 12_000_000)
    val aspect = item.frame.width / item.frame.height
    require(abs(info.outWidth.toFloat() / info.outHeight / aspect - 1) < .006f)
    // ImageDecoder observes EXIF orientation, just like the game. Reject animation and truncated files.
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, meta, _ ->
        require(!meta.isAnimated && meta.size.width == info.outWidth && meta.size.height == info.outHeight)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSampleSize(4)
    }.recycle()
}

internal class Workshop(
    private val root: File,
    private val fetcher: Fetcher = PublicFetch,
    private val verifyPicture: (File, Item) -> Unit = ::checkPicture
) {
    private val lock = Mutex()
    private val allowed = Regex("[a-f0-9]{64}")
    private fun folders() = root.listFiles().orEmpty().filter { it.isDirectory && allowed.matches(it.name) }
    private fun size(dir: File) = dir.listFiles().orEmpty().sumOf { it.length() }

    private fun recover() {
        check(root.isDirectory || root.mkdirs())
        root.listFiles().orEmpty().forEach { file ->
            val key = file.name.substringBefore('.')
            if (!allowed.matches(key)) return@forEach
            when (file.name) {
                "$key.partial" -> file.deleteRecursively()
                "$key.backup" -> if (root.resolve(key).exists()) file.deleteRecursively()
                    else check(file.renameTo(root.resolve(key)))
            }
        }
    }

    suspend fun installed(): List<LocalLevel> = withContext(Dispatchers.IO) {
        lock.withLock {
            recover()
            folders().sortedByDescending { it.lastModified() }.mapNotNull { folder ->
                runCatching {
                    val source = Source.from(folder.resolve("origin").readText())
                    val level = Catalog.parse(source, folder.resolve("level.json").readText()).single()
                    require(folder.name == level.key)
                    level.cached(folder)
                }.getOrNull()
            }
        }
    }

    suspend fun inspect(input: String): List<RemoteLevel> = withContext(Dispatchers.IO) {
        val src = Source.from(input)
        val bytes = fetcher.get(src.index, MAX_INDEX)
        Catalog.parse(src, bytes.decodeToString(throwOnInvalidSequence = true))
    }

    suspend fun remove(key: String) = withContext(Dispatchers.IO) {
        require(allowed.matches(key))
        lock.withLock {
            recover()
            check(root.resolve(key).deleteRecursively())
        }
    }

    suspend fun install(level: RemoteLevel, progress: (Int, Int) -> Unit): LocalLevel =
        withContext(Dispatchers.IO) {
            lock.withLock {
                recover()
                val live = root.resolve(level.key)
                val tmp = root.resolve(level.key + ".partial")
                val backup = root.resolve(level.key + ".backup")
                val others = folders().filter { it != live }
                check(others.size < MAX_STORED) { "Capacity" }
                val budget = minOf(MAX_LEVEL, MAX_STORAGE - others.sumOf { size(it) } - MAX_INDEX,
                    root.usableSpace - 32L * 1024 * 1024)
                check(budget > 0) { "Capacity" }
                check(tmp.mkdir())
                try {
                    val index = AtomicInteger()
                    val completed = AtomicInteger()
                    val total = AtomicLong()
                    progress(0, level.items.size)
                    coroutineScope {
                        repeat(3) {
                            launch {
                                while (true) {
                                    ensureActive()
                                    val item = level.items.getOrNull(index.getAndIncrement()) ?: break
                                    val old = live.resolve(item.sha)
                                    val reused = if (old.isFile && old.length() in 1..MAX_IMAGE.toLong())
                                        old.readBytes().takeIf { sha256(it) == item.sha } else null
                                    val bytes = reused ?: fetcher.get(requireNotNull(level.source.index.resolve(item.path)), MAX_IMAGE)
                                    require(bytes.size in 1..MAX_IMAGE && sha256(bytes) == item.sha)
                                    check(total.addAndGet(bytes.size.toLong()) <= budget) { "Capacity" }
                                    val file = tmp.resolve(item.sha)
                                    file.writeBytes(bytes)
                                    verifyPicture(file, item)
                                    progress(completed.incrementAndGet(), level.items.size)
                                }
                            }
                        }
                    }
                    tmp.resolve("level.json").writeText(level.json)
                    tmp.resolve("origin").writeText(level.source.input)
                    ensureActive()
                    if (live.exists()) check(live.renameTo(backup))
                    if (!tmp.renameTo(live)) {
                        if (backup.exists()) check(backup.renameTo(live))
                        error("Commit")
                    }
                    backup.deleteRecursively()
                    level.cached(live)
                } finally {
                    tmp.deleteRecursively()
                }
            }
        }
}
