package `in`.evorez.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Move tab to Profile from the tab menu: the tab is recreated in the
 * destination profile (fresh storage there), the original closes only after
 * the copy is live, and a pane tab keeps its pane (and the split) when moved.
 */
class MoveToProfileTest : BrowserTest() {

    private fun supported() =
        assumeTrue("This WebView has no separate profiles", container.engine.capabilities.privateProfiles)

    @Test
    fun moveRecreatesTheTabInTheDestinationProfile() {
        supported()
        var workId: String? = null
        ui { workId = vm.createProfile("Work") }
        assertNotNull(workId)

        load("/home", "EVO test home")
        val tabId = vm.tabs.value.selectedId!!

        var moved = false
        ui { moved = vm.openInProfile(tabId, workId!!) }
        assertTrue(moved)

        // The original is gone; its copy browses in Work and is selected.
        assertNull(vm.tabs.value.tab(tabId))
        val copy = vm.tabs.value.tabs.single { it.profileId == workId }
        assertEquals(copy.id, vm.tabs.value.selectedId)
        assertEquals(workId, vm.activeProfileId())
        waitForTitle("EVO test home")
    }

    @Test
    fun movePaneTabKeepsTheSplit() {
        supported()
        var workId: String? = null
        ui { workId = vm.createProfile("Work") }
        assertNotNull(workId)

        // Personal tab for the first pane, Work tab for the second.
        load("/home", "EVO test home")
        val personalId = vm.tabs.value.selectedId!!
        ui { vm.switchProfile(workId!!) }
        waitFor("the Work profile to be active") { vm.activeProfileId() == workId }
        openNewTab()
        load("/card-a", "Card A")
        val workTabId = vm.tabs.value.selectedId!!
        ui { vm.switchProfile("") }
        ui { vm.select(personalId) }

        ui { vm.enterSplit(workTabId, preferSideBySide = false) }
        waitFor("the split to be showing") { vm.splitState != null }

        // Move the Personal pane tab to Work: the pane keeps its place in the
        // split, now showing the copy in Work; the other pane is untouched.
        var moved = false
        ui { moved = vm.openInProfile(personalId, workId!!) }
        assertTrue(moved)

        val split = vm.splitState
        assertNotNull(split)
        assertEquals(workTabId, split!!.secondTabId)
        assertEquals(workId, vm.tabs.value.tab(split.firstTabId)?.profileId)
        assertNull(vm.tabs.value.tab(personalId))
    }
}
