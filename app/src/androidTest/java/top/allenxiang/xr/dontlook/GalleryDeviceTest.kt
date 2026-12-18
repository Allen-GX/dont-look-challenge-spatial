package top.allenxiang.xr.dontlook

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import top.allenxiang.xr.dontlook.data.*
import top.allenxiang.xr.dontlook.domain.model.*
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class GalleryDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun downloadValidateRestartAndRemove() = runBlocking {
        val library = Library(context)
        val root = context.cacheDir.resolve("check-" + UUID.randomUUID())
        try {
            val entries = JSONArray()
            val files = library.photos(Level.ONE).associate { p ->
                val data = context.assets.open(p.asset).use { it.readBytes() }
                val zones = JSONArray().put(JSONArray().put(.5).put(.5).put(.10).put(.10))
                entries.put(JSONObject().put("path", p.asset).put("ratio", "3:4")
                    .put("sha256", sha256(data)).put("zones", zones))
                p.asset to data
            }
            val item = JSONObject().put("id", "series1").put("name", "测试关卡").put("photos", entries)
            val catalog = JSONObject().put("name", "测试相册").put("version", 1)
                .put("levels", JSONArray().put(item)).toString().toByteArray()
            val test = object : Fetcher {
                override suspend fun get(url: HttpUrl, max: Int): ByteArray =
                    if (url.encodedPath == "/album.json") catalog else files.getValue(url.encodedPath.removePrefix("/"))
            }
            val cache = Workshop(root, test)
            val remote = cache.inspect("https://example.org/album.json").single()
            val installed = cache.install(remote) { _, _ -> }
            assertEquals(20, installed.photos.size)
            val cold = Workshop(root)
            assertEquals(installed, cold.installed().single())
            assertEquals(1080, library.image(installed.photos.first()).width)
            assertTrue(runCatching { checkPicture(installed.photos[0].localFile!!,
                remote.items[0].copy(ratio = "16:9")) }.isFailure)
            cold.remove(installed.key)
            assertTrue(cold.installed().isEmpty())
        } finally { root.deleteRecursively() }
        Unit
    }

    // Explicit test option only. By default no network call is made.
    @Test fun readPublicCatalogWhenRequested() {
        val address = InstrumentationRegistry.getArguments().getString("verifyGallery") ?: return
        val root = context.cacheDir.resolve("public-" + UUID.randomUUID())
        try {
            runBlocking {
                val store = Workshop(root)
                val levels = store.inspect(address)
                assertEquals(6, levels.size)
                val library = Library(context)
                for (entry in levels) {
                    val local = store.install(entry) { _, _ -> }
                    assertEquals(30, local.photos.size)
                    for (photo in local.photos) {
                        val image = library.image(photo)
                        assertEquals(photo.frame.width / photo.frame.height, image.width.toFloat() / image.height, .005f)
                    }
                    Log.i("WorkshopQA", "Verified level " + entry.id + " with " + local.photos.size + " pictures")
                }
                val offline = Workshop(root).installed()
                assertEquals(180, offline.sumOf { it.photos.size })
                assertTrue(offline.all { photoDeck(it.photos).distinctBy { p -> p.asset }.size == 20 })
                offline.forEach { store.remove(it.key) }
                assertTrue(store.installed().isEmpty())
            }
        } finally { root.deleteRecursively() }
    }
}
