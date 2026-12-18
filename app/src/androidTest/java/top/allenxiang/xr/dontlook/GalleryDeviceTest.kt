package top.allenxiang.xr.dontlook

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import android.content.Context
import android.content.ContextWrapper
import top.allenxiang.xr.dontlook.ui.lobby.LobbyViewModel
import top.allenxiang.xr.dontlook.ui.lobby.Page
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
            val remote = cache.inspect("https://example.org/album.json")
            val installed = cache.install(remote) { _, _ -> }
            assertEquals(20, installed.levels.single().photos.size)
            val cold = Workshop(root)
            assertEquals(installed, cold.installed().single())
            assertEquals(1080, library.image(installed.levels.single().photos.first()).width)
            assertTrue(runCatching { checkPicture(installed.levels.single().photos[0].localFile!!,
                remote.levels.single().items[0].copy(ratio = "16:9")) }.isFailure)
            cold.remove(installed.key)
            assertTrue(cold.installed().isEmpty())
        } finally { root.deleteRecursively() }
        Unit
    }

    // Only an explicitly supplied public address enables this integration test.
    @Test fun readPublicCatalogWhenRequested() {
        val address = InstrumentationRegistry.getArguments().getString("verifyGallery") ?: return
        val key = "series-" + UUID.randomUUID()
        val root = context.cacheDir.resolve(key)
        val sandbox = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int) = baseContext.getSharedPreferences(key, mode)
            override fun getNoBackupFilesDir() = root
        }
        try {
            runBlocking {
                val session = Session(Library(sandbox))
                val model = withContext(Dispatchers.Main) { LobbyViewModel(session) }
                suspend fun idle(m: LobbyViewModel) = withTimeout(300000) { m.state.first { !it.busy } }
                withContext(Dispatchers.Main) {
                    model.open(Page.WORKSHOP)
                    model.address(address)
                    model.inspect()
                }
                val preview = requireNotNull(idle(model).remote)
                assertEquals(6, preview.levels.size)
                assertEquals(180, preview.count)
                withContext(Dispatchers.Main) { model.download() }
                withTimeout(60000) { model.state.first { it.completed >= 3 || !it.busy } }
                withContext(Dispatchers.Main) { model.cancel() }
                assertTrue(idle(model).local.isEmpty())
                withContext(Dispatchers.Main) {
                    model.download()
                    model.open(Page.HOME)
                }
                val finished = idle(model)
                assertFalse(finished.message, finished.failed)
                val full = finished.local.single()
                assertEquals(180, full.count)
                assertNull(session.external)
                withContext(Dispatchers.Main) {
                    model.open(Page.SERIES)
                    model.useSeries(full)
                    assertEquals(Page.HOME, model.state.value.page)
                }
                for (chapter in full.levels) {
                    withContext(Dispatchers.Main) { model.chooseChapter(chapter.id) }
                    assertEquals(chapter, session.external)
                    assertEquals(30, session.photos().size)
                    assertEquals(20, photoDeck(session.photos()).distinctBy { it.asset }.size)
                    for (photo in session.photos()) {
                        val image = session.library.image(photo)
                        assertEquals(photo.frame.width / photo.frame.height, image.width.toFloat() / image.height, .005f)
                    }
                    Log.i("WorkshopQA", "Verified chapter " + chapter.id + " with 30 images")
                }
                val resumed = Session(Library(sandbox))
                val restored = withContext(Dispatchers.Main) { LobbyViewModel(resumed) }
                withTimeout(12000) { restored.state.first { it.local.isNotEmpty() && it.cover != null } }
                assertEquals(full, resumed.series)
                assertEquals("6", resumed.external?.id)
                assertEquals(Frame.WIDE, resumed.panel)
                withContext(Dispatchers.Main) {
                    restored.open(Page.BOARD)
                    assertEquals(Page.HOME, restored.state.value.page)
                    resumed.settle(Score("测试", 20, 80000, 932, false), End.CLEARED)
                    assertEquals(full.levels.last().name, resumed.result?.externalTitle)
                    restored.open(Page.HOME)
                    assertEquals(0, resumed.library.progress().count)
                    assertEquals(0, resumed.refresh)
                    restored.update(full)
                }
                assertFalse(idle(restored).failed)
                assertEquals("6", resumed.external?.id)
                withContext(Dispatchers.Main) { restored.remove(full) }
                assertTrue(idle(restored).local.isEmpty())
                assertNull(resumed.series)
                assertNull(resumed.library.lastSeries)
                assertEquals(Frame.AI, resumed.panel)
                Log.i("WorkshopQA", "Series import, cancellation, offline restore, update and removal passed")
            }
        } finally {
            context.deleteSharedPreferences(key)
            root.deleteRecursively()
        }
    }
}
