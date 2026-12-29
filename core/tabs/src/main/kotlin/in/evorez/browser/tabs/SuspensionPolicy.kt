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
        // Protected (split-pane) sessions stay; the excess is taken from the rest,
        // and if the panes alone exceed the cap they win over the cap.
        return live.filter { !it.selected && !it.playingMedia && !it.protected && !it.downloading }
            .sortedWith(compareBy<LiveSession> { it.pinned }.thenBy { it.lastActiveAt })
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
