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
        val ids = state.tabsOf(keep.isPrivate)
            .filter { (keep.isPrivate || it.profileId == keep.profileId) && it.id != id && !it.pinned }.map { it.id }
        return select(closeMany(state, ids, now), id, now)
    }

    /** Closes all tabs of a mode; pinned tabs survive in normal mode. */
    fun closeAll(state: TabsState, isPrivate: Boolean, now: Long): TabsState {
        val ids = state.tabsOf(isPrivate)
            .filter { (isPrivate || it.profileId == state.activeProfileId) && (isPrivate || !it.pinned) }.map { it.id }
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
            val candidates = remaining.filter { it.isPrivate == isPrivate && (isPrivate || it.profileId == closed.profileId) }
            closed.openerId?.let { opener -> candidates.firstOrNull { it.id == opener } }?.let { return it.id }
            val oldList = state.tabsOf(isPrivate).filter { isPrivate || it.profileId == closed.profileId }
            val oldIndex = oldList.indexOfFirst { it.id == current }
            val right = oldList.drop(oldIndex + 1).firstOrNull { it.id !in closing }
            // oldIndex is -1 only if the selection points at the other mode's tab;
            // take(-1) would throw, and a close must never take the app down with it.
            val left = oldList.take(oldIndex.coerceAtLeast(0)).lastOrNull { it.id !in closing }
            return (right ?: left)?.id
        }

        val rememberable = removed.filter { !it.tab.isPrivate && !isBlank(it.tab) }
        // Groups this close empties are remembered so undo can restore the
        // tabs into their group, name/color/collapsed included (FIX-06).
        val touchedGroups = removed.mapNotNull { it.tab.groupId }.toSet()
        val prunedGroups = state.groups.filter { group ->
            group.id in touchedGroups && remaining.none { it.groupId == group.id }
        }
        var next = state.copy(
            tabs = remaining,
            selectedNormalId = nextSelection(state.selectedNormalId, false),
            selectedPrivateId = nextSelection(state.selectedPrivateId, true),
            recentlyClosed = (rememberable.asReversed() + state.recentlyClosed).take(RECENTLY_CLOSED_LIMIT),
            undoStack = removed,
            closedGroups = prunedGroups,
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
        // Groups pruned by this close come back first (FIX-06); a restored tab
        // whose group is still unknown loses its groupId rather than pointing
        // at a definition that no longer exists.
        val knownGroupIds = state.groups.mapTo(HashSet()) { it.id }
        val groups = state.groups + state.closedGroups.filter { it.id !in knownGroupIds }
        val tabs = contiguousGroups(sortPinnedFirst(list).map { t ->
            if (t.id in restoredIds && t.groupId != null && groups.none { it.id == t.groupId }) t.copy(groupId = null) else t
        })
        var next = state.copy(
            tabs = tabs,
            groups = groups,
            recentlyClosed = state.recentlyClosed.filterNot { it.tab.id in restoredIds },
            undoStack = emptyList(),
            closedGroups = emptyList(),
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
        // A drag (or Move earlier/later) must never split a group block: the
        // overview emits one header per contiguous run, and a split group
        // produced two headers with the same Lazy key — a hard crash.
        return state.copy(tabs = contiguousGroups(tabs))
    }

    fun createGroup(state: TabsState, group: TabGroup, ids: List<String>): TabsState {
        val members = ids.toSet()
        val tabs = state.tabs.map { t ->
            if (t.id in members && t.isPrivate == group.isPrivate && !t.pinned) t.copy(groupId = group.id) else t
        }
        return pruneGroups(
            state.copy(
                tabs = contiguousGroups(tabs),
                // Re-creating with an existing id replaces it; two groups sharing
                // an id would render duplicate headers downstream.
                groups = state.groups.filterNot { it.id == group.id } + group,
            ),
        )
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

    fun ungroup(state: TabsState, groupId: String): TabsState =
        state.copy(
            tabs = state.tabs.map { if (it.groupId == groupId) it.copy(groupId = null) else it },
            groups = state.groups.filterNot { it.id == groupId },
        )

    fun setGroupCollapsed(state: TabsState, groupId: String, collapsed: Boolean): TabsState =
        state.copy(groups = state.groups.map { if (it.id == groupId) it.copy(collapsed = collapsed) else it })

    /** Closes every member of a group (one undoable batch; FIX-06). */
    fun closeGroup(state: TabsState, groupId: String, now: Long): TabsState {
        val ids = state.tabs.filter { it.groupId == groupId }.map { it.id }
        return closeMany(state, ids, now)
    }

    /**
     * Places [id] immediately before [beforeId] (or at the end of its mode
     * list when null) and assigns its group in the same step (FIX-06): this is
     * what a drag-drop commits, so cross-group moves and drag-out-to-ungroup
     * land atomically instead of snapping back into the old block. Pinned
     * tabs never take a group; a group is only accepted within the same mode
     * and the same profile as its existing members.
     */
    fun place(state: TabsState, id: String, beforeId: String?, groupId: String?): TabsState {
        val tab = state.tab(id) ?: return state
        val group = state.groups.firstOrNull { it.id == groupId }
        val groupProfile = group?.let { g -> state.tabs.firstOrNull { it.groupId == g.id }?.profileId }
        val accepted = group != null && !tab.pinned && group.isPrivate == tab.isPrivate &&
            (groupProfile == null || groupProfile == tab.profileId)
        val placed = tab.copy(groupId = if (accepted) group.id else null)
        val mode = state.tabsOf(tab.isPrivate).filter { it.id != id }.toMutableList()
        val pinnedCount = mode.count { it.pinned }
        val rawTarget = when {
            beforeId == null -> mode.size
            else -> mode.indexOfFirst { it.id == beforeId }.let { if (it < 0) mode.size else it }
        }
        val target = if (placed.pinned) rawTarget.coerceIn(0, pinnedCount) else rawTarget.coerceIn(pinnedCount, mode.size)
        mode.add(target, placed)
        val others = state.tabs.filter { it.isPrivate != tab.isPrivate }
        val tabs = if (tab.isPrivate) others + mode else mode + others
        return pruneGroups(state.copy(tabs = contiguousGroups(tabs)))
    }

    /**
     * Moves a whole group block to [toBlockIndex] within the visible
     * (mode + profile) tab sequence, where a block is one group or one
     * ungrouped/pinned tab (FIX-06). The index counts blocks AFTER the group
     * is lifted out; pinned blocks at the front are never crossed, and tabs
     * of other modes/profiles keep their relative order.
     */
    fun moveGroup(state: TabsState, groupId: String, toBlockIndex: Int): TabsState {
        val group = state.groups.firstOrNull { it.id == groupId } ?: return state
        val visible = state.visibleTabs
        if (visible.none { it.groupId == groupId }) return state
        val blocks = mutableListOf<MutableList<Tab>>()
        for (tab in visible) {
            val gid = tab.groupId
            if (gid == groupId) {
                blocks.lastOrNull()?.takeIf { lst -> lst.first().groupId == gid }?.add(tab)
                    ?: blocks.add(mutableListOf(tab))
            } else if (gid != null) {
                // An existing foreign group is one block (contiguous by construction).
                if (blocks.lastOrNull()?.firstOrNull()?.groupId == gid) blocks.last().add(tab)
                else blocks.add(mutableListOf(tab))
            } else {
                blocks.add(mutableListOf(tab))
            }
        }
        val from = blocks.indexOfFirst { it.firstOrNull()?.groupId == groupId }
        if (from < 0) return state
        val block = blocks.removeAt(from)
        val pinnedBlocks = blocks.takeWhile { it.size == 1 && it[0].pinned }.size
        val toIndex = toBlockIndex.coerceIn(pinnedBlocks, blocks.size)
        blocks.add(toIndex, block)
        val reordered = blocks.flatten()
        val visibleIds = visible.mapTo(HashSet()) { it.id }
        val queue = ArrayDeque(reordered)
        val tabs = state.tabs.map { if (it.id in visibleIds) queue.removeFirst() else it }
        return state.copy(tabs = contiguousGroups(tabs))
    }

    fun update(state: TabsState, id: String, url: String? = null, title: String? = null): TabsState {
        val tabs = state.tabs.map { t ->
            if (t.id == id) t.copy(url = url ?: t.url, title = title ?: t.title) else t
        }
        return state.copy(tabs = tabs)
    }

    fun setDesktopMode(state: TabsState, id: String, desktop: Boolean): TabsState =
        state.copy(tabs = state.tabs.map { if (it.id == id) it.copy(desktopMode = desktop) else it })

    fun setFromOutside(state: TabsState, id: String, fromOutside: Boolean): TabsState =
        state.copy(tabs = state.tabs.map { if (it.id == id) it.copy(fromOutside = fromOutside) else it })

    /**
     * Enforces the configured tab limit by closing the least recently used unpinned,
     * unselected tabs of the same mode. Closed tabs remain in "recently closed".
     */
    fun enforceLimit(state: TabsState, isPrivate: Boolean, max: Int, now: Long): TabsState {
        val mode = state.tabsOf(isPrivate).filter { isPrivate || it.profileId == state.activeProfileId }
        val excess = mode.size - max.coerceAtLeast(1)
        if (excess <= 0) return state
        val selected = if (isPrivate) state.selectedPrivateId else state.selectedNormalId
        val victims = mode.filter { !it.pinned && it.id != selected }
            .sortedBy { it.lastActiveAt }.take(excess).map { it.id }
        return closeMany(state, victims, now)
    }

    fun clearRecentlyClosed(state: TabsState): TabsState =
        state.copy(recentlyClosed = emptyList(), undoStack = emptyList(), closedGroups = emptyList())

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
