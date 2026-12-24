package `in`.evorez.browser.tabs

/** Pure state transitions for [TabsState]. All timestamps are supplied by the caller. */
object TabReducer {
    const val RECENTLY_CLOSED_LIMIT = 50

    /**
     * Opens [tab]. Tabs opened from a page are placed after their opener (and any
     * siblings already there), otherwise at the end. When [select] is false the
     * current selection is kept (background tab).
     */
    fun open(state: TabsState, tab: Tab, select: Boolean = true): TabsState {
        val list = state.tabs.toMutableList()
        val opener = list.indexOfFirst { it.id == tab.openerId && it.isPrivate == tab.isPrivate }
        var insertAt = list.size
        if (opener >= 0) {
            insertAt = opener + 1
            while (insertAt < list.size && list[insertAt].openerId == tab.openerId) insertAt++
        }
        val openerGroup = if (opener >= 0) state.tabs[opener].groupId else null
        list.add(insertAt, tab.copy(groupId = tab.groupId ?: openerGroup))
        var next = state.copy(tabs = sortPinnedFirst(list), undoStack = emptyList())
        next = when {
            select -> select(next, tab.id, tab.lastActiveAt)
            tab.isPrivate && next.selectedPrivateId == null -> next.copy(selectedPrivateId = tab.id)
            !tab.isPrivate && next.selectedNormalId == null -> next.copy(selectedNormalId = tab.id)
            else -> next
        }
        return next
    }

    fun select(state: TabsState, id: String, now: Long): TabsState {
        val tab = state.tab(id) ?: return state
        val tabs = state.tabs.map { if (it.id == id) it.copy(lastActiveAt = now) else it }
        return if (tab.isPrivate) {
            state.copy(tabs = tabs, selectedPrivateId = id, privateMode = true)
        } else {
            state.copy(tabs = tabs, selectedNormalId = id, privateMode = false)
        }
    }

    fun setMode(state: TabsState, privateMode: Boolean): TabsState {
        val list = state.tabsOf(privateMode)
        val selected = if (privateMode) state.selectedPrivateId else state.selectedNormalId
        val fixed = if (list.any { it.id == selected }) selected else list.maxByOrNull { it.lastActiveAt }?.id
        return if (privateMode) {
            state.copy(privateMode = true, selectedPrivateId = fixed)
        } else {
            state.copy(privateMode = false, selectedNormalId = fixed)
        }
    }

    fun close(state: TabsState, id: String, now: Long): TabsState = closeMany(state, listOf(id), now)

    /** Closes every unpinned tab of [id]'s mode except [id]. */
    fun closeOthers(state: TabsState, id: String, now: Long): TabsState {
        val keep = state.tab(id) ?: return state
        val ids = state.tabsOf(keep.isPrivate).filter { it.id != id && !it.pinned }.map { it.id }
        return select(closeMany(state, ids, now), id, now)
    }

    /** Closes all tabs of a mode; pinned tabs survive in normal mode. */
    fun closeAll(state: TabsState, isPrivate: Boolean, now: Long): TabsState {
        val ids = state.tabsOf(isPrivate).filter { isPrivate || !it.pinned }.map { it.id }
        return closeMany(state, ids, now)
    }

    private fun closeMany(state: TabsState, ids: List<String>, now: Long): TabsState {
        if (ids.isEmpty()) return state
        val closing = ids.toSet()
        val removed = state.tabs.withIndex().filter { it.value.id in closing }
            .map { ClosedTab(it.value, it.index, now) }
        if (removed.isEmpty()) return state
        val remaining = state.tabs.filterNot { it.id in closing }

        fun nextSelection(current: String?, isPrivate: Boolean): String? {
            if (current == null || current !in closing) return current
            val closed = state.tab(current) ?: return null
            val candidates = remaining.filter { it.isPrivate == isPrivate }
            closed.openerId?.let { opener -> candidates.firstOrNull { it.id == opener } }?.let { return it.id }
            val oldList = state.tabsOf(isPrivate)
            val oldIndex = oldList.indexOfFirst { it.id == current }
            val right = oldList.drop(oldIndex + 1).firstOrNull { it.id !in closing }
            val left = oldList.take(oldIndex).lastOrNull { it.id !in closing }
            return (right ?: left)?.id
        }

        val rememberable = removed.filter { !it.tab.isPrivate && !isBlank(it.tab) }
        var next = state.copy(
            tabs = remaining,
            selectedNormalId = nextSelection(state.selectedNormalId, false),
            selectedPrivateId = nextSelection(state.selectedPrivateId, true),
            recentlyClosed = (rememberable.asReversed() + state.recentlyClosed).take(RECENTLY_CLOSED_LIMIT),
            undoStack = removed,
        )
        if (next.privateMode && next.privateTabs.isEmpty()) next = setMode(next, false)
        return pruneGroups(next)
    }

