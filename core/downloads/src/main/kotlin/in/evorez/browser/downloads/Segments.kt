package `in`.evorez.browser.downloads

/** A run of bytes one connection is fetching: it has written up to [position] and stops at [end]. */
internal class Segment(val start: Long, @Volatile var end: Long) {
    @Volatile var position: Long = start
}

/**
 * Which bytes of a file are stored, being fetched, or still to fetch. Pieces are handed out from
 * the front in blocks, so the file fills up nearly in order; once nothing is left to hand out,
 * an idle connection takes over the second half of the slowest piece.
 */
internal class SegmentPlan(val total: Long, stored: List<LongRange> = emptyList(), val block: Long = blockFor(total)) {
    private val done = ArrayList<LongRange>()
    private val active = ArrayList<Segment>()

    init {
        stored.filter { !it.isEmpty() && it.first >= 0 && it.last < total }.forEach(::store)
    }

    /** Bytes stored so far, by finished and running pieces. */
    @get:Synchronized
    val received: Long get() = done.sumOf { it.last - it.first + 1 } + active.sumOf { it.position - it.start }

    val isComplete: Boolean get() = received >= total

    /** The whole of the first gap, for the connection that is already open. */
    @Synchronized
    fun first(): Segment? = gaps().firstOrNull()?.let { Segment(it.first, it.last + 1).also(active::add) }

    /**
     * The next piece for a connection with nothing to do; null when what remains is too little to
     * share. A piece taken from a running one starts past anything that one has in hand.
     */
    @Synchronized
    fun next(): Segment? {
        gaps().firstOrNull()?.let { gap ->
            return Segment(gap.first, minOf(gap.first + block, gap.last + 1)).also(active::add)
        }
        val slowest = active.maxByOrNull { it.end - it.position } ?: return null
        val left = slowest.end - slowest.position
        if (left < MIN_SPLIT) return null
        val end = slowest.end
        slowest.end = slowest.position + left / 2
        return Segment(slowest.end, end).also(active::add)
    }

    /**
     * Where a second connection should start while [first] still has all the rest to itself, far
     * enough ahead to have an answer before [first] gets there; null when it isn't worth it.
     */
    @Synchronized
    fun ahead(first: Segment, lead: Long): Long? = (first.position + lead).takeIf { first.end - it >= MIN_SPLIT }

    /** Hands the second connection the piece it asked the server for, unless [first] is nearly there. */
    @Synchronized
    fun share(first: Segment, start: Long): Segment? {
        if (start - first.position < MIN_SPLIT / 2 || start >= first.end) return null
        val end = minOf(start + block, first.end)
        first.end = start
        return Segment(start, end).also(active::add)
    }

    /** The connection stopped, finished or not; what it stored counts and the rest is a gap again. */
    @Synchronized
    fun release(segment: Segment) {
        if (!active.remove(segment)) return
        if (segment.position > segment.start) store(segment.start until segment.position)
    }

    /** Everything stored, merged, for continuing after a pause. */
    @Synchronized
    fun stored(): List<LongRange> {
        val ranges = done + active.filter { it.position > it.start }.map { it.start until it.position }
        return merge(ranges)
    }

    private fun store(range: LongRange) {
        val merged = merge(done + listOf(range))
        done.clear()
        done.addAll(merged)
    }

    private fun gaps(): Sequence<LongRange> = sequence {
        var from = 0L
        for (taken in merge(done + active.map { it.start until it.end })) {
            if (taken.first > from) yield(from until taken.first)
            from = maxOf(from, taken.last + 1)
        }
        if (from < total) yield(from until total)
    }

    companion object {
        private const val MIB = 1024L * 1024
        /** Far more than a connection reads at once, so a split never cuts into bytes being written. */
        const val MIN_SPLIT = MIB

        fun blockFor(total: Long): Long = (total / 64).coerceIn(MIB, 8 * MIB)

        internal fun merge(ranges: List<LongRange>): List<LongRange> {
            val result = ArrayList<LongRange>()
            for (range in ranges.sortedBy { it.first }) {
                if (range.isEmpty()) continue
                val last = result.lastOrNull()
                if (last != null && range.first <= last.last + 1) result[result.lastIndex] = last.first..maxOf(last.last, range.last)
                else result.add(range)
            }
            return result
        }
    }
}

/** What a stopped download needs to continue: which bytes it has, and of which version of the file. */
internal data class Checkpoint(val total: Long, val validator: String?, val stored: List<LongRange>) {
    fun encode(): String = buildString {
        append(VERSION).append('\n').append(total).append('\n').append(validator.orEmpty().filter { it != '\n' })
        stored.forEach { append('\n').append(it.first).append('-').append(it.last) }
    }

    companion object {
        private const val VERSION = "evo-parts-1"

        fun decode(text: String): Checkpoint? {
            val lines = text.split('\n')
            if (lines.size < 3 || lines[0] != VERSION) return null
            val total = lines[1].toLongOrNull()?.takeIf { it > 0 } ?: return null
            val ranges = lines.drop(3).map { line ->
                val from = line.substringBefore('-').toLongOrNull() ?: return null
                val to = line.substringAfter('-').toLongOrNull() ?: return null
                from..to
            }
            return Checkpoint(total, lines[2].ifEmpty { null }, ranges)
        }
    }
}
