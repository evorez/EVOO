package `in`.evorez.browser.tabs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileTabsTest {

    private fun tab(id: String, profileId: String = "", private: Boolean = false) = Tab(
        id = id,
        url = "https://$id.example",
        profileId = profileId,
        isPrivate = private,
    )

    private fun closed(id: String, profileId: String) = ClosedTab(tab(id, profileId), 0, 0L)

    // ---- switchTo ----

    @Test
    fun switchToSelectsLastTabOfProfileAndLeavesPrivateMode() {
        val state = TabsState(
            tabs = listOf(
                tab("a", "evo-1"),
                tab("b", ""),
                tab("c", "evo-1"),
                tab("d", "evo-1", private = true),
            ),
            selectedNormalId = "b",
            privateMode = true,
            activeProfileId = "",
        )

        val next = ProfileTabs.switchTo(state, "evo-1")

        assertEquals("evo-1", next.activeProfileId)
        assertEquals(false, next.privateMode)
        // Last NORMAL tab of the profile wins; the later private one is ignored.
        assertEquals("c", next.selectedNormalId)
    }

    @Test
    fun switchToEmptyProfileClearsSelection() {
        val state = TabsState(tabs = listOf(tab("a", "evo-1")), selectedNormalId = "a")

        val next = ProfileTabs.switchTo(state, "evo-2")

        assertEquals("evo-2", next.activeProfileId)
        assertNull(next.selectedNormalId)
    }

    // ---- removed ----

    @Test
    fun removedDropsProfileTabsKeepsOthersAndPrivate() {
        val state = TabsState(
            tabs = listOf(
                tab("a", "evo-1"),
                tab("b", "evo-2"),
                tab("c", "", private = true),
                tab("d", "evo-1", private = true),
            ),
        )

        val next = ProfileTabs.removed(state, "evo-1")

        // Normal tab of the deleted profile is gone; other profile and both private tabs stay.
        assertEquals(listOf("b", "c", "d"), next.tabs.map { it.id })
    }

    @Test
    fun removedDropsClosedHistoryOfProfileOnly() {
        val state = TabsState(
            tabs = listOf(tab("a", "evo-1")),
            recentlyClosed = listOf(closed("x", "evo-1"), closed("y", "evo-2")),
            undoStack = listOf(closed("z", "evo-1"), closed("w", "")),
        )

        val next = ProfileTabs.removed(state, "evo-1")

        assertEquals(listOf("y"), next.recentlyClosed.map { it.tab.id })
        assertEquals(listOf("w"), next.undoStack.map { it.tab.id })
    }

    @Test
    fun removedUnknownProfileIsNoOp() {
        val state = TabsState(
            tabs = listOf(tab("a", "evo-1")),
            recentlyClosed = listOf(closed("x", "evo-1")),
        )

        val next = ProfileTabs.removed(state, "evo-missing")

        assertEquals(state.tabs, next.tabs)
        assertEquals(state.recentlyClosed, next.recentlyClosed)
        assertTrue(next.undoStack.isEmpty())
    }
}
