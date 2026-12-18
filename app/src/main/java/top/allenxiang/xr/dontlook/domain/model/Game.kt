package top.allenxiang.xr.dontlook.domain.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.hypot
import kotlin.math.exp
import kotlin.random.Random

const val ROUNDS = 20
const val HEARTS = 10
const val TARGET = 4000L
const val PENALTY_LIMIT = HEARTS * 1000L
const val RADIUS = .056f

enum class Frame(val width: Float, val height: Float) {
    PORTRAIT(.45f, .80f), WIDE(.96f, .54f), INSET(.54f * 9 / 16, .54f), AI(.54f, .72f)
}

enum class Level(val label: String, val title: String) {
    ONE("01", "城市漫游"), TWO("02", "周末来信")
}

fun heartsLeft(penaltyMs: Long) = (HEARTS - penaltyMs / 1000).coerceIn(0L, HEARTS.toLong()).toInt()

fun lostHeart(before: Long, after: Long) = heartsLeft(after) < heartsLeft(before)

fun Level.available(progress: Progress) = this == Level.ONE || Level.ONE in progress.best

fun Frame.project(point: Spot) = Spot(.5f + point.x / width, .5f - point.y / height)

data class Spot(val x: Float, val y: Float) {
    fun inFrame() = x in 0f..1f && y in 0f..1f
}

// The visual filter never feeds the scoring ray. Sample the tail at a stable cadence,
// then interpolate between samples every display frame, including on 72/90 Hz devices.
class GazeTrail {
    private val history = Array(5) { Spot(0f, 0f) }
    val points = MutableList(5) { Spot(0f, 0f) }
    private var stamp = -1L
    private var sampledAt = -1L

    fun clear() {
        stamp = -1
        points.fill(Spot(0f, 0f))
        history.fill(Spot(0f, 0f))
    }

    fun advance(now: Long, point: Spot) {
        val old = points[0]
        val dt = now - stamp
        val distance = hypot(point.x - old.x, point.y - old.y)
        if (stamp < 0 || dt > 150 || dt < 0 || distance > .55f) {
            stamp = now
            sampledAt = now
            points.fill(point)
            history.fill(point)
            return
        }
        if (dt == 0L) return
        // Damp small fixation jitter more than deliberate saccades.
        val tau = 30f + 48f * (1f - distance / .032f).coerceIn(0f, 1f)
        val gain = 1f - exp(-dt / tau)
        val head = if (distance < .00045f) old else old.toward(point, gain)
        while (now - sampledAt >= PERIOD) {
            sampledAt += PERIOD
            for (i in history.lastIndex downTo 1) history[i] = history[i - 1]
            history[0] = old.toward(head, (sampledAt - stamp).toFloat() / dt)
        }
        stamp = now
        points[0] = head
        val t = (now - sampledAt).toFloat() / PERIOD
        for (i in 1..points.lastIndex) {
            val tail = history[i].toward(history[i - 1], t)
            val separation = hypot(tail.x - head.x, tail.y - head.y)
            points[i] = if (separation < .0005f) head
                else head.toward(tail, minOf(1f, .035f * i / separation))
        }
    }

    private fun Spot.toward(other: Spot, t: Float) = Spot(x + t * (other.x - x), y + t * (other.y - y))

    private companion object { const val PERIOD = 60L }
}

// Normalized rounded rectangles. Distances are evaluated on the physical image plane.
data class Zone(val x: Float, val y: Float, val w: Float, val h: Float) {
    fun touches(p: Spot, frame: Frame): Boolean {
        val rounding = minOf(w * frame.width, h * frame.height) * .32f
        val dx = max(0f, (abs(p.x - x) - w / 2) * frame.width + rounding)
        val dy = max(0f, (abs(p.y - y) - h / 2) * frame.height + rounding)
        val reach = RADIUS + rounding
        return dx * dx + dy * dy <= reach * reach
    }
}

data class Photo(val asset: String, val frame: Frame, val zones: List<Zone>,
                 val localFile: java.io.File? = null)

fun Zone.valid(): Boolean = w > 0f && h > 0f && w <= 1f && h <= 1f &&
    x in w/2 - .0001f..1f - w/2 + .0001f && y in h/2 - .0001f..1f - h/2 + .0001f

// The first row in each group is the cover. Marks refer to the final 3:4 pixels.
fun collection(lines: Sequence<String>): Map<Level, List<Photo>> {
    val groups = lines.filter(String::isNotBlank).map { line ->
        val fields = line.split(',')
        val level = Level.entries[fields[0].toInt() - 1]
        val zones = fields.drop(2).chunked(4).map {
            require(it.size == 4)
            val (x, y, w, h) = it.map(String::toFloat)
            Zone(x, y, w, h).also { rect -> require(rect.valid()) }
        }
        require(zones.isNotEmpty())
        level to Photo(fields[1], Frame.AI, zones)
    }.groupBy({ it.first }, { it.second })
    require(Level.entries.all { groups[it]?.size == ROUNDS })
    require(groups.values.flatten().distinctBy { it.asset }.size == Level.entries.size * ROUNDS)
    return groups
}

fun photoDeck(all: List<Photo>, random: Random = Random.Default): List<Photo> {
    require(all.size >= ROUNDS)
    val (wide, portraits) = all.partition { it.frame == Frame.WIDE }
    val selected = wide.shuffled(random).take(ROUNDS)
    return (selected + portraits.shuffled(random).take(ROUNDS - selected.size)).shuffled(random)
}

enum class End { FAILED, CLEARED, EXIT }
data class Score(val name: String, val passed: Int, val valid: Long, val penalty: Long, val endless: Boolean)

class Game(val deck: List<Photo>, val endless: Boolean) {
    init { require(deck.size == ROUNDS) }
    var passed = 0
        private set
    var elapsed = 0L
        private set
    var penalty = 0L
        private set
    var end: End? = null
        private set
    var pointer: Spot? = null
        private set
    var red = false
        private set
    private var previous = -1L
    val current get() = deck[minOf(passed, deck.lastIndex)]
    fun score(name: String) = Score(name, passed, passed * TARGET + elapsed, penalty, endless)

    fun pause() {
        previous = -1L
        pointer = null
        red = false
    }

    fun tick(now: Long, sample: Spot?) {
        if (end != null) return
        if (sample == null || !sample.inFrame()) return pause()
        val contact = current.zones.any { it.touches(sample, current.frame) }
        // Account only for contiguous samples on the visible image.
        val delta = if (previous < 0) 0L
            else (now - previous).takeIf { it in 1..100 } ?: 0L
        val penalized = red && contact
        val step = minOf(delta, TARGET - elapsed, if (penalized && !endless) PENALTY_LIMIT - penalty else delta)
        previous = now
        pointer = sample
        red = contact
        elapsed += step
        if (penalized) penalty += step
        if (!endless && penalty >= PENALTY_LIMIT) {
            end = End.FAILED
        } else if (elapsed >= TARGET) {
            passed++
            elapsed = 0
            pause()
            if (passed == ROUNDS) end = End.CLEARED
        }
    }
}
