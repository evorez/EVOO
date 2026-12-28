package `in`.evorez.browser

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import `in`.evorez.browser.browser.SessionFiles
import `in`.evorez.browser.navigation.UrlDisplay
import java.net.ServerSocket
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@LargeTest
class BrowsingTest : BrowserTest() {
    @Test
    fun addressBarOpensPageAndBackReturnsToNewTabPage() {
        screenshot("01-new-tab")
        typeAddress(server.url("/home"))
        waitForTitle("EVO test home")
        // The addressBar is out of the way while the keyboard is up, and comes back with the page.
        waitFor("the addressBar") {
            compose.onAllNodesWithContentDescription("Address:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        screenshot("02-page")

        back()
        waitFor("the new tab page") { UrlDisplay.isNewTab(vm.tabs.value.selected?.url.orEmpty()) }
    }

    @Test
    fun linksNavigateAndAreRecordedInHistory() {
        load("/home", "EVO test home")
        // A real tap: pages left by script without one are skipped by Back, as in Chrome.
        tapElement("next")
        waitForTitle("Second page")

        back()
        waitForTitle("EVO test home")

        val second = server.url("/second")
        waitFor("the visit to be recorded") { history().any { it.url == second } }
        openMenu()
        tap("History")
        waitForText("Second page")
        screenshot("03-history")
    }

    @Test
    fun linksFromOtherAppsOpenInATab() {
        val url = server.url("/second")
        val launched = activity.intent
        ui {
            activity.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url), activity, MainActivity::class.java),
            )
        }
        waitForTitle("Second page")
        // onNewIntent replaces the intent ActivityScenario follows the activity by.
        ui { activity.intent = launched }
    }

    @Test
    fun openTabsAreSavedForTheNextLaunch() {
        load("/home", "EVO test home")
        ui { vm.onStop(playingInBackground = false) }
        val url = server.url("/home")
        waitFor("the session file") {
            SessionFiles(activity).load()?.normalTabs.orEmpty().any { it.url == url }
        }
        ui { vm.onStart() }
    }

    @Test
    fun turningOffTabRestoreForgetsSavedTabs() {
        load("/home", "EVO test home")
        val url = server.url("/home")
        val files = SessionFiles(activity)
        waitFor("the tab to be saved") { files.load()?.tabs?.any { it.url == url } == true }
        try {
            ui { container.updateSettings { it.copy(restoreTabs = false) } }
            waitFor("the saved tabs to be removed") { files.load() == null }
        } finally {
            ui { container.updateSettings { it.copy(restoreTabs = true) } }
            waitFor("tab restore") { container.settings.restoreTabs }
        }
    }

    @Test
    fun desktopSiteLaysPagesOutWide() {
        load("/home", "EVO test home")
        assertTrue("A phone layout to begin with", layoutWidth() < 700)
        ui { vm.toggleDesktopMode() }
        try {
            val deadline = SystemClock.uptimeMillis() + 30_000
            while (layoutWidth() < 1000) {
                check(SystemClock.uptimeMillis() < deadline) { "Still ${layoutWidth()} wide" }
                Thread.sleep(300)
            }
        } finally {
            ui { vm.toggleDesktopMode() }
        }
    }

    private fun layoutWidth(): Int {
        waitFor("the page to load") { vm.session.value?.state?.value?.loading == false }
        return evaluate("document.documentElement.clientWidth").toIntOrNull() ?: 0
    }

    @Test
    fun errorPagesDoNotRenameHistory() {
        load("/home", "EVO test home")
        val url = server.url("/home")
        waitFor("the visit to be recorded") { history().any { it.url == url } }

        // The server goes away, so reloading fails.
        server.close()
        ui { vm.reload() }
        waitForText("Can't connect")

        // The tab is unloaded, as when memory runs short, and restored on return.
        val tab = checkNotNull(vm.tabs.value.selectedId)
        openNewTab()
        ui { vm.onTrimMemory() }
        ui { vm.select(tab) }
        waitForText("Can't connect")
        // The error page reports its title a little after the failure.
        Thread.sleep(2_000)

        val titles = history().filter { it.url == url }.map { it.title }
        assertTrue(titles.toString(), titles.isNotEmpty() && titles.all { it == "EVO test home" })
    }

    @Test
    fun frequentSitesShowTheLatestTitle() {
        val url = server.url("/renamed")
        val now = System.currentTimeMillis()
        val site = runBlocking {
            container.history.record(url, "Zebra", now - 86_400_000)
            container.history.record(url, "Apple", now)
            container.history.frequent(500).first().first { it.url == url }
        }
        assertEquals("Apple", site.title)
    }

    @Test
    fun unreachableSiteShowsAnErrorPage() {
        // A port that was just free has nothing listening on it.
        val port = ServerSocket(0).use { it.localPort }
        val url = "http://127.0.0.1:$port/"
        ui { vm.load(url) }
        waitForText("Can't connect")
        screenshot("04-error-page")
        assertTrue(vm.tabs.value.selected?.url.orEmpty().startsWith(url))
        // A page that never loaded isn't a visit.
        Thread.sleep(1_000)
        assertFalse(history().any { it.url.startsWith(url) })
    }
}
