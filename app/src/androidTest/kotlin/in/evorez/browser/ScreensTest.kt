package `in`.evorez.browser

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import `in`.evorez.browser.model.ThemeId
import org.junit.Test
import org.junit.runner.RunWith

/** Every screen opens, lays out and closes again. */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ScreensTest : BrowserTest() {
    @Test
    fun everySettingsPageOpens() {
        openMenu()
        tap("Settings")
        waitForText("About EVO")
        screenshot("12-settings")
        listOf(
            "Appearance", "Home page", "Gestures and navigation", "Search", "Privacy and security",
            "Content blocking", "Site permissions", "Secure DNS", "Downloads", "Media",
            "Performance and advanced", "Backup and restore", "About EVO",
        ).forEachIndexed { index, title ->
            tap(title)
            compose.waitForIdle()
            if (index == 0) screenshot("13-appearance")
            if (title == "Content blocking") screenshot("14-blocking")
            tapIcon("Back")
        }
    }

    @Test
    fun libraryAndPrivacyScreensOpen() {
        load("/ads", "Ads page")
        openMenu()
        tap("Privacy dashboard")
        waitForText("Privacy")
        screenshot("15-privacy")
        tapIcon("Back")
        for (name in listOf("History", "Downloads", "Reading list", "Bookmarks")) {
            openMenu()
            tap(name)
            compose.waitForIdle()
            tapIcon("Back")
        }
    }

    @Test
    fun themesApply() {
        for (theme in ThemeId.entries) {
            ui { container.updateSettings { it.copy(theme = theme) } }
            waitFor("the $theme theme") { container.settings.theme == theme }
            screenshot("20-theme-${theme.name.lowercase()}")
        }
        ui { container.updateSettings { it.copy(theme = ThemeId.LIQUID_GLASS) } }
        waitFor("the default theme") { container.settings.theme == ThemeId.LIQUID_GLASS }
    }
}