    /** Restores the last closed batch and reselects the previously selected tab. */
    fun undo(state: TabsState, now: Long): TabsState {
        if (state.undoStack.isEmpty()) return state
        val list = state.tabs.toMutableList()
        state.undoStack.sortedBy { it.index }.forEach { list.add(it.index.coerceIn(0, list.size), it.tab) }
        val restoredIds = state.undoStack.map { it.tab.id }.toSet()
        val groups = state.groups
        val tabs = sortPinnedFirst(list).map { t ->
            if (t.id in restoredIds && t.groupId != null && groups.none { it.id == t.groupId }) t.copy(groupId = null) else t
        }
        var next = state.copy(
            tabs = tabs,
            recentlyClosed = state.recentlyClosed.filterNot { it.tab.id in restoredIds },
            undoStack = emptyList(),
        )
        val last = state.undoStack.maxByOrNull { it.tab.lastActiveAt }?.tab
        if (last != null) next = select(next, last.id, now)
        return next
    }

    /** Reopens a recently closed tab as a new selected tab with [newId]. */
    fun reopen(state: TabsState, closedId: String, newId: String, now: Long): TabsState {
        val entry = state.recentlyClosed.firstOrNull { it.tab.id == closedId } ?: return state
        val tab = entry.tab.copy(id = newId, groupId = null, openerId = null, lastActiveAt = now)
        val opened = open(state, tab, select = true)
        return opened.copy(recentlyClosed = opened.recentlyClosed.filterNot { it.tab.id == closedId })
    }

    fun duplicate(state: TabsState, id: String, newId: String, now: Long): TabsState {
        val source = state.tab(id) ?: return state
        val copy = source.copy(id = newId, pinned = false, openerId = source.id, createdAt = now, lastActiveAt = now)
        return open(state, copy, select = true)
    }

    fun setPinned(state: TabsState, id: String, pinned: Boolean): TabsState {
        val tabs = state.tabs.map { if (it.id == id) it.copy(pinned = pinned, groupId = if (pinned) null else it.groupId) else it }
        return pruneGroups(state.copy(tabs = sortPinnedFirst(tabs)))
    }

    /** Moves a tab to [toIndex] within its mode's list, respecting the pinned partition. */
    fun move(state: TabsState, id: String, toIndex: Int): TabsState {
        val tab = state.tab(id) ?: return state
        val mode = state.tabsOf(tab.isPrivate).toMutableList()
        val from = mode.indexOfFirst { it.id == id }
        mode.removeAt(from)
        val pinnedCount = mode.count { it.pinned }
        val target = if (tab.pinned) toIndex.coerceIn(0, pinnedCount) else toIndex.coerceIn(pinnedCount, mode.size)
        mode.add(target, tab)
        val others = state.tabs.filter { it.isPrivate != tab.isPrivate }
        val tabs = if (tab.isPrivate) others + mode else mode + others
        return state.copy(tabs = tabs)
    }

    fun createGroup(state: TabsState, group: TabGroup, ids: List<String>): TabsState {
        val members = ids.toSet()
        val tabs = state.tabs.map { t ->
            if (t.id in members && t.isPrivate == group.isPrivate && !t.pinned) t.copy(groupId = group.id) else t
        }
        return pruneGroups(state.copy(tabs = contiguousGroups(tabs), groups = state.groups + group))
    }

    fun setGroup(state: TabsState, id: String, groupId: String?): TabsState {
        val group = state.groups.firstOrNull { it.id == groupId }
        val tabs = state.tabs.map { t ->
            if (t.id == id && !t.pinned && (group == null || group.isPrivate == t.isPrivate)) t.copy(groupId = group?.id) else t
        }
        return pruneGroups(state.copy(tabs = contiguousGroups(tabs)))
    }

    fun renameGroup(state: TabsState, groupId: String, name: String): TabsState =
        state.copy(groups = state.groups.map { if (it.id == groupId) it.copy(name = name) else it })

    fun recolorGroup(state: TabsState, groupId: String, colorIndex: Int): TabsState =
        state.copy(groups = state.groups.map { if (it.id == groupId) it.copy(colorIndex = colorIndex) else it })

