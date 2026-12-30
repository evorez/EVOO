package `in`.evorez.browser.tabs

import `in`.evorez.browser.model.PerformancePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TabReducerTest {
    private var clock = 0L
    private fun tab(id: String, private: Boolean = false, opener: String? = null) =
        Tab(id, "https://$id.com", id, isPrivate = private, openerId = opener, createdAt = ++clock, lastActiveAt = clock)

    private fun state(vararg ids: String): TabsState = ids.fold(TabsState()) { s, id -> TabReducer.open(s, tab(id)) }

    private fun TabsState.ids() = tabs.map { it.id }

    @Test fun openSelectsAndPlacesAfterOpener() {
        var s = state("a", "b", "c")
        assertEquals("c", s.selectedId)
        s = TabReducer.open(s, tab("d", opener = "a"), select = false)
        s = TabReducer.open(s, tab("e", opener = "a"), select = false)
        assertEquals(listOf("a", "d", "e", "b", "c"), s.ids())
        assertEquals("c", s.selectedId)
    }

    @Test fun closingSelectedPrefersOpenerThenRightThenLeft() {
        var s = state("a", "b", "c")
        s = TabReducer.select(s, "b", ++clock)
        s = TabReducer.close(s, "b", ++clock)
        assertEquals("c", s.selectedId)
        s = TabReducer.close(s, "c", ++clock)
        assertEquals("a", s.selectedId)
        s = TabReducer.open(s, tab("d"))
        s = TabReducer.open(s, tab("e", opener = "a"))
        s = TabReducer.close(s, "e", ++clock)
        assertEquals("a", s.selectedId)
    }

    @Test fun closeAndUndoRestoresOrderAndSelection() {
        var s = state("a", "b", "c")
        s = TabReducer.select(s, "b", ++clock)
        s = TabReducer.close(s, "b", ++clock)
        assertEquals(listOf("b"), s.recentlyClosed.map { it.tab.id })
        s = TabReducer.undo(s, ++clock)
        assertEquals(listOf("a", "b", "c"), s.ids())
        assertEquals("b", s.selectedId)
        assertTrue(s.recentlyClosed.isEmpty())
    }

    @Test fun closeOthersAndCloseAllKeepPinned() {
        var s = state("a", "b", "c", "d")
        s = TabReducer.setPinned(s, "c", true)
        assertEquals("c", s.ids().first())
        s = TabReducer.closeOthers(s, "a", ++clock)
        assertEquals(listOf("c", "a"), s.ids())
        assertEquals("a", s.selectedId)
        s = TabReducer.closeAll(s, false, ++clock)
        assertEquals(listOf("c"), s.ids())
    }

    @Test fun privateTabsAreSeparateAndForgotten() {
        var s = state("a")
        s = TabReducer.open(s, tab("p", private = true))
        assertTrue(s.privateMode)
        assertEquals("p", s.selectedId)
        assertEquals(1, s.visibleTabs.size)
        s = TabReducer.close(s, "p", ++clock)
        assertFalse(s.privateMode)
        assertEquals("a", s.selectedId)
        assertTrue(s.recentlyClosed.isEmpty())
    }

    @Test fun duplicateMoveAndGroups() {
        var s = state("a", "b", "c")
        s = TabReducer.duplicate(s, "a", "a2", ++clock)
        assertEquals(listOf("a", "a2", "b", "c"), s.ids())
        s = TabReducer.move(s, "c", 0)
        assertEquals("c", s.ids().first())
        s = TabReducer.createGroup(s, TabGroup("g", "Work"), listOf("c", "b"))
        assertEquals(listOf("c", "b", "a", "a2"), s.ids())
        s = TabReducer.close(s, "c", ++clock)
        s = TabReducer.close(s, "b", ++clock)
        assertTrue(s.groups.isEmpty())
    }

    @Test fun duplicateForProfileMoveKeepsPageButNotSession() {
        // The copy a profile move creates: same page and title, fresh session
        // identity, and the destination profile's id (the ViewModel repoints it).
        var s = state("a", "b")
        val titled = Tab(
            id = "a", url = "https://example.com/inbox", title = "Inbox",
            createdAt = 1, lastActiveAt = 2, desktopMode = true, profileId = "", pinned = true,
        )
        s = s.copy(tabs = s.tabs.map { if (it.id == "a") titled else it })
        s = TabReducer.duplicate(s, "a", "a-work", 99)
        val copy = s.tab("a-work")!!
        assertEquals("https://example.com/inbox", copy.url)
        assertEquals("Inbox", copy.title)
        assertTrue(copy.desktopMode)
        // A moved tab starts unpinned with no opener back into the old profile.
        assertFalse(copy.pinned)
        assertEquals("a", copy.openerId)
        assertEquals(99L, copy.createdAt)
        // The source tab is untouched until the move's destination has proven itself.
        assertEquals("Inbox", s.tab("a")!!.title)
        assertTrue(s.tab("a")!!.pinned)
    }

    @Test fun tabLimitClosesLeastRecentlyUsed() {
        var s = state("a", "b", "c", "d")
        s = TabReducer.select(s, "a", ++clock)
        s = TabReducer.enforceLimit(s, false, 2, ++clock)
        assertEquals(listOf("a", "d"), s.ids())
        assertEquals(listOf("c", "b"), s.recentlyClosed.map { it.tab.id })
    }

    @Test fun reopenFromRecentlyClosed() {
        var s = state("a", "b")
        s = TabReducer.close(s, "b", ++clock)
        s = TabReducer.reopen(s, "b", "b2", ++clock)
        assertEquals("b2", s.selectedId)
        assertEquals("https://b.com", s.selected!!.url)
        assertTrue(s.recentlyClosed.isEmpty())
    }

    @Test fun sessionRoundTripDropsPrivateData() {
        var s = state("a", "b")
        s = TabReducer.select(s, "a", ++clock)
        s = TabReducer.open(s, tab("secret", private = true))
        val encoded = SessionCodec.encode(s)
        assertFalse(encoded.contains("secret"))
        val restored = SessionCodec.decode(encoded)!!
        assertEquals(listOf("a", "b"), restored.ids())
        assertEquals("a", restored.selectedId)
        assertFalse(restored.privateMode)
        assertNull(SessionCodec.decode("{not json"))
    }

    @Test fun suspensionKeepsSelectedAndMediaAlive() {
        val live = listOf(
            LiveSession("old", 1, selected = false),
            LiveSession("media", 2, selected = false, playingMedia = true),
            LiveSession("pinned", 3, selected = false, pinned = true),
            LiveSession("mid", 4, selected = false),
            LiveSession("current", 5, selected = true),
        )
        assertEquals(listOf("old", "mid"), SuspensionPolicy.toSuspend(live, 3))
        // EVO2-05: battery saver keeps 4 live at the default memory class, so one goes.
        assertEquals(listOf("old"), SuspensionPolicy.toSuspend(live, SuspensionPolicy.maxLiveSessions(PerformancePreset.BATTERY_SAVER)))
        assertTrue(SuspensionPolicy.toSuspend(live, 10).isEmpty())
    }

    @Test fun closingTheStaleSelectedTabDoesNotThrow() {
        // A normal-mode selection id pointing at a private tab (only reachable through
        // a stale restored state) used to make take(-1) throw on close — and the tab
        // limit closes tabs from inside every new-tab creation.
        val s = TabsState(
            tabs = listOf(tab("a"), tab("b"), tab("p", private = true)),
            selectedNormalId = "p",
            selectedPrivateId = "p",
        )
        val next = TabReducer.close(s, "p", ++clock)
        assertEquals(listOf("a", "b"), next.ids())
        assertEquals("a", next.selectedNormalId)
        assertNull(next.selectedPrivateId)
    }

    // FIX-09: reordering must never split a group block (a split group made
    // the overview emit two headers sharing one Lazy key — a hard crash),
    // and must never lose or duplicate a tab.
    @Test fun movingGroupedTabKeepsBlockContiguousAndLossless() {
        var s = state("a", "b", "c", "d")
        s = TabReducer.createGroup(s, TabGroup("g", "Work"), listOf("b", "c"))
        assertEquals(listOf("a", "b", "c", "d"), s.ids())
        s = TabReducer.move(s, "c", 0)
        assertEquals(listOf("c", "b", "a", "d"), s.ids())
        assertEquals(4, s.ids().toSet().size)
    }

    @Test fun movingUngroupedTabIntoGroupBlockDoesNotSplitIt() {
        var s = state("a", "b", "c", "d")
        s = TabReducer.createGroup(s, TabGroup("g", "Work"), listOf("b", "c"))
        s = TabReducer.move(s, "d", 2)
        assertEquals(listOf("a", "b", "c", "d"), s.ids())
        assertEquals(4, s.ids().toSet().size)
    }

    @Test fun undoRestoresGroupedTabIntoItsBlock() {
        var s = state("a", "b", "c", "d")
        s = TabReducer.createGroup(s, TabGroup("g", "Work"), listOf("b", "c"))
        s = TabReducer.close(s, "c", ++clock)
        s = TabReducer.move(s, "b", 2)
        assertEquals(listOf("a", "d", "b"), s.ids())
        s = TabReducer.undo(s, ++clock)
        assertEquals(listOf("a", "d", "c", "b"), s.ids())
        assertEquals("g", s.tab("c")!!.groupId)
        assertEquals(4, s.ids().toSet().size)
    }

    @Test fun createGroupWithExistingIdReplacesInsteadOfDuplicating() {
        var s = state("a", "b")
        s = TabReducer.createGroup(s, TabGroup("g", "Work"), listOf("a"))
        s = TabReducer.createGroup(s, TabGroup("g", "Work 2"), listOf("b"))
        assertEquals(1, s.groups.size)
        assertEquals("Work 2", s.groups.single().name)
        assertEquals("g", s.tab("a")!!.groupId)
        assertEquals("g", s.tab("b")!!.groupId)
    }

    @Test fun rapidGroupChurnKeepsInvariants() {
        var s = state("a", "b", "c", "d", "e")
        s = TabReducer.createGroup(s, TabGroup("g1", "One"), listOf("b", "d"))
        s = TabReducer.setGroup(s, "e", "g1")
        s = TabReducer.setGroup(s, "e", null)
        s = TabReducer.move(s, "d", 0)
        s = TabReducer.setGroup(s, "a", "g1")
        // No tab lost or duplicated; the group block travelled with its
        // first member through every reorder and stays one contiguous run.
        assertEquals(listOf("d", "b", "a", "e", "c"), s.ids())
        assertEquals(listOf("a", "b", "c", "d", "e"), s.ids().sorted())
        fun contiguous(groupId: String): Boolean {
            val idx = s.tabs.withIndex().filter { it.value.groupId == groupId }.map { it.index }
            return idx == (idx.first() until idx.first() + idx.size).toList()
        }
        s.groups.forEach { assertTrue("group ${it.id} contiguous", contiguous(it.id)) }
    }
    // FIX-06: complete tab groups.

    @Test fun groupCollapseTogglesAndSurvivesRename() {
        var s = state("a", "b", "c")
        s = TabReducer.createGroup(s, TabGroup("g", "Work"), listOf("b", "c"))
        s = TabReducer.setGroupCollapsed(s, "g", true)
        assertTrue(s.groups.single().collapsed)
        s = TabReducer.renameGroup(s, "g", "Job")
        assertTrue(s.groups.single().collapsed)
        s = TabReducer.setGroupCollapsed(s, "g", false)
        assertFalse(s.groups.single().collapsed)
    }

    @Test fun moveGroupReordersWholeBlockWithoutSplitting() {
        var s = state("a", "b", "c", "d", "e")
        s = TabReducer.createGroup(s, TabGroup("g", "Work"), listOf("b", "c"))
        // Blocks: a | g(b,c) | d | e. Move g to the end (post-removal index 3).
        s = TabReducer.moveGroup(s, "g", 3)
        assertEquals(listOf("a", "d", "e", "b", "c"), s.ids())
        // And back to the front (index 0, no pinned tabs present).
        s = TabReducer.moveGroup(s, "g", 0)
        assertEquals(listOf("b", "c", "a", "d", "e"), s.ids())
    }

    @Test fun moveGroupNeverCrossesPinnedTabs() {
        var s = state("a", "b", "c", "d")
        s = TabReducer.setPinned(s, "a", true)
        s = TabReducer.createGroup(s, TabGroup("g", "Work"), listOf("c"))
        s = TabReducer.moveGroup(s, "g", 0)
        assertEquals("a", s.ids().first())
        assertTrue(s.ids().first() == "a")
    }

    @Test fun placeMovesTabAcrossGroupsAtomically() {
        var s = state("a", "b", "c", "d", "e")
        s = TabReducer.createGroup(s, TabGroup("g1", "One"), listOf("b", "c"))
        s = TabReducer.createGroup(s, TabGroup("g2", "Two"), listOf("d"))
        // Drag b onto g2's block (before d): joins g2, leaves g1 with c.
        s = TabReducer.place(s, "b", "d", "g2")
        assertEquals("g2", s.tab("b")!!.groupId)
        assertEquals(listOf("a", "c", "b", "d", "e"), s.ids())
        // Drag b out to before a (ungrouped area): group cleared.
        s = TabReducer.place(s, "b", "a", null)
        assertNull(s.tab("b")!!.groupId)
        assertEquals("b", s.ids().first())
        // Drop below last keeps nothing of the old group but lands at the end.
        s = TabReducer.place(s, "c", null, null)
        assertEquals("c", s.ids().last())
        assertNull(s.tab("c")!!.groupId)
    }

    @Test fun placeRefusesWrongModeGroups() {
        var s = state("a", "b")
        s = TabReducer.createGroup(s, TabGroup("g", "Work", isPrivate = false), listOf("a"))
        // Private group must not capture a normal tab via place.
        val withPrivate = s.copy(groups = s.groups + TabGroup("gp", "Secret", isPrivate = true))
        val placed = TabReducer.place(withPrivate, "b", null, "gp")
        assertNull(placed.tab("b")!!.groupId)
    }

    @Test fun closeGroupUndoRestoresTabsInsideTheirGroup() {
        var s = state("a", "b", "c", "d")
        s = TabReducer.createGroup(s, TabGroup("g", "Work", colorIndex = 3), listOf("b", "c"))
        s = TabReducer.setGroupCollapsed(s, "g", true)
        s = TabReducer.closeGroup(s, "g", 100L)
        assertEquals(listOf("a", "d"), s.ids())
        assertTrue(s.groups.isEmpty())
        s = TabReducer.undo(s, 101L)
        assertEquals(listOf("a", "b", "c", "d"), s.ids())
        val group = s.groups.single()
        assertEquals("g", group.id)
        assertEquals(3, group.colorIndex)
        assertTrue(group.collapsed)
        assertEquals("g", s.tab("b")!!.groupId)
        assertEquals("g", s.tab("c")!!.groupId)
    }

}
