package top.allenxiang.xr.dontlook

import top.allenxiang.xr.dontlook.domain.model.*
import top.allenxiang.xr.dontlook.data.*

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RenderNode
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.ImageReader
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import top.allenxiang.xr.dontlook.platform.LaunchActivity

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    @Test fun lobbyStarts() {
        ActivityScenario.launch(LaunchActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertFalse(activity.isFinishing)
                assertFalse(activity.isDestroyed)
            }
        }
    }

    @Test fun decodeCollection() {
        val lib = Library(InstrumentationRegistry.getInstrumentation().targetContext)
        assertEquals(40, Level.entries.flatMap(lib::photos).size)
        for (photo in Level.entries.flatMap(lib::photos)) {
            val image = lib.image(photo)
            assertEquals(photo.asset, photo.frame.width / photo.frame.height, image.width.toFloat() / image.height, .005f)
            assertTrue(photo.asset, maxOf(image.width, image.height) <= 1920)
        }
    }

    @Test fun startupLoadsTwoCoversAndNoLegacyAssets() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val lib = Library(ctx)
        assertEquals(40, ctx.assets.list("portraits")!!.size)
        assertTrue(ctx.assets.list("collection")!!.isEmpty())
        assertTrue(ctx.assets.list("photos")!!.isEmpty())
        Level.entries.forEach {
            val image = lib.image(lib.photos(it).first())
            assertEquals(1080, image.width)
            assertEquals(1440, image.height)
        }
    }

    @Test fun audioResourcesDecodeOnDevice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for ((resource, expected) in listOf(R.raw.pulse to 40000, R.raw.chime to 780,
            R.raw.heart_loss to 210, R.raw.victory to 1650, R.raw.defeat to 1360)) {
            val player = requireNotNull(android.media.MediaPlayer.create(context, resource))
            try {
                assertEquals(expected.toDouble(), player.duration.toDouble(), 40.0)
            } finally {
                player.release()
            }
        }
    }

    private fun isolatedSession(block: (Session) -> Unit) {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val key = "test-" + java.util.UUID.randomUUID()
        val wrapper = object : android.content.ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(key, mode)
        }
        try { block(Session(Library(wrapper))) }
        finally { base.deleteSharedPreferences(key) }
    }

    @Test fun guestExitAndDefeatDoNotWriteScores() = isolatedSession { s ->
        assertTrue(s.library.nickname.matches(Regex("用户_[A-Z0-9]{5}")))
        val a = Score(s.library.nickname, 4, 16000, 10000, false)
        s.settle(a, End.EXIT)
        assertNull(s.result)
        assertNull(s.cue)
        assertTrue(s.library.progress().best.isEmpty())
        s.settle(a, End.FAILED)
        assertEquals(End.FAILED, s.cue)
        assertEquals(a, s.result?.score)
        assertEquals(0, s.library.progress().count)
        assertEquals(Level.ONE, s.level)
        assertNull(s.notice)
    }

    @Test fun namesAccountsAndModesStaySeparate() = isolatedSession { s ->
        val lib = s.library
        val guest = lib.nickname
        val score = Score(guest, 20, 80000, 3401, false)
        assertTrue(lib.save(Level.ONE, score, End.CLEARED))
        assertFalse(lib.save(Level.ONE, score.copy(penalty = 3600), End.CLEARED))
        assertFalse(lib.save(Level.ONE, score.copy(endless = true, penalty = 1), End.CLEARED))
        assertTrue(lib.save(Level.ONE, score.copy(penalty = 2043), End.CLEARED))
        assertEquals(2043L, lib.progress().best[Level.ONE])
        lib.nickname = "玩家乙"
        assertEquals(0, lib.progress().count)
        assertFalse(Level.ONE in lib.progress().best)
        lib.nickname = guest
        assertEquals(1, lib.progress().count)
        lib.useAccount("test-id", guest)
        assertEquals(0, lib.progress().count)
        lib.useAccount(null, null)
        assertEquals(guest, lib.nickname)
        assertEquals(1, lib.progress().count)
    }

    @Test fun offlinePlayNeverWritesToPpsOrBuiltInProgress() = isolatedSession { s ->
        s.account = Account("local-test", "访客", "")
        val ext = LocalLevel("1", "街拍", Frame.AI, s.photos())
        s.useSeries(LocalSeries("abc", "example/demo", "图库", listOf(ext)))
        assertTrue(s.canStart)
        assertFalse(s.canPlayEndless)
        s.settle(Score("访客", 20, 80000, 1341, false), End.CLEARED)
        assertEquals("街拍", s.result?.externalTitle)
        assertEquals(0, s.library.progress().count)
        assertEquals(0, s.refresh)
        assertNull(s.notice)
        s.result = null
        s.choose(Level.TWO)
        assertFalse(s.canStart)
    }

    @Test fun chooseSeriesFirstThenAllItsChaptersFromTheLobby() = isolatedSession { s ->
        val entries = List(6) { i -> LocalLevel((i+1).toString(), "第 ${i+1} 关", Frame.AI,
            s.photos().drop(i) + s.photos().take(i)) }
        val firstCover = s.photos().first()
        val pack = LocalSeries("pack", "example.com/walk", "城市漫步", entries)
        s.useSeries(pack)
        assertEquals(6, s.series?.levels?.size)
        assertEquals("1", s.external?.id)
        for (chapter in entries) {
            s.chooseChapter(chapter.id)
            assertEquals(chapter.photos.first(), s.photos().first())
            assertEquals(chapter.panel, s.panel)
            assertTrue(s.canStart)
        }
        s.chooseChapter("nonexistent")
        assertEquals("6", s.external?.id)
        s.editingKey = pack.key
        assertFalse(s.canStart)
        s.editingKey = null
        s.choose(Level.ONE)
        assertNull(s.series)
        assertNull(s.library.lastSeries)
        assertEquals(firstCover, s.photos().first())
        s.useSeries(pack)
        assertEquals("6", s.external?.id)
        s.useSeries(pack.copy(levels = entries.reversed()))
        assertEquals("6", s.external?.id)
        s.useSeries(pack.copy(levels = entries.take(3)))
        assertEquals("1", s.external?.id)
        s.settle(Score("访客", 20, 80000, 17, false), End.CLEARED)
        s.useSeries(null)
        assertNotNull(s.series)
        assertEquals(0, s.library.progress().count)
    }

    @Test fun clearUnlocksAndSelectsSecondWithoutRewritingFirst() = isolatedSession { s ->
        assertEquals(Level.ONE, s.level)
        val score = Score("访客", 20, 80000, 4201, false)
        s.settle(score, End.CLEARED)
        assertEquals(Level.ONE, s.result?.level)
        assertEquals(listOf(Level.TWO), s.result?.opened)
        assertEquals("已解锁下一关", s.notice)
        assertEquals(Level.TWO, s.level)
        assertTrue(s.canStart)
        s.settle(score.copy(penalty = 46), End.CLEARED)
        assertEquals(2, s.library.progress().count)
        assertEquals(4201L, s.library.progress().best[Level.ONE])
        assertTrue(s.canPlayEndless)
        assertEquals("全部关卡已通关", s.notice)
    }

    @Test fun doubleRadiusSpillsBeyondTheWindow() {
        val layout = WindowLayout(1f, 1f, .1f, 1f)
        assertTrue(layout.outside(listOf(Spot(.45f, 0f))))
        assertTrue(layout.outside(listOf(Spot(0f, -.35f))))
        assertFalse(layout.outside(listOf(Spot(.4f, .48f))))
    }

    @Test fun outsideTrailAndDragCannotScore() {
        val table = Table(Frame.PORTRAIT)
        val photo = Photo("test", Frame.PORTRAIT, listOf(Zone(.5f, .5f, .25f, .25f)))
        table.game = Game(List(ROUNDS) { photo }, false)
        fun feed(time: Long, point: Spot) {
            table.gaze = point
            table.gazeTime = time
            table.update(time)
        }
        val center = Spot(0f, 0f)
        feed(100, center)
        feed(120, center)
        feed(140, Spot(.38f, 0f))
        assertNotNull(table.trailFrame)
        assertEquals(20L, table.valid)
        assertEquals(20L, table.penalty)
        assertFalse(table.red)
        table.dragging = true
        feed(160, center)
        feed(180, center)
        assertNull(table.trailFrame)
        assertEquals(20L, table.valid)
        assertEquals(20L, table.penalty)
    }

    @Test fun missingSamplesFadeWithoutAddingPenalty() {
        val table = Table(Frame.PORTRAIT)
        val photo = Photo("test", Frame.PORTRAIT, listOf(Zone(.5f, .5f, .25f, .25f)))
        table.game = Game(List(ROUNDS) { photo }, false)
        table.gaze = Spot(0f, 0f)
        table.gazeTime = 500
        table.update(500)
        table.gazeTime = 520
        table.update(520)
        assertTrue(table.red)
        table.gaze = null
        table.update(540)
        assertFalse(table.red)
        assertNotNull(table.trailFrame)
        table.update(700)
        assertTrue(table.trailOpacity in .1f.. .9f)
        table.update(751)
        assertNull(table.trailFrame)
        assertEquals(20L, table.penalty)
        assertEquals(20L, table.valid)
    }

    @Test fun transparentCursorHasWhiteRimAndClearCenter() {
        val drop = Watermark()
        fun render(canvas: Canvas) {
            // Close but noncoincident centres formerly produced two different semicircles.
            drop.draw(canvas, 512f, List(5) { Spot(.0012f * it, .0002f * it) })
        }
        fun check(target: Bitmap) {
            assertEquals(0, target.getPixel(0, 0))
            assertTrue(android.graphics.Color.alpha(target.getPixel(256, 256)) < 18)
            for (angle in 0 until 360 step 5) {
                val theta = Math.toRadians(angle.toDouble())
                fun alpha(radius: Int): Int {
                    val x = (256 + radius * kotlin.math.cos(theta)).toInt()
                    val y = (256 + radius * kotlin.math.sin(theta)).toInt()
                    return android.graphics.Color.alpha(target.getPixel(x, y))
                }
                assertTrue("rim missing at $angle", (70..74).maxOf(::alpha) > 105)
                assertTrue("second rim at $angle", (1..65).maxOf(::alpha) < 70)
            }
            assertTrue((326..330).any { android.graphics.Color.red(target.getPixel(it, 256)) > 190 })
            assertTrue((310..350).count { android.graphics.Color.alpha(target.getPixel(it, 256)) > 128 } in 1..4)
        }
        val target = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        render(Canvas(target))
        check(target)
        val node = RenderNode("glass").apply { setPosition(0, 0, 512, 512) }
        render(node.beginRecording())
        node.endRecording()
        val usage = HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT
        ImageReader.newInstance(512, 512, PixelFormat.RGBA_8888, 2, usage).use { reader ->
            val renderer = HardwareRenderer()
            try {
                renderer.setOpaque(false)
                renderer.setSurface(reader.surface)
                renderer.setContentRoot(node)
                renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
                reader.acquireLatestImage().use { frame ->
                    requireNotNull(frame.hardwareBuffer).use { buffer ->
                        val rendered = requireNotNull(Bitmap.wrapHardwareBuffer(buffer, null))
                        check(rendered.copy(Bitmap.Config.ARGB_8888, false))
                    }
                }
            } finally {
                renderer.destroy()
            }
        }
    }
}
