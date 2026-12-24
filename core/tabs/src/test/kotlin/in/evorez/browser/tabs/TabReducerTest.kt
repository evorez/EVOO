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

    @Test fun collapsedGroupsFoldAndUnfold() {
        var s = state("a", "b", "c")
        s = TabReducer.createGroup(s, TabGroup("g", "Work"), listOf("a", "b"))
        assertFalse(s.groups.single().isCollapsed)
        s = TabReducer.setGroupCollapsed(s, "g", true)
        assertTrue(s.groups.single().isCollapsed)
        // Folding changes nothing about the tabs themselves.
        assertEquals(listOf("a", "b", "c"), s.ids())
        s = TabReducer.setGroupCollapsed(s, "g", false)
        assertFalse(s.groups.single().isCollapsed)
    }

    @Test fun groupHelpersFindTheTabToLandOn() {
        var s = state("a", "b", "c")
        s = TabReducer.createGroup(s, TabGroup("g", "Work"), listOf("a", "b"))
        s = TabReducer.select(s, "a", ++clock)
        assertEquals(listOf("a", "b"), s.tabsInGroup("g").map { it.id })
        assertEquals("a", s.mostRecentInGroup("g")?.id)
        assertEquals(listOf("g"), s.groupsInMode(false).map { it.id })
        assertTrue(s.groupsInMode(true).isEmpty())
        assertNull(s.mostRecentInGroup("missing"))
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

    @Test fun movingTabToOtherProfileBridgesAndSelects() {
        var s = state("a", "b", "c")
        s = TabReducer.select(s, "b", ++clock)
        s = TabReducer.moveToOtherProfile(s, "b", ++clock)
        val moved = s.tab("b")!!
        assertTrue(moved.isPrivate)
        assertNull(moved.groupId)
        // It lands selected in the profile it moved to, and that profile is showing.
        assertTrue(s.privateMode)
        assertEquals("b", s.selectedPrivateId)
        // The profile it left falls back to its most recent remaining tab.
        assertEquals("c", s.selectedNormalId)
        assertEquals(listOf("a", "c"), s.normalTabs.map { it.id })
        // And back again, still the same tab, same address.
        s = TabReducer.moveToOtherProfile(s, "b", ++clock)
        assertFalse(s.tab("b")!!.isPrivate)
        assertEquals("https://b.com", s.tab("b")!!.url)
        assertFalse(s.privateMode)
        assertEquals("b", s.selectedNormalId)
        assertNull(s.selectedPrivateId)
    }

    @Test fun movingTabLeavesItsGroupAndForeignOpenerBehind() {
        var s = state("a", "b")
        s = TabReducer.open(s, tab("kid", opener = "a"))
        val group = TabGroup("g1", "Work", 0, isPrivate = false)
        s = TabReducer.createGroup(s, group, listOf("kid"))
        assertEquals("g1", s.tab("kid")!!.groupId)
        s = TabReducer.moveToOtherProfile(s, "kid", ++clock)
        val moved = s.tab("kid")!!
        assertTrue(moved.isPrivate)
        assertNull(moved.groupId)
        assertNull(moved.openerId)
        assertTrue(s.groups.isEmpty())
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
        assertEquals(listOf("old", "mid", "pinned"), SuspensionPolicy.toSuspend(live, SuspensionPolicy.maxLiveSessions(PerformancePreset.BATTERY_SAVER)))
        assertTrue(SuspensionPolicy.toSuspend(live, 10).isEmpty())
    }
}
