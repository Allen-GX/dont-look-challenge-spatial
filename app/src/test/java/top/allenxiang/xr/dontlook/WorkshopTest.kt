package top.allenxiang.xr.dontlook

import kotlinx.coroutines.*
import okhttp3.HttpUrl
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import top.allenxiang.xr.dontlook.data.*
import top.allenxiang.xr.dontlook.domain.model.*
import java.io.File
import java.net.InetAddress
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

class WorkshopTest {
    private val root = File("..").canonicalFile
    private val source = Source.from("Allen-GX/dont-look-challenge-spatial")
    private val raw = root.resolve("dontlook.json").readText()
    private fun bad(block: () -> Unit) {
        try { block(); fail("accepted invalid data") } catch (_: Exception) {}
    }

    @Test fun urlNormalizationAndUntrustedInput() {
        assertEquals(source, Source.from(" https://github.com/Allen-GX/dont-look-challenge-spatial.git/ "))
        assertEquals(source, Source.from("github.com/Allen-GX/dont-look-challenge-spatial"))
        assertEquals("https://raw.githubusercontent.com/Allen-GX/dont-look-challenge-spatial/main/dontlook.json",
            source.index.toString())
        assertEquals("https://demo.example.org/pack/a.json",
            Source.from("https://demo.example.org/pack/a.json").index.toString())
        for (input in listOf("", "http://a.test/file.json", "https://u:p@b.test/a.json",
            "https://a.test/a/../b.json", "https://a.test/%2e%2e/a.json", "https://demo.test:80/a.json",
            "https://a.test/a.json?t=key", "https://a.test/a.json#frag", "file:///data/internal",
            "https://127.0.0.1/level.json", "https://127.1/level.json", "https://100.100.100.200/test.json",
            "https://192.168.1.1/test.json", "github.com/owner/repo/tree/main", "owner/.", "/repo", "a/..", "a/b/c", "a/\\b"))
            bad { Source.from(input) }
    }

    @Test fun actualConnectionCandidatesExcludePrivateHosts() {
        for (ip in listOf("0.0.0.0", "127.1.2.3", "10.12.34.56", "192.168.88.1",
            "100.100.100.200", "169.254.169.254", "172.27.32.1", "224.0.1.7", "::1",
            "fe80::1", "fc00::1", "fd00::1", "::ffff:10.0.0.2", "2001:db8::1", "2002:0a00::"))
            assertFalse(ip, publicAddress(InetAddress.getByName(ip)))
        assertTrue(publicAddress(InetAddress.getByName("8.8.8.8")))
        assertTrue(publicAddress(InetAddress.getByName("2606:4700:4700::1111")))
    }

    @Test fun publishedIndexMatchesExactlyTheSelectedOriginals() {
        val levels = Catalog.parse(source, raw)
        assertEquals(6, levels.size)
        val items = levels.flatMap { it.items }
        assertEquals(180, items.size)
        assertEquals(180, items.distinctBy { it.sha }.size)
        val credits = root.resolve("workshop/credits.tsv").readLines().drop(1).associate {
            val fields = it.split('\t')
            "workshop/" + fields.first() to fields.last()
        }
        assertEquals(credits.keys, items.map { it.path }.toSet())
        for (item in items) {
            assertEquals(item.sha, sha256(root.resolve(item.path).readBytes()))
            assertEquals(item.sha, credits[item.path])
            assertTrue(item.zones.all { it.valid() })
        }
        assertEquals(Frame.WIDE, levels.last().panel)
        assertTrue(levels.dropLast(1).all { it.panel == Frame.PORTRAIT })
        assertTrue(levels.last().items.any { it.frame == Frame.PORTRAIT })
    }

