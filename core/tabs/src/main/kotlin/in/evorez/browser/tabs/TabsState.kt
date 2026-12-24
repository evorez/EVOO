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
)

@Serializable
data class TabGroup(
    val id: String,
    val name: String,
    val colorIndex: Int = 0,
    val isPrivate: Boolean = false,
    /** Folded away in the tab overview; its tabs are still there when the group is opened directly. */
    val isCollapsed: Boolean = false,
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
) {
    val selectedId: String? get() = if (privateMode) selectedPrivateId else selectedNormalId
    val selected: Tab? get() = tab(selectedId)
    val normalTabs: List<Tab> get() = tabs.filter { !it.isPrivate }
    val privateTabs: List<Tab> get() = tabs.filter { it.isPrivate }
    val visibleTabs: List<Tab> get() = tabs.filter { it.isPrivate == privateMode }

    fun tab(id: String?): Tab? = if (id == null) null else tabs.firstOrNull { it.id == id }

    fun tabsOf(isPrivate: Boolean): List<Tab> = tabs.filter { it.isPrivate == isPrivate }

    /** Tabs in [groupId], in list order. */
    fun tabsInGroup(groupId: String): List<Tab> = tabs.filter { it.groupId == groupId }

    /** The group's most recently used tab: where "open this group" lands. */
    fun mostRecentInGroup(groupId: String): Tab? = tabsInGroup(groupId).maxByOrNull { it.lastActiveAt }

    /** Groups that still hold tabs of [isPrivate] mode, in group order. */
    fun groupsInMode(isPrivate: Boolean): List<TabGroup> =
        groups.filter { group -> group.isPrivate == isPrivate && tabs.any { it.groupId == group.id && it.isPrivate == isPrivate } }

    /** Neighbour of the selected tab within the current mode, for swipe switching. */
    fun neighbour(offset: Int): Tab? {
        val list = visibleTabs
        val index = list.indexOfFirst { it.id == selectedId }
        return if (index < 0) null else list.getOrNull(index + offset)
    }
}
