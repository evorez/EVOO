package `in`.evorez.browser.downloads

/**
 * Plans segmented (parallel-range) downloads (FIX-07).
 *
 * Invariants callers rely on:
 *  - segments are non-overlapping and cover `[0, totalBytes)` exactly once;
 *  - at most [MAX_CONNECTIONS] segments, each at least [MIN_SEGMENT_BYTES]
 *    except possibly the last;
 *  - small files and explicit 1-connection choices collapse to one segment,
 *    which the caller downloads as a plain stream (a server that ignores
 *    Range can then never corrupt the file).
 */
object SegmentPlanner {
    const val MAX_CONNECTIONS = 32

    /** Below this size, parallel ranges cost more than they save. */
    const val MIN_SEGMENTED_BYTES = 4L * 1024 * 1024

    /** Segments smaller than this are merged into the previous one. */
    const val MIN_SEGMENT_BYTES = 1024L * 1024

    fun plan(totalBytes: Long, connections: Int): List<LongRange> {
        if (totalBytes <= 0) return listOf(0L..-1L)
        val wanted = connections.coerceIn(1, MAX_CONNECTIONS)
        if (wanted == 1 || totalBytes < MIN_SEGMENTED_BYTES) return listOf(0L..totalBytes - 1)
        val bySize = (totalBytes / MIN_SEGMENT_BYTES).coerceIn(1L, MAX_CONNECTIONS.toLong()).toInt()
        val count = minOf(wanted, bySize)
        val chunkSize = (totalBytes + count - 1) / count
        val ranges = ArrayList<LongRange>(count)
        var start = 0L
        while (start < totalBytes) {
            val end = minOf(start + chunkSize, totalBytes) - 1
            ranges += start..end
            start = end + 1
        }
        return ranges
    }

    /**
     * Adaptive default when the user picks Auto: 4 connections on Wi-Fi/Ethernet,
     * 2 on metered mobile data. Explicit user choices always win over this.
     */
    fun autoConnections(onUnmetered: Boolean): Int = if (onUnmetered) 4 else 2
}
