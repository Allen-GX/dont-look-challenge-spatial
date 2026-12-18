package top.allenxiang.xr.dontlook

import top.allenxiang.xr.dontlook.domain.model.*

import java.io.File
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class GameTest {
    @Test fun twoBuiltInsEachUse20UniquePortraits() {
        assertEquals(listOf("01", "02"), Level.entries.map { it.label })
        assertEquals(40, groups.values.flatten().map { it.asset }.toSet().size)
        assertFalse(root.resolve("photos").exists())
        assertFalse(root.resolve("collection").exists())
        assertFalse(root.resolve("gallery.csv").exists())
        for (level in Level.entries) {
            val pool = groups.getValue(level)
            assertEquals(20, pool.size)
            assertTrue(pool.all { it.frame == Frame.AI && root.resolve(it.asset).isFile && it.zones.all(Zone::valid) })
            repeat(25) { seed ->
                assertEquals(pool.toSet(), photoDeck(pool, Random(seed)).toSet())
            }
            assertNotEquals(photoDeck(pool, Random(1)), photoDeck(pool, Random(2)))
        }
    }

    private val photos = List(ROUNDS) { Photo("test$it", Frame.PORTRAIT, listOf(Zone(.5f, .5f, .3f, .16f))) }
    private val safe = Spot(.5f, .17f)
    private val foul = Spot(.5f, .5f)
    private val game = Game(photos, false)
    private var t = 0L
    private fun play(ms: Long, point: Spot?, run: Game = game) {
        for (i in 0L..ms step 20) run.tick(t + i, point)
        t += ms
    }

    @Test fun photoBoundsAndLostInput() {
        play(1000, safe)
        play(5000, Spot(1.01f, .5f))
        play(1000, null)
        t += 60000
        play(500, safe)
        assertEquals(1500L, game.elapsed)
        assertEquals(0L, game.penalty)
        t += 500
        play(100, safe)
        assertEquals(1600L, game.elapsed)
    }

    @Test fun radiusCountsEdgeAndCornersRespectPhysicalUnits() {
        assertEquals(.056f, RADIUS, .000001f)
        val z = Zone(.5f, .5f, .3f, .16f)
        for (frame in Frame.entries) {
            assertTrue(z.touches(Spot(.65f + (RADIUS - .001f) / frame.width, .5f), frame))
            assertFalse(z.touches(Spot(.65f + (RADIUS + .001f) / frame.width, .5f), frame))
            assertTrue(z.touches(Spot(.5f, .58f + .055f / frame.height), frame))
            assertFalse(z.touches(Spot(.81f, .71f), frame))
        }
    }

    @Test fun fourSecondsProgressAndTenSecondsPenaltyAreIndependent() {
        play(3980, foul)
        assertEquals(0, game.passed)
        play(20, foul)
        assertEquals(1, game.passed)
        assertEquals(0L, game.elapsed)
        assertNull(game.pointer)
        play(4000, foul)
        play(1980, foul)
        assertNull(game.end)
        play(40, foul)
        assertEquals(End.FAILED, game.end)
        assertEquals(10000L, game.penalty)
        assertEquals(2, game.passed)
    }

    @Test fun lossWinsTie() {
        play(2000, safe)
        play(2000, foul)
        repeat(2) { play(4000, foul) }
        assertEquals(End.FAILED, game.end)
        assertEquals(2, game.passed)
        assertEquals(12000L, game.score("x").valid)
    }

    @Test fun eachFullSecondCostsOneHeart() {
        for (i in 0..9) {
            assertEquals(10-i, heartsLeft(1000L*i + 999))
            assertEquals(9-i, heartsLeft(1000L*i + 1000))
        }
        assertEquals(0, heartsLeft(80000))
    }

    @Test fun feedbackFiresOncePerHeartIncludingTheLast() {
        var count = 0
        var penalty = 0L
        while (penalty < 13500) {
            if (lostHeart(penalty, penalty + 17)) count++
            penalty += 17
        }
        assertEquals(10, count)
        assertTrue(lostHeart(9998, 10000))
        assertFalse(lostHeart(10000, 11000))
        assertFalse(lostHeart(1080, 0))
        assertFalse(lostHeart(1000, 1000))
    }

    @Test fun all20AndUnlimited() {
        val funMode = Game(photos, true)
        repeat(20) {
            play(4000, safe)
            play(4000, foul, funMode)
        }
        for (g in listOf(game, funMode)) {
            assertEquals(End.CLEARED, g.end)
            assertEquals(20, g.passed)
            assertEquals(80000L, g.score("x").valid)
        }
        assertEquals(80000L, funMode.penalty)
    }

    @Test fun tailLagsThenSettlesAndClearsOnSignalLoss() {
        val trail = GazeTrail()
        trail.advance(10, Spot(0f, 0f))
        val end = Spot(.21f, 0f)
        trail.advance(25, end)
        assertTrue(trail.points.first().x > trail.points.last().x)
        assertTrue(trail.points.first().x < end.x)
        repeat(45) { trail.advance(40L + it * 15, end) }
        assertTrue(trail.points.all { kotlin.math.abs(it.x - end.x) < .001f })
        trail.advance(2000, safe)
        assertTrue(trail.points.all { it == safe })
        trail.clear()
        assertTrue(trail.points.all { it == Spot(0f, 0f) })
    }

    @Test fun fixationJitterIsDampedAndTailChangesOnlyAfterItsSamplePeriod() {
        val trail = GazeTrail()
        val origin = Spot(0f, 0f)
        trail.advance(0, origin)
        repeat(20) { i ->
            trail.advance((i + 1) * 10L, Spot(if (i % 2 == 0) .003f else -.003f, 0f))
            assertTrue(kotlin.math.abs(trail.points[0].x) < .0007f)
        }
        trail.clear()
        trail.advance(0, origin)
        trail.advance(35, Spot(.038f, .01f))
        assertEquals(origin, trail.points[1])
        trail.advance(65, Spot(.038f, .01f))
        assertTrue(trail.points[1].x > 0f)
        repeat(30) {
            trail.advance(75L + it * 10, Spot(.16f, .04f))
            trail.points.forEach { p ->
                assertTrue(kotlin.math.hypot(p.x - trail.points[0].x, p.y - trail.points[0].y) < .141f)
            }
        }
    }

    @Test fun cursorCanLeaveWindowWithoutScoring() {
        val point = Spot(.20f, .04f)
        assertTrue(Frame.WIDE.project(point).inFrame())
        assertFalse(Frame.INSET.project(point).inFrame())
        play(1000, foul)
        play(5000, Frame.PORTRAIT.project(Spot(.30f, 0f)))
        assertEquals(1000L, game.elapsed)
        assertEquals(1000L, game.penalty)
    }

    @Test fun onlyFirstIsOpenUntilStandardClear() {
        assertTrue(Level.ONE.available(Progress()))
        assertFalse(Level.TWO.available(Progress()))
        assertTrue(Level.TWO.available(Progress(mapOf(Level.ONE to 9999L))))
    }

    @Test fun lostEyePausesBothClocks() {
        play(2500, foul)
        play(10000, null)
        assertNull(game.pointer)
        assertFalse(game.red)
        play(300, foul)
        assertEquals(2800L, game.elapsed)
        assertEquals(2800L, game.penalty)
    }

    @Test fun levelCountAlwaysWinsAndRepeatsOnlyImproveTheBest() {
        var all = Progress()
        for (level in Level.entries) {
            val prev = all
            all = all.improved(level, 9999)
            if (prev.count > 0) assertTrue(all.key < prev.best.keys.fold(Progress()) { p, l -> p.improved(l, 0) }.key)
            assertEquals(all, all.improved(level, 9999))
            assertEquals(all.count, all.improved(level, 2222).count)
            assertTrue(all.improved(level, 2222).key < all.key)
        }
        assertEquals(2, all.count)
        assertEquals(9999.0, all.average, .0)
        assertEquals(Progress(), Progress.decode(Progress().encode()))
    }

    @Test fun exactRankTiesAndRemotePayloadChecks() {
        val two = Progress(mapOf(Level.ONE to 1, Level.TWO to 2))
        val tie = Progress(mapOf(Level.ONE to 3, Level.TWO to 0))
        assertEquals(two.key, tie.key)
        assertTrue(two.improved(Level.TWO, 1).key < two.key)
        assertEquals(1.5, two.average, .0)
        val record = Standing("示例|姓名", two)
        assertEquals(record, Standing.parse(two.key, record.payload()))
        assertNull(Standing.parse(two.key - 1, record.payload()))
        assertNull(Standing.parse(two.key, ByteArray(1000)))
        assertNull(Standing.parse(two.key, "v1|1,2,-,-,-,-|过期".toByteArray()))
        assertNull(Progress.decode("1,2,3,4,5,100"))
        assertNull(Progress.decode("-1,2"))
        assertNull(Progress.decode("1,10000"))
        assertEquals(2, two.merged(tie).count)
        assertEquals(two.merged(tie), tie.merged(two))
    }

    @Test fun visualTailHoldsTheDirectionForAQuarterSecond() {
        val trail = GazeTrail()
        trail.advance(0, Spot(0f, 0f))
        repeat(22) { trail.advance((it + 1L) * 10, Spot(.12f, 0f)) }
        assertTrue(trail.points.first().x > .11f)
        assertEquals(0f, trail.points.last().x, .001f)
    }

    private val root = File("src/main/assets")
    private val groups = File(root, "collection.csv").useLines { collection(it) }

    @Test fun allPortraitMarksChargeAndEveryFrameHasSafeSpace() {
        for (p in groups.values.flatten()) {
            assertTrue(p.asset, p.zones.isNotEmpty())
            for (zone in p.zones) {
                val run = Game(List(ROUNDS) { p }, false)
                play(480, Spot(zone.x, zone.y), run)
                assertEquals(p.asset, 480L, run.penalty)
                play(500, Spot(.5f, .05f), run)
                assertEquals(p.asset, 480L, run.penalty)
                assertFalse(run.red)
            }
        }
    }

    @Test fun lowerZonesCoverFrontAndReversePoses() {
        for (name in listOf("05", "16", "18", "34", "39")) {
            val p = groups.values.flatten().single { it.asset == "portraits/$name.jpg" }
            assertEquals(2, p.zones.size)
            assertTrue(p.zones[1].y > p.zones[0].y)
        }
    }
}
