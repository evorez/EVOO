package `in`.evorez.browser

import `in`.evorez.browser.tabs.SplitPaneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Profiles inside the split browser. Regression coverage for the crash where
 * switching a pane's profile tore the split down (the pane change selected a
 * tab that belonged to no pane, the selection backstop ended the split, and
 * suspension could destroy a pane session still on screen). FIX-05 removed
 * per-pane profile switching entirely: panes keep their own tabs and the
 * global switch applies to the active pane only.
 */
class SplitProfileTest : BrowserTest() {

    private data class Fixture(
        val workId: String,
        val personalPaneTab: String,
        val workPaneTab: String,
        val workLatestTab: String,
        val personalLatestTab: String,
    )

    /**
     * Two panes' worth of tabs in two profiles: Personal (pane tab + latest)
     * and Work (pane tab + latest), ending back in Personal with the Personal
     * pane tab selected. The "latest" tabs belong to no pane.
     */
    private fun setUpProfiles(): Fixture {
        assumeTrue("This WebView has no separate profiles", container.engine.capabilities.privateProfiles)

        // Personal pane tab: the tab prepare() opened, loaded.
        load("/home", "EVO test home")
        val personalPaneTab = vm.tabs.value.selectedId!!

        // Work profile with two tabs; the second is Work's latest.
        var workId: String? = null
        ui { workId = vm.createProfile("Work") }
        assertNotNull(workId)
        ui { vm.switchProfile(workId!!) }
        waitFor("the Work profile to be active") { vm.activeProfileId() == workId }
        openNewTab()
        load("/card-a", "Card A")
        val workPaneTab = vm.tabs.value.selectedId!!
        openNewTab()
        load("/card-b", "Card B")
        val workLatestTab = vm.tabs.value.selectedId!!

        // Personal again, with a second tab that becomes Personal's latest.
        ui { vm.switchProfile("") }
        waitFor("the Personal profile to be active") { vm.activeProfileId().isEmpty() }
        openNewTab()
        load("/second", "Second page")
        val personalLatestTab = vm.tabs.value.selectedId!!

        ui { vm.select(personalPaneTab) }
        return Fixture(workId!!, personalPaneTab, workPaneTab, workLatestTab, personalLatestTab)
    }

    // FIX-05: split panes no longer carry per-pane profile controls. Each
    // pane stays on the tab it was opened with; profiles switch globally
    // (covered below), never per pane.
    @Test
    fun splitPanesKeepTheirOwnTabs() {
        val fixture = setUpProfiles()
        try {
            ui { vm.enterSplit(fixture.workPaneTab, preferSideBySide = false) }
            waitForSplitShowing()
            waitForTitle("Card A")
            val split = vm.splitState!!
            assertEquals(fixture.personalPaneTab, split.firstTabId)
            assertEquals(fixture.workPaneTab, split.secondTabId)
            assertTrue(vm.tabs.value.tab(split.firstTabId)?.profileId.isNullOrEmpty())
            assertEquals(fixture.workId, vm.tabs.value.tab(split.secondTabId)?.profileId)
        } finally {
            ui { vm.exitSplit() }
        }
    }

    @Test
    fun globalProfileSwitchInSplitAppliesToTheActivePane() {
        val fixture = setUpProfiles()
        try {
            ui { vm.enterSplit(fixture.workPaneTab, preferSideBySide = false) }
            waitForSplitShowing()
            waitForTitle("Card A")

            // The toolbar/settings profile switch while split is showing:
            // the active pane follows, the other pane is untouched.
            ui { vm.switchProfile("") }

            waitFor("the split to survive the global switch") { vm.splitState != null }
            val split = vm.splitState!!
            assertEquals(fixture.personalPaneTab, split.firstTabId)
            assertEquals(fixture.personalLatestTab, split.secondTabId)
            // The inactive pane is untouched (still the Personal pane tab);
            // the active pane now browses in Personal.
            assertEquals("", vm.tabs.value.tab(split.firstTabId)?.profileId)
            assertEquals("", vm.tabs.value.tab(split.secondTabId)?.profileId)
            assertEquals(split.secondTabId, vm.tabs.value.selectedId)
            assertTrue(vm.activeProfileId().isEmpty())
            waitForTitle("Second page")
        } finally {
            ui { vm.exitSplit() }
        }
    }
}
