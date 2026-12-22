package `in`.evorez.browser

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import `in`.evorez.browser.browser.Prompt
import `in`.evorez.browser.model.DownloadStatus
import `in`.evorez.browser.navigation.UrlDisplay
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@LargeTest
class FeaturesTest : BrowserTest() {
    @Test
    fun downloadIsConfirmedAndSaved() {
        val url = server.url("/report.txt")
        ui { vm.load(url) }
        waitFor("the download prompt") { vm.prompts.any { it is Prompt.Download } }
        screenshot("07-download-prompt")
        compose.onNode(hasText("Download") and hasClickAction()).performClick()
        waitFor("the finished download") {
            downloads().any { it.url == url && it.status == DownloadStatus.COMPLETED }
        }
        openMenu()
        tap("Downloads")
        waitForText("evo-report")
        screenshot("08-downloads")
    }

    @Test
    fun readerViewShowsTheArticle() {
        load("/article", "The quiet science of tides")
        waitFor("the article to be detected") { vm.tabs.value.selectedId?.let { vm.readerAvailable[it] } == true }
        openMenu()
        tap("Reader view")
        compose.onNodeWithContentDescription("Close reader").assertIsDisplayed()
        waitFor("the article") { compose.onAllNodesWithText("0%").fetchSemanticsNodes().isNotEmpty() }
        screenshot("09-reader")
        tapIcon("Close reader")
    }

    @Test
    fun bookmarkedPagesAreListed() {
        load("/home", "EVO test home")
        openMenu()
        tapIcon("Bookmark this page")
        waitFor("the bookmark") {
            compose.onAllNodesWithContentDescription("Remove bookmark").fetchSemanticsNodes().isNotEmpty()
        }
        tap("Bookmarks")
        waitForText("EVO test home")
        screenshot("10-bookmarks")
    }

    @Test
    fun tabOverviewSwitchesBetweenTabs() {
        ui { vm.closeAll(private = false) }
        load("/home", "EVO test home")
        openNewTab()
        load("/second", "Second page")

        compose.onNodeWithContentDescription("Tabs:", substring = true).performClick()
        waitFor("the tab cards") {
            compose.onAllNodesWithContentDescription("EVO test home").fetchSemanticsNodes().isNotEmpty()
        }
        screenshot("11-tabs")
        compose.onAllNodesWithContentDescription("EVO test home").onFirst().performClick()
        waitFor("the first tab") { UrlDisplay.hostLabel(vm.tabs.value.selected?.url.orEmpty()).isNotEmpty() && pageTitle() == "EVO test home" }
    }
}