    @Test fun manifestRejectsUnsafePathsLimitsAndDuplicates() {
        fun changed(block: (JSONObject) -> Unit) {
            val obj = JSONObject(raw)
            block(obj)
            bad { Catalog.parse(source, obj.toString()) }
        }
        changed { it.put("version", 2) }
        changed { it.put("name", "\u202ecopy") }
        changed { it.getJSONArray("levels").getJSONObject(1).put("id", "1") }
        changed { it.getJSONArray("levels").getJSONObject(0).put("id", "../../etc") }
        changed { it.getJSONArray("levels").getJSONObject(0).put("photos", org.json.JSONArray()) }
        for (path in listOf("../../a.jpg", "./a.jpg", "a.jpg%0a", "/a.png", "a.apk",
            "nested/a.jpg?q=1", "https://external.com/img.jpg", "http://127.0.0.1/x.png", "ok\\evil.jpg")) {
            changed { it.getJSONArray("levels").getJSONObject(0).getJSONArray("photos").getJSONObject(0).put("path", path) }
        }
        changed {
            val entries = it.getJSONArray("levels").getJSONObject(0).getJSONArray("photos")
            entries.put(entries.getJSONObject(0))
        }
        changed { it.getJSONArray("levels").getJSONObject(0).getJSONArray("photos").getJSONObject(0).put("sha256","abc") }
        changed { it.getJSONArray("levels").getJSONObject(0).getJSONArray("photos").getJSONObject(0)
            .getJSONArray("zones").getJSONArray(0).put(0,-1) }
        bad { Catalog.parse(source, "[".repeat(128) + "]".repeat(128)) }
        bad { Catalog.parse(source, raw + " ".repeat(MAX_INDEX)) }
    }

    private class LocalFetch(val root: File) : Fetcher {
        var bad = false
        var stuck = false
        var bytes = AtomicInteger()
        override suspend fun get(url: HttpUrl, max: Int): ByteArray {
            assertEquals("raw.githubusercontent.com", url.host)
            val relative = url.encodedPath.substringAfter("/main/")
            if (stuck) awaitCancellation()
            val file = root.resolve(relative)
            require(file.canonicalFile.toPath().startsWith(root.toPath()))
            val data = if (bad) byteArrayOf(11, 22) else file.readBytes()
            bytes.addAndGet(data.size)
            return data
        }
    }

    @Test fun allSixImportOfflinePlayUpdateAndDelete() = runBlocking {
        val folder = Files.createTempDirectory("dontlook-test").toFile()
        try {
            val web = LocalFetch(root)
            val cache = Workshop(folder, web) { _, _ -> }
            val levels = cache.inspect(source.input)
            assertEquals(raw.toByteArray().size, web.bytes.get())
            val first = levels.first()
            for (level in levels) {
                val count = AtomicInteger()
                val stored = cache.install(level) { n, _ -> count.updateAndGet { maxOf(it, n) } }
                assertEquals(level.items.size, count.get())
                assertTrue(stored.photos.all { it.localFile?.isFile == true })
                val deck = photoDeck(stored.photos, Random(0))
                assertEquals(ROUNDS, deck.distinctBy { it.asset }.size)
                if (stored.panel == Frame.WIDE) {
                    assertEquals(17, deck.count { it.frame == Frame.WIDE })
                    assertEquals(3, deck.count { it.frame == Frame.INSET })
                }
            }
            val before = web.bytes.get()
            web.bad = true
            cache.install(first) { _, _ -> }
            assertEquals(before, web.bytes.get())
            val reloaded = Workshop(folder, web) { _, _ -> }.installed()
            assertEquals(6, reloaded.size)
            assertEquals(180, reloaded.sumOf { it.photos.size })
            cache.remove(first.key)
            assertEquals(5, cache.installed().size)
            assertFalse(folder.resolve(first.key).exists())
        } finally { folder.deleteRecursively() }
        Unit
    }

    @Test fun failedAndCancelledRefreshLeavePriorVersionIntact() = runBlocking {
        val folder = Files.createTempDirectory("dontlook-atomic").toFile()
        try {
            val web = LocalFetch(root)
            val cache = Workshop(folder, web) { _, _ -> }
            val level = cache.inspect(source.input).first()
            val saved = cache.install(level) { _, _ -> }
            val updated = level.copy(items = level.items.reversed().map { it.copy(sha = "0".repeat(64)) })
            web.bad = true
            assertTrue(runCatching { cache.install(updated) { _, _ -> } }.isFailure)
            web.stuck = true
            val job = launch { cache.install(updated) { _, _ -> } }
            delay(60)
            job.cancelAndJoin()
            assertEquals(saved, cache.installed().single())
            assertEquals(listOf(level.key), folder.list()!!.toList())
            assertTrue(folder.resolve(level.key).renameTo(folder.resolve(level.key + ".backup")))
            assertEquals(saved, cache.installed().single())
        } finally { folder.deleteRecursively() }
        Unit
    }
}
