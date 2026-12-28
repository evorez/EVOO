package `in`.evorez.browser

import android.app.role.RoleManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import `in`.evorez.browser.model.ThemeId
import java.io.File
import org.junit.Assume.assumeTrue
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
        // Secure DNS lives inside Privacy and security now, so it is no longer
        // a screen of its own in this list.
        listOf(
            "Appearance", "Home page", "Gestures and navigation", "Search", "Toolbar", "Downloads", "Media",
            "Privacy and security", "Profiles", "EVO Ad Blocker", "Site permissions",
            "Performance and advanced", "Backup and restore", "About EVO",
        ).forEachIndexed { index, title ->
            tap(title)
            compose.waitForIdle()
            if (index == 0) screenshot("13-appearance")
            if (title == "EVO Ad Blocker") screenshot("14-blocking")
            // System back, not the header button: AnimatedContent composes both
            // screens during the transition, so two "Back" nodes can exist at once.
            back()
        }
    }

    /** The About page shows the app identity and how to reach the developer. */
    @Test
    fun aboutShowsTheApp() {
        openMenu()
        tap("Settings")
        tap("About EVO")
        waitForText("EVOREZ")
        waitForText("Any new ideas?")
        screenshot("17-about")
    }

    @Test
    fun settingsHideTheDefaultBrowserOptionOnceDefault() {
        assumeTrue("Browser roles need Android 10", Build.VERSION.SDK_INT >= 29)
        // Android only grants the role to an app that qualifies as a browser. It isn't
        // taken back: revoking a role can stop the app, and the test run with it.
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            .executeShellCommand("cmd role add-role-holder android.app.role.BROWSER ${activity.packageName}")
        waitFor("the browser role") {
            activity.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_BROWSER)
        }
        openMenu()
        tap("Settings")
        // Once EVO is the default, the option itself is gone.
        waitFor("the default browser option to be gone") {
            compose.onAllNodesWithText("Default browser").fetchSemanticsNodes().isEmpty()
        }
        screenshot("16-default-browser")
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
    fun theStartPageListsBookmarksReadingListAndHistory() {
        load("/home", "EVO test home")
        ui { vm.toggleBookmark() }
        openNewTab()
        for (name in listOf("Bookmarks", "Reading list", "History")) {
            tapIcon(name)
            waitForText("Show all")
            if (name != "Reading list") waitForText("EVO test home")
            screenshot("18-start-${name.lowercase().replace(' ', '-')}")
        }
        tapIcon("Favourites")
        waitForText("Shortcuts")
        // Undone, so that the bookmark isn't there for the other tests.
        ui { vm.load(server.url("/home")) }
        waitForTitle("EVO test home")
        ui { vm.toggleBookmark() }
    }

    /** Draws blurred and, on Android 13+, refracted glass over a striped wallpaper. */
    @Test
    fun glassShowsTheWallpaper() {
        val wallpaper = File(activity.filesDir, "wallpaper-test.jpg")
        val bitmap = Bitmap.createBitmap(360, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        for (stripe in 0 until 40) {
            paint.color = if (stripe % 2 == 0) Color.rgb(232, 110, 40) else Color.rgb(36, 70, 170)
            canvas.drawRect(0f, stripe * 20f, 360f, (stripe + 1) * 20f, paint)
        }
        wallpaper.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        try {
            ui { container.updateSettings { it.copy(wallpaperFile = wallpaper.name) } }
            waitFor("the wallpaper setting") { container.settings.wallpaperFile == wallpaper.name }
            openNewTab()
            // The wallpaper is decoded off the main thread.
            Thread.sleep(1_000)
            screenshot("21-wallpaper")
        } finally {
            ui { container.updateSettings { it.copy(wallpaperFile = null) } }
            waitFor("no wallpaper") { container.settings.wallpaperFile == null }
            wallpaper.delete()
        }
    }

    @Test
    fun theWelcomeSetsUpTheBrowserOnce() {
        // As on a fresh install: nothing open but a new tab.
        ui {
            vm.closeAll(private = false)
            vm.message = null
            container.updateSettings { it.copy(onboardingDone = false) }
        }
        try {
            waitForText("Get started")
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(
                "Welcome never showed. onboardingDone=${container.settings.onboardingDone} " +
                    "restored=${vm.restored} privateMode=${vm.tabs.value.privateMode} " +
                    "tabs=${vm.tabs.value.tabs.map { "${it.id}:${it.url}" }}",
                e,
            )
        }
        screenshot("30-welcome")
        tap("Get started")
        waitForText("Choose your look")
        screenshot("31-welcome-look")
        tap("Next")
        waitForText("Start browsing")
        screenshot("32-welcome-setup")
        tap("Start browsing")
        waitFor("the welcome to be done") { container.settings.onboardingDone }
        waitFor("the browser") {
            compose.onAllNodesWithContentDescription("Address:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun themesApply() {
        for (theme in ThemeId.entries) {
            ui { container.updateSettings { it.copy(theme = theme) } }
            waitFor("the $theme theme") { container.settings.theme == theme }
            screenshot("20-theme-${theme.name.lowercase()}")
        }
        ui { container.updateSettings { it.copy(theme = ThemeId.SYSTEM) } }
        waitFor("the default theme") { container.settings.theme == ThemeId.SYSTEM }
    }
}