    fun setGroupCollapsed(state: TabsState, groupId: String, collapsed: Boolean): TabsState =
        state.copy(groups = state.groups.map { if (it.id == groupId) it.copy(isCollapsed = collapsed) else it })

    fun ungroup(state: TabsState, groupId: String): TabsState =
        state.copy(
            tabs = state.tabs.map { if (it.groupId == groupId) it.copy(groupId = null) else it },
            groups = state.groups.filterNot { it.id == groupId },
        )

    fun update(state: TabsState, id: String, url: String? = null, title: String? = null): TabsState {
        val tabs = state.tabs.map { t ->
            if (t.id == id) t.copy(url = url ?: t.url, title = title ?: t.title) else t
        }
        return state.copy(tabs = tabs)
    }

    fun setDesktopMode(state: TabsState, id: String, desktop: Boolean): TabsState =
        state.copy(tabs = state.tabs.map { if (it.id == id) it.copy(desktopMode = desktop) else it })

    /**
     * Bridges a tab into the other profile. Groups belong to one profile, so the
     * tab leaves its group behind; an opener in the old profile can't stay its
     * opener either. The tab becomes the selected tab of the profile it lands in,
     * and that profile becomes the visible mode.
     */
    fun moveToOtherProfile(state: TabsState, id: String, now: Long): TabsState {
        val tab = state.tab(id) ?: return state
        val targetPrivate = !tab.isPrivate
        val openerLeavesBehind = tab.openerId != null && state.tab(tab.openerId)?.isPrivate != targetPrivate
        val moved = tab.copy(
            isPrivate = targetPrivate,
            groupId = null,
            openerId = if (openerLeavesBehind) null else tab.openerId,
            lastActiveAt = now,
        )
        val tabs = sortPinnedFirst(state.tabs.map { if (it.id == id) moved else it })
        var next = state.copy(tabs = tabs)
        val sourceSelected = if (tab.isPrivate) next.selectedPrivateId else next.selectedNormalId
        if (sourceSelected == id) {
            // The moved tab counts as the other profile's now; fall back within the old one.
            val fallback = next.tabsOf(tab.isPrivate).maxByOrNull { it.lastActiveAt }?.id
            next = if (tab.isPrivate) next.copy(selectedPrivateId = fallback) else next.copy(selectedNormalId = fallback)
        }
        next = if (targetPrivate) {
            next.copy(selectedPrivateId = id, privateMode = true)
        } else {
            next.copy(selectedNormalId = id, privateMode = false)
        }
        return pruneGroups(next)
    }

    /**
     * Enforces the configured tab limit by closing the least recently used unpinned,
     * unselected tabs of the same mode. Closed tabs remain in "recently closed".
     */
    fun enforceLimit(state: TabsState, isPrivate: Boolean, max: Int, now: Long): TabsState {
        val mode = state.tabsOf(isPrivate)
        val excess = mode.size - max.coerceAtLeast(1)
        if (excess <= 0) return state
        val selected = if (isPrivate) state.selectedPrivateId else state.selectedNormalId
        val victims = mode.filter { !it.pinned && it.id != selected }
            .sortedBy { it.lastActiveAt }.take(excess).map { it.id }
        return closeMany(state, victims, now)
    }

    fun clearRecentlyClosed(state: TabsState): TabsState = state.copy(recentlyClosed = emptyList(), undoStack = emptyList())

    private fun isBlank(tab: Tab) = tab.url.isEmpty() || tab.url == "evo://newtab" || tab.url == "about:blank"

    private fun sortPinnedFirst(tabs: List<Tab>): List<Tab> = tabs.sortedByDescending { it.pinned }

    /** Keeps members of one group adjacent, at the position of its first member. */
    private fun contiguousGroups(tabs: List<Tab>): List<Tab> {
        val result = mutableListOf<Tab>()
        val emitted = mutableSetOf<String>()
        for (tab in tabs) {
            val group = tab.groupId
            if (group == null) result.add(tab)
            else if (emitted.add(group)) result.addAll(tabs.filter { it.groupId == group })
        }
        return result
    }

    private fun pruneGroups(state: TabsState): TabsState {
        val used = state.tabs.mapNotNull { it.groupId }.toSet()
        val groups = state.groups.filter { it.id in used }
        return if (groups.size == state.groups.size) state else state.copy(groups = groups)
    }
}
