package top.allenxiang.xr.dontlook.domain.model

/** One best time per cleared standard level. The PPS leaderboard sorts ascending. */
data class Progress(val best: Map<Level, Long> = emptyMap()) {
    init { require(best.values.all { it in 0 until PENALTY_LIMIT }) }

    val count get() = best.size
    val average get() = if (count == 0) 0.0 else best.values.sum().toDouble() / count

    // Store half-milliseconds for exact averages with one or two levels.
    val key: Long get() {
        require(count > 0)
        return (Level.entries.size - count) * PENALTY_LIMIT * 2 + best.values.sum() * 2 / count
    }

    fun improved(level: Level, ms: Long): Progress =
        if (ms >= (best[level] ?: PENALTY_LIMIT)) this else Progress(best + (level to ms))

    fun merged(other: Progress) = other.best.entries.fold(this) { total, (level, ms) ->
        total.improved(level, ms)
    }

    fun encode() = Level.entries.joinToString(",") { best[it]?.toString() ?: "-" }

    companion object {
        fun decode(raw: String): Progress? {
            val slots = raw.split(',')
            if (slots.size != Level.entries.size) return null
            val best = mutableMapOf<Level, Long>()
            for ((i, slot) in slots.withIndex()) {
                if (slot == "-") continue
                best[Level.entries[i]] = slot.toLongOrNull()?.takeIf { it in 0 until PENALTY_LIMIT } ?: return null
            }
            return Progress(best)
        }
    }
}

fun cleanName(raw: String): String {
    val text = raw.filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }.trim()
    return text.take(24).dropLastWhile { it.isHighSurrogate() }.trim()
}

data class Standing(val name: String, val progress: Progress) {
    fun payload() = "v2|${progress.encode()}|$name".toByteArray()
    companion object {
        fun parse(key: Long, extra: ByteArray): Standing? {
            if (extra.size !in 1..160) return null
            val fields = extra.decodeToString().split('|', limit = 3)
            if (fields.size != 3 || fields[0] != "v2") return null
            val progress = Progress.decode(fields[1]) ?: return null
            if (progress.count == 0 || progress.key != key) return null
            val name = cleanName(fields[2]).ifEmpty { return null }
            return Standing(name, progress)
        }
    }
}
