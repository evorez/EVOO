package `in`.evorez.browser.ui.tabs

import `in`.evorez.browser.tabs.Tab
import `in`.evorez.browser.tabs.TabGroup
import `in`.evorez.browser.tabs.TabsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FIX-09 regression coverage: the overview list keys headers by group id,
 * so a group must emit exactly one header even if its tabs are somehow
 * non-contiguous (legacy restored state, future reducer paths). Two
 * headers with one key crashed the Lazy list.
 */
class TabEntriesTest {

    private fun tab(id: String, groupId: String? = null) =
        Tab(id, "https://$id.example", id, groupId = groupId)

    @Test
    fun contiguousGroupGetsOneHeaderBeforeItsFirstTab() {
        val group = TabGroup("g", "Work")
        val tabs = listOf(tab("a"), tab("b", "g"), tab("c", "g"), tab("d"))
        val result = entries(tabs, TabsState(tabs = tabs, groups = listOf(group)))
        assertEquals(1, result.count { it is Entry.Header })
        val header = result.filterIsInstance<Entry.Header>().single()
        assertEquals(2, header.count)
        // Header sits immediately before the group's first tab.
        assertTrue(result[1] is Entry.Header)
        assertEquals("b", (result[2] as Entry.Item).tab.id)
    }

    @Test
    fun splitGroupStillGetsExactlyOneHeader() {
        val group = TabGroup("g", "Work")
        // Deliberately non-contiguous: the reducer should prevent this, but
        // the overview must never crash even if a state like this arrives.
        val tabs = listOf(tab("a", "g"), tab("b"), tab("c", "g"), tab("d", "g"))
        val result = entries(tabs, TabsState(tabs = tabs, groups = listOf(group)))
        assertEquals(1, result.count { it is Entry.Header })
        assertEquals(3, result.filterIsInstance<Entry.Header>().single().count)
        assertEquals(listOf("a", "b", "c", "d"), result.filterIsInstance<Entry.Item>().map { it.tab.id })
    }

    @Test
    fun headerKeysAreUniqueForEveryGroup() {
        val g1 = TabGroup("g1", "One")
        val g2 = TabGroup("g2", "Two")
        val tabs = listOf(
            tab("a", "g1"), tab("b", "g2"), tab("c", "g1"), tab("d"), tab("e", "g2"),
        )
        val result = entries(tabs, TabsState(tabs = tabs, groups = listOf(g1, g2)))
        val keys = result.map { if (it is Entry.Header) "g" + it.group.id else it.tab.id }
        assertEquals(keys.size, keys.toSet().size)
    }
}
