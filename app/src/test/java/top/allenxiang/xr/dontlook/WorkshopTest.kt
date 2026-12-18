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
        assertEquals(source, Source.from("github/Allen-GX/dont-look-challenge-spatial"))
        assertEquals(source, Source.from("https://www.github.com/Allen-GX/dont-look-challenge-spatial/"))
        assertEquals(source, Source.from(source.index.toString()))
        assertEquals(source.key, Source.from("github/allen-gx/Dont-Look-Challenge-Spatial.git").key)
        assertEquals("github.com/Allen-GX/dont-look-challenge-spatial", source.input)
        assertEquals("https://raw.githubusercontent.com/Allen-GX/dont-look-challenge-spatial/main/dontlook.json",
            source.index.toString())
        assertEquals("https://demo.example.org/pack/a.json",
            Source.from("https://demo.example.org/pack/a.json").index.toString())
        for (input in listOf("", "http://a.test/file.json", "https://u:p@b.test/a.json",
            "https://a.test/a/../b.json", "https://a.test/%2e%2e/a.json", "https://demo.test:80/a.json",
            "https://a.test/a.json?t=key", "https://a.test/a.json#frag", "file:///data/internal",
            "https://127.0.0.1/level.json", "https://127.1/level.json", "https://100.100.100.200/test.json",
            "https://192.168.1.1/test.json", "github.com/owner/repo/tree/main", "owner/.", "/repo", "a/..", "a/b/c", "a/\\b", "github/foo/repo/extra", "github.com/repo",
            "github/user/..", "github.com/@foo/repo", "demo.example.org/../a", "user:pass@demo.org/test",
            "example.com//dir", "demo.test:8443/dir", "example.com/?a=secret", "127.1/series", "0.0.0.0"))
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
        val levels = Catalog.parse(source, raw).levels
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
        val waiting = CompletableDeferred<Unit>()
        val bytes = AtomicInteger()
        override suspend fun get(url: HttpUrl, max: Int): ByteArray {
            assertEquals("raw.githubusercontent.com", url.host)
            val relative = url.encodedPath.substringAfter("/main/")
            if (stuck) {
                waiting.complete(Unit)
                awaitCancellation()
            }
            val file = root.resolve(relative)
            require(file.canonicalFile.toPath().startsWith(root.toPath()))
            val data = if (bad) byteArrayOf(11, 22) else file.readBytes()
            bytes.addAndGet(data.size)
            return data
        }
    }

    @Test fun selfHostedSeriesUsesTheSameDirectoryConvention() = runBlocking {
        val page = Source.from("demo.example.org/collections/spring")
        val full = "https://demo.example.org/collections/spring/dontlook.json"
        for (name in listOf(full, "https://Demo.Example.org:443/collections/spring/", page.input + "/"))
            assertEquals(page, Source.from(name))
        assertEquals(full, page.index.toString())
        assertEquals("https://demo.example.org/dontlook.json", Source.from("demo.example.org").index.toString())
        assertEquals("https://demo.example.org/p.json", Source.from("demo.example.org/p.json").index.toString())
        val nested = Source.from("demo.example.org/summer.json/dontlook.json")
        assertEquals(nested, Source.from(nested.input))
        assertNotEquals(page.key, Source.from("demo.example.org/collections/Spring").key)
        assertNotEquals(page.key, Source.from("demo.example.org/collections/night").key)
        val photo = "https://demo.example.org/collections/spring/images/01.jpg"
        assertEquals(photo, page.index.resolve("images/01.jpg").toString())
        val fake = object : Fetcher {
            override suspend fun get(url: HttpUrl, max: Int): ByteArray {
                assertEquals(full, url.toString())
                return raw.toByteArray()
            }
        }
        val parsed = Workshop(root, fake).inspect(page.input)
        assertEquals(6, parsed.levels.size)
        assertEquals(180, parsed.count)
    }

    private fun inCache(block: suspend (File, LocalFetch, Workshop) -> Unit) = runBlocking {
        val folder = Files.createTempDirectory("dontlook-series").toFile()
        try {
            val web = LocalFetch(root)
            block(folder, web, Workshop(folder, web) { _, _ -> })
        } finally { folder.deleteRecursively() }
    }

    @Test fun oneImportOneSelectionOneDeleteForSixChapters() = inCache { folder, web, cache ->
        val series = cache.inspect(source.input)
        assertEquals(raw.toByteArray().size, web.bytes.get())
        assertEquals(6, series.levels.size)
        assertEquals(180, series.count)
        val count = AtomicInteger()
        val whole = cache.install(series) { n, total ->
            assertEquals(180, total)
            count.updateAndGet { maxOf(it, n) }
        }
        assertEquals(180, count.get())
        assertEquals(1, cache.installed().size)
        assertEquals(whole, cache.installed().single())
        assertEquals(series.levels.map { it.id }, whole.levels.map { it.id })
        for (stored in whole.levels) {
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
        cache.install(series) { _, _ -> }
        assertEquals(before, web.bytes.get())
        val reloaded = Workshop(folder, web) { _, _ -> }.installed().single()
        assertEquals(180, reloaded.count)
        cache.remove(series.key)
        assertTrue(cache.installed().isEmpty())
        assertTrue(folder.list()!!.isEmpty())
    }

    @Test fun failedOrCancelledLastChapterNeverReplacesEarlierChapters() = inCache { folder, web, cache ->
        val series = cache.inspect(source.input)
        val previous = cache.install(series) { _, _ -> }
        val changed = JSONObject(raw).put("name", "更新版")
        val levels = changed.getJSONArray("levels")
        levels.getJSONObject(0).put("name", "全新第一关")
        val last = levels.getJSONObject(5).getJSONArray("photos").getJSONObject(29)
        last.put("sha256", "0".repeat(64))
        val update = Catalog.parse(source, changed.toString())
        val done = AtomicInteger()
        assertTrue(runCatching { cache.install(update) { n, _ -> done.updateAndGet { maxOf(it,n) } } }.isFailure)
        assertTrue(done.get() >= 150)
        assertEquals(previous, cache.installed().single())
        web.stuck = true
        coroutineScope {
            val job = launch { cache.install(update) { _, _ -> } }
            withTimeout(10000) { web.waiting.await() }
            job.cancelAndJoin()
        }
        assertEquals(previous, cache.installed().single())
        assertEquals(listOf(series.key), folder.list()!!.toList())
        assertTrue(folder.resolve(series.key).renameTo(folder.resolve(series.key + ".backup")))
        assertTrue(folder.resolve(series.key + ".partial").mkdir())
        assertEquals(previous, cache.installed().single())
        assertEquals(listOf(series.key), folder.list()!!.toList())
    }

    @Test fun firstFailedSeriesLeavesNoSelectableParts() = inCache { folder, web, cache ->
        val series = cache.inspect(source.input)
        web.bad = true
        assertTrue(runCatching { cache.install(series) { _, _ -> } }.isFailure)
        assertTrue(folder.list()!!.isEmpty())
        assertTrue(cache.installed().isEmpty())
    }

    private fun legacy(folder: File, series: RemoteSeries, number: Int) {
        val level = series.levels[number]
        val old = folder.resolve(sha256((series.source.index.toString() + "#" + level.id).toByteArray()))
        assertTrue(old.mkdir())
        old.resolve("origin").writeText("Allen-GX/dont-look-challenge-spatial")
        val json = JSONObject(series.json)
        val value = json.getJSONArray("levels").getJSONObject(number)
        json.put("levels", org.json.JSONArray().put(value))
        old.resolve("level.json").writeText(json.toString())
        level.items.forEach { root.resolve(it.path).copyTo(old.resolve(it.sha)) }
    }

    @Test fun previouslyDownloadedChaptersGroupOfflineAndSyncWithoutDuplicates() = inCache { folder, web, cache ->
        val series = cache.inspect("github/Allen-GX/dont-look-challenge-spatial")
        legacy(folder, series, 4)
        legacy(folder, series, 0)
        val prior = cache.installed().single()
        assertTrue(prior.legacy)
        assertEquals(listOf("1", "5"), prior.levels.map { it.id })
        web.bad = true
        assertTrue(runCatching { cache.install(series) { _, _ -> } }.isFailure)
        assertEquals(prior, cache.installed().single())
        web.bad = false
        web.bytes.set(0)
        val complete = cache.install(series) { _, _ -> }
        assertEquals(complete, cache.installed().single())
        assertFalse(complete.legacy)
        assertEquals(180, complete.count)
        val needed = series.levels.filterNot { it.id in listOf("1", "5") }
            .flatMap { it.items }.sumOf { root.resolve(it.path).length() }
        assertEquals(needed, web.bytes.get().toLong())
        assertEquals(listOf(series.key), folder.list()!!.toList())
        cache.remove(complete.key)
        assertTrue(folder.list()!!.isEmpty())
    }

    @Test fun offlineSeriesRemainSeparateEvenWithSameTitles() = inCache { folder, _, cache ->
        val small = JSONObject(raw)
        val chapters = small.getJSONArray("levels")
        small.put("levels", org.json.JSONArray().put(chapters.getJSONObject(0)))
        val first = Catalog.parse(source, small.toString())
        val second = Catalog.parse(Source.from("github/different/repo"), small.toString())
        cache.install(first) { _, _ -> }
        val other = cache.install(second) { _, _ -> }
        assertEquals(2, cache.installed().size)
        cache.remove(first.key)
        assertEquals(listOf(other), cache.installed())
        assertTrue(folder.resolve(second.key).isDirectory)
    }
}
