package `in`.evorez.browser.tabs

import `in`.evorez.browser.model.PerformancePreset

/** A tab that currently holds a live engine session. */
data class LiveSession(
    val id: String,
    val lastActiveAt: Long,
    val selected: Boolean,
    val playingMedia: Boolean = false,
    val pinned: Boolean = false,
)

object SuspensionPolicy {
    fun maxLiveSessions(preset: PerformancePreset): Int = when (preset) {
        PerformancePreset.BATTERY_SAVER -> 2
        PerformancePreset.BALANCED -> 4
        PerformancePreset.HIGH -> 7
    }

    /**
     * Sessions to suspend so at most [maxLive] remain. The selected tab and tabs
     * playing media are never suspended; otherwise least recently used go first,
     * with pinned tabs preferred over unpinned ones.
     */
    fun toSuspend(live: List<LiveSession>, maxLive: Int): List<String> {
        val excess = live.size - maxLive.coerceAtLeast(1)
        if (excess <= 0) return emptyList()
        return live.filter { !it.selected && !it.playingMedia }
            .sortedWith(compareBy<LiveSession> { it.pinned }.thenBy { it.lastActiveAt })
            .take(excess)
            .map { it.id }
    }

    /** Sessions left alone for [minutes] or longer. 0 turns this off. */
    fun idle(live: List<LiveSession>, now: Long, minutes: Int): List<String> {
        if (minutes <= 0) return emptyList()
        return live.filter { !it.selected && !it.playingMedia && !it.pinned && now - it.lastActiveAt >= minutes * 60_000L }
            .map { it.id }
    }
}
