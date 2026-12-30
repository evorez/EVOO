package `in`.evorez.browser.tabs

import `in`.evorez.browser.model.PerformancePreset

/**
 * A tab that currently holds a live engine session.
 *
 * Lifecycle states this feeds (FIX-14): the selected tab is *focused*;
 * split-pane tabs are *visible* (`protected`); `playingMedia` tabs are
 * *active media*; `downloading` tabs are mid-read for a file save;
 * everything else live is *background*. Tabs absent here are *suspended*
 * (session released, state saved) or *discarded* (never had one). Focused,
 * visible, media and downloading tabs are never suspended by policy.
 */
data class LiveSession(
    val id: String,
    val lastActiveAt: Long,
    val selected: Boolean,
    val playingMedia: Boolean = false,
    val pinned: Boolean = false,
    /** Shown in the split browser: never suspended while it is on screen. */
    val protected: Boolean = false,
    /** Its page is being read for a download right now: never suspended mid-read. */
    val downloading: Boolean = false,
)

object SuspensionPolicy {
    /** Tabs touched within this window are "recent" and kept longest (EVO2-05). */
    const val RECENT_WINDOW_MS = 2 * 60_000L

    /** Memory class assumed when the device cannot be asked (tests, early boot). */
    const val DEFAULT_MEMORY_CLASS_MB = 256

    /**
     * How many sessions may stay loaded (EVO2-05): resource-aware, not a fixed
     * small cap. The preset sets the intent; the device's per-process memory
     * class scales it — small-heap devices hold half, large-heap holds half
     * again — with a floor of two so the selected tab and one more always live.
     */
    fun maxLiveSessions(preset: PerformancePreset, memoryClassMb: Int = DEFAULT_MEMORY_CLASS_MB): Int {
        val base = when (preset) {
            PerformancePreset.BATTERY_SAVER -> 4
            PerformancePreset.BALANCED -> 8
            PerformancePreset.HIGH -> 12
        }
        val scaled = when {
            memoryClassMb < 192 -> base / 2
            memoryClassMb >= 512 -> base * 3 / 2
            else -> base
        }
        return scaled.coerceAtLeast(2)
    }

    /**
     * Sessions to suspend so at most [maxLive] remain. Selected, playing,
     * split-visible and downloading tabs are never taken. Of the rest, the
     * excess comes first from tabs that are neither pinned nor recent, then
     * pinned ones, then recent ones — pinned and just-used tabs are the last
     * to give up their loaded page (EVO2-05). Pass [now] for the recency
     * window; 0 disables it (deterministic tests).
     */
    fun toSuspend(live: List<LiveSession>, maxLive: Int, now: Long = 0L): List<String> {
        val excess = live.size - maxLive.coerceAtLeast(1)
        if (excess <= 0) return emptyList()
        fun tier(session: LiveSession): Int {
            val recent = now > 0L && now - session.lastActiveAt < RECENT_WINDOW_MS
            return (if (session.pinned) 1 else 0) + (if (recent) 2 else 0)
        }
        // Protected (split-pane) sessions stay; the excess is taken from the rest,
        // and if the panes alone exceed the cap they win over the cap.
        return live.filter { !it.selected && !it.playingMedia && !it.protected && !it.downloading }
            .sortedWith(compareBy<LiveSession>({ tier(it) }, { it.lastActiveAt }))
            .take(excess)
            .map { it.id }
    }

    /**
     * Builds the live-session view the suspension rules decide over: one entry per
     * session whose tab still exists, last seen at whichever is later of the tab's
     * own activity time and when it was last left.
     */
    fun liveSessions(
        state: TabsState,
        sessionIds: Collection<String>,
        leftAt: Map<String, Long>,
        playingById: (String) -> Boolean,
        protectedIds: Set<String> = emptySet(),
        downloadingById: (String) -> Boolean = { false },
    ): List<LiveSession> = sessionIds.mapNotNull { id ->
        val tab = state.tab(id) ?: return@mapNotNull null
        LiveSession(
            id = id,
            lastActiveAt = maxOf(tab.lastActiveAt, leftAt[id] ?: 0),
            selected = id == state.selectedId,
            playingMedia = playingById(id),
            pinned = tab.pinned,
            protected = id in protectedIds,
            downloading = downloadingById(id),
        )
    }

    /** Sessions left alone for [minutes] or longer. 0 turns this off. */
    fun idle(live: List<LiveSession>, now: Long, minutes: Int): List<String> {
        if (minutes <= 0) return emptyList()
        return live.filter { !it.selected && !it.playingMedia && !it.pinned && !it.protected && !it.downloading && now - it.lastActiveAt >= minutes * 60_000L }
            .map { it.id }
    }
}
