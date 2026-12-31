package `in`.evorez.browser.tabs

import kotlinx.serialization.Serializable

@Serializable
data class Tab(
    val id: String,
    val url: String,
    val title: String = "",
    val isPrivate: Boolean = false,
    val pinned: Boolean = false,
    val groupId: String? = null,
    val openerId: String? = null,
    val createdAt: Long = 0,
    val lastActiveAt: Long = 0,
    val desktopMode: Boolean = false,
    /** Owning profile's id; empty for the built-in profile. Private tabs ignore it. */
    val profileId: String = "",
    /**
     * Opened by another app (link or Custom Tab): Back at the root of this
     * tab's history closes it and returns to the caller in one step.
     * Persisted with the tab (repair: as a session-only map it was lost on
     * process recreation, and Back wandered into EVO's own tabs instead).
     */
    val fromOutside: Boolean = false,
)

@Serializable
data class TabGroup(
    val id: String,
    val name: String,
    val colorIndex: Int = 0,
    val isPrivate: Boolean = false,
    /** Collapsed groups render only their header in the overview (FIX-06). */
    val collapsed: Boolean = false,
)

@Serializable
data class ClosedTab(val tab: Tab, val index: Int, val closedAt: Long)

/**
 * Immutable snapshot of every tab. Normal and private tabs live in the same list but
 * are always presented and manipulated per mode; pinned tabs sort first in a mode.
 */
@Serializable
data class TabsState(
    val tabs: List<Tab> = emptyList(),
    val selectedNormalId: String? = null,
    val selectedPrivateId: String? = null,
    val privateMode: Boolean = false,
    val groups: List<TabGroup> = emptyList(),
    val recentlyClosed: List<ClosedTab> = emptyList(),
    /** The last destructive batch, for one-step undo. Never persisted for private tabs. */
    val undoStack: List<ClosedTab> = emptyList(),
    /**
     * Group definitions pruned by the last close (FIX-06): undoing a group
     * close restores the tabs INTO their group instead of stripping groupId.
     * Cleared together with [undoStack].
     */
    val closedGroups: List<TabGroup> = emptyList(),
    /** The profile whose normal tabs are shown; private tabs are shown in private mode. */
    val activeProfileId: String = "",
    /** The split browser, when two panes are open; null in the usual single pane. */
    val split: SplitState? = null,
) {
    val selectedId: String? get() = if (privateMode) selectedPrivateId else selectedNormalId
    val selected: Tab? get() = tab(selectedId)
    val normalTabs: List<Tab> get() = tabs.filter { !it.isPrivate }
    val privateTabs: List<Tab> get() = tabs.filter { it.isPrivate }
    val visibleTabs: List<Tab> get() = tabs.filter { it.isPrivate == privateMode && (privateMode || it.profileId == activeProfileId) }

    fun tab(id: String?): Tab? = if (id == null) null else tabs.firstOrNull { it.id == id }

    fun tabsOf(isPrivate: Boolean): List<Tab> = tabs.filter { it.isPrivate == isPrivate }

    /** Neighbour of the selected tab within the current mode, for swipe switching. */
    fun neighbour(offset: Int): Tab? {
        val list = visibleTabs
        val index = list.indexOfFirst { it.id == selectedId }
        return if (index < 0) null else list.getOrNull(index + offset)
    }
}
