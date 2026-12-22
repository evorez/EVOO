package `in`.evorez.browser

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import `in`.evorez.browser.browser.SessionFiles
import `in`.evorez.browser.navigation.UrlDisplay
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
        screenshot("02-page")

        back()
        waitFor("the new tab page") { UrlDisplay.isNewTab(vm.tabs.value.selected?.url.orEmpty()) }
    }

    @Test
    fun linksNavigateAndAreRecordedInHistory() {
        load("/home", "EVO test home")
        ui { vm.session.value!!.evaluate("document.getElementById('next').click()") {} }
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
        ui {
            activity.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url), activity, MainActivity::class.java),
            )
        }
        waitForTitle("Second page")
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
    fun unreachableSiteShowsAnErrorPage() {
        ui { vm.load("http://127.0.0.1:1/") }
        waitForText("Can't connect")
        screenshot("04-error-page")
        assertTrue(vm.tabs.value.selected?.url.orEmpty().startsWith("http://127.0.0.1:1"))
    }
}
