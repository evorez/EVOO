package `in`.evorez.browser.tabs

import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** Which of the two panes shows a tab. */
@Serializable
enum class SplitPaneId { FIRST, SECOND }

/** Stacked (top/bottom) or side by side (left/right). */
@Serializable
enum class SplitOrientation { STACKED, SIDE_BY_SIDE }

/**
 * An in-app split browser session: two panes, each showing one tab, with one of
 * them active. Panes are positions, not tabs — swapping exchanges them, and the
 * active pane stays the one mirrored into [TabsState.selected] and the session
 * the address bar drives. Session-only: it is never persisted, so a restored
 * process comes back single-pane with no tab lost.
 */
@Serializable
data class SplitState(
    val firstTabId: String,
    val secondTabId: String,
    val activePane: SplitPaneId = SplitPaneId.FIRST,
    val orientation: SplitOrientation = SplitOrientation.STACKED,
    /** Share of the container given to the first pane, divider excluded. */
    val ratio: Float = 0.5f,
    /** The maximized pane, or null while both are shown. */
    val maximizedPane: SplitPaneId? = null,
) {
    fun tabId(pane: SplitPaneId): String = if (pane == SplitPaneId.FIRST) firstTabId else secondTabId

    fun other(pane: SplitPaneId): SplitPaneId =
        if (pane == SplitPaneId.FIRST) SplitPaneId.SECOND else SplitPaneId.FIRST

    val activeTabId: String get() = tabId(activePane)
    val inactiveTabId: String get() = tabId(other(activePane))
    val inactivePane: SplitPaneId get() = other(activePane)

    fun contains(tabId: String): Boolean = tabId == firstTabId || tabId == secondTabId

    fun paneOf(tabId: String): SplitPaneId? = when (tabId) {
        firstTabId -> SplitPaneId.FIRST
        secondTabId -> SplitPaneId.SECOND
        else -> null
    }

    fun withTab(pane: SplitPaneId, tabId: String): SplitState = when (pane) {
        SplitPaneId.FIRST -> copy(firstTabId = tabId)
        SplitPaneId.SECOND -> copy(secondTabId = tabId)
    }

    /** Exchanges the panes' tabs; the active pane follows its tab. */
    fun swapped(): SplitState {
        val activeTab = activeTabId
        return copy(
            firstTabId = secondTabId,
            secondTabId = firstTabId,
            activePane = if (activeTab == firstTabId) SplitPaneId.SECOND else SplitPaneId.FIRST,
        )
    }
}

/** The split bounds: neither pane can be dragged away entirely. */
object SplitPolicy {
    const val MIN_RATIO = 0.25f
    const val MAX_RATIO = 0.75f
    const val DEFAULT_RATIO = 0.5f

    fun clampRatio(ratio: Float): Float = ratio.coerceIn(MIN_RATIO, MAX_RATIO)

    /**
     * The ratio after dragging the divider by [dragPx] inside a container of
     * [containerPx] along the split axis. Moving toward the second pane grows
     * the first one. Non-finite input keeps the current ratio.
     */
    fun draggedRatio(current: Float, dragPx: Float, containerPx: Float): Float {
        if (containerPx <= 0f || !dragPx.isFinite() || !current.isFinite()) return current
        return clampRatio(current + dragPx / containerPx)
    }

    /** Ratio snapped to whole percents, so drags don't jitter the panes. */
    fun snapped(ratio: Float): Float = (clampRatio(ratio) * 100f).roundToInt() / 100f
}

/**
 * The tabs on screen during split: both panes while both are shown, only the
 * maximized pane's tab otherwise. The selection (which mirrors the active
 * pane) is always included.
 */
fun SplitState.visibleTabIds(selectedId: String?): Set<String> {
    val panes = if (maximizedPane == null) {
        setOf(firstTabId, secondTabId)
    } else {
        setOf(tabId(maximizedPane))
    }
    return if (selectedId == null) panes else panes + selectedId
}

/**
 * Whether a tab's session should be resumed (WebView running): visible tabs
 * always run — focused or not, so touching one pane can never freeze the
 * other — and a tab whose media is playing keeps running when it leaves the
 * screen, matching long-standing tab-switch background-play behaviour.
 */
object SessionVisibility {
    fun shouldRun(tabId: String, visibleIds: Set<String>, mediaPlaying: Boolean): Boolean =
        tabId in visibleIds || mediaPlaying
}
