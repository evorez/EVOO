package `in`.evorez.browser

import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import `in`.evorez.browser.browser.Prompt
import `in`.evorez.browser.model.DownloadStatus
import `in`.evorez.browser.model.TabOverviewStyle
import `in`.evorez.browser.navigation.UrlDisplay
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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
        // The file didn't become a page: the new tab still shows the new tab page.
        waitFor("the new tab page") { UrlDisplay.isNewTab(vm.tabs.value.selected?.url.orEmpty()) }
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
    fun downloadLinksKeepThePageAndTheirPrompt() {
        load("/files", "Files")
        val page = server.url("/files")
        val tab = vm.tabs.value.selectedId
        val count = vm.tabs.value.tabs.size

        // A link that opens a new tab: the tab closes again, and the question stays.
        tapElement("popup")
        waitFor("the download prompt") { vm.prompts.any { it is Prompt.Download } }
        waitFor("the extra tab to close") { vm.tabs.value.tabs.size == count && vm.tabs.value.selectedId == tab }
        cancelDownload()

        tapElement("direct")
        waitFor("the download prompt") { vm.prompts.any { it is Prompt.Download } }
        waitFor("the page to stay") { vm.tabs.value.selected?.url == page && pageTitle() == "Files" }
        cancelDownload()
    }

    private fun cancelDownload() {
        compose.onNode(hasText("Cancel") and hasClickAction()).performClick()
        compose.waitForIdle()
        waitFor("the prompt to close") { vm.prompts.none { it is Prompt.Download } }
    }

    @Test
    fun playingMediaGetsSystemControls() {
        assumeTrue("This WebView can't report playback", container.engine.capabilities.mediaBridge)
        ui { container.updateSettings { it.copy(backgroundPlayback = true) } }
        waitFor("background playback to be on") { container.settings.backgroundPlayback }
        try {
            load("/media", "Tone")
            tapElement("play")
            waitFor("playback to reach system controls") { container.media.current.value?.playing == true }

            // Leaving EVO keeps it playing, with controls in a notification. Compose
            // can't be waited on while EVO is in the background, so poll instead.
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            device.pressHome()
            poll("the media notification") { mediaNotification()?.actions?.isNotEmpty() == true }
            Thread.sleep(1_000)
            assertTrue(container.media.current.value?.playing == true)

            mediaNotification()!!.actions.first().actionIntent.send()
            poll("playback to pause") { container.media.current.value?.playing == false }

            // Unplugged headphones pause it too.
            onMainThread { container.media.command("play") }
            poll("playback to resume") { container.media.current.value?.playing == true }
            onMainThread { container.media.onBecomingNoisy() }
            poll("unplugged headphones to pause it") { container.media.current.value?.playing == false }

            reopenEvo()
            poll("the notification to go") { mediaNotification() == null }

            // Leaving the page gives the controls up.
            load("/second", "Second page")
            assertNull(container.media.current.value)
        } finally {
            ui { container.updateSettings { it.copy(backgroundPlayback = false) } }
        }
    }

    @Test
    fun fullscreenVideoOffersPictureInPicture() {
        assumeTrue("No picture-in-picture here", activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))
        load("/video", "Video")
        tapElement("play")
        waitFor("the video to fill the screen") { vm.fullscreen != null }
        waitFor("the picture-in-picture button") {
            compose.onAllNodesWithContentDescription("Picture in picture").fetchSemanticsNodes().isNotEmpty()
        }
        // As if both locks had been opened.
        ui {
            activity.appUnlocked = true
            activity.privateUnlocked = true
        }
        compose.onNodeWithContentDescription("Picture in picture").performClick()
        var unlockedBehindTheWindow = true
        val attempts = mutableListOf<String>()
        var checks = 0
        try {
            // Android flags the activity as soon as it asks. Wait until EVO is told the window has
            // arrived: asked back before that, EVO hears of neither change and the flag sticks.
            poll("picture-in-picture") { activity.inPictureInPicture }
            // The mode change and the lock land back-to-back on the main thread; this poll
            // (test thread, 200ms cadence) can observe the mode a beat before the lock.
            poll("EVO to lock behind the small window") { !activity.appUnlocked && !activity.privateUnlocked }
            unlockedBehindTheWindow = activity.appUnlocked || activity.privateUnlocked
            Thread.sleep(1_000)

            // Without -W: on Android 8 it waits forever for a window that is already visible.
            poll("EVO to fill the screen again") {
                if (checks++ % 25 == 0) attempts += reopenEvo(waitUntilDrawn = false)
                !activity.inPictureInPicture
            }
        } catch (e: IllegalStateException) {
            recordPictureInPictureState(attempts)
            // Otherwise the small window stays up over the tests that follow.
            ui { activity.finishAndRemoveTask() }
            throw e
        }
        back()
        waitFor("fullscreen to close") { vm.fullscreen == null }
        assertFalse("EVO stayed unlocked behind the small window", unlockedBehindTheWindow)
    }

    /** Otherwise a private tab's video would still be up after leaving private tabs at their lock. */
    @Test
    fun leavingATabEndsItsFullscreenVideo() {
        load("/video", "Video")
        tapElement("play")
        waitFor("the video to fill the screen") { vm.fullscreen != null }
        openNewTab()
        waitFor("fullscreen to close") { vm.fullscreen == null }
    }

    /** As the launcher icon does. Any other intent would replace the one the activity started with. */
    private fun reopenEvo(waitUntilDrawn: Boolean = true): String {
        val start = SystemClock.uptimeMillis()
        val output = shell(
            "am start ${if (waitUntilDrawn) "-W " else ""}-a android.intent.action.MAIN -c android.intent.category.LAUNCHER " +
                "-n ${activity.packageName}/${MainActivity::class.java.name}",
        )
        return "am start took ${SystemClock.uptimeMillis() - start} ms: ${output.lines().filter { it.isNotBlank() }.joinToString("; ")}"
    }

    private fun shell(command: String): String =
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).executeShellCommand(command)

    /** What Android says when picture-in-picture doesn't give way, for the CI log. */
    private fun recordPictureInPictureState(attempts: List<String>) {
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val app = "Activity destroyed=${activity.isDestroyed}, EVO in picture-in-picture=${activity.inPictureInPicture}, " +
            "Android says ${activity.isInPictureInPictureMode}"
        // Creations, relaunches and windowing changes, as the system logged them.
        val events = shell("logcat -b events -d -v time").lines()
            .filter { "wm_" in it && "in.evorez.browser" in it }
        val tasks = shell("dumpsys activity activities").lines().map { it.trim() }
            .filter { line -> listOf("* Task{", "ResumedActivity").any { it in line } }
        val log = shell("logcat -d -v time -t 3000").lines()
            .filter { line -> listOf("PipTransition", "PipTaskOrganizer", "ANR in", "has died", "FATAL", "elaunch").any { it in line } }
        File(directory, "device-info-pip-api${Build.VERSION.SDK_INT}.txt").writeText(
            (listOf("Picture-in-picture didn't give way.", app) + attempts.take(3) + events.takeLast(25) + tasks.take(8) + log.takeLast(15))
                .joinToString("\n") { it.take(200) }
                .take(9_000) + "\n",
        )
    }

    private fun onMainThread(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private fun mediaNotification(): Notification? =
        activity.getSystemService(NotificationManager::class.java).activeNotifications
            .map { it.notification }
            .firstOrNull { it.channelId == EvoApplication.CHANNEL_MEDIA }

    private fun poll(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 30_000
        while (!condition()) {
            check(SystemClock.uptimeMillis() < deadline) { "Timed out waiting for $what" }
            Thread.sleep(200)
        }
    }

    /** For the record, not a pass or fail: how long a tab preview holds up the main thread. */
    @Test
    fun tabPreviewCaptureTime() {
        load("/article", "The quiet science of tides")
        waitForThumbnail()
        val times = List(5) {
            var micros = 0L
            ui {
                val start = SystemClock.elapsedRealtimeNanos()
                vm.captureThumbnail()
                micros = (SystemClock.elapsedRealtimeNanos() - start) / 1_000
            }
            Thread.sleep(200)
            micros
        }.sorted()
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        File(directory, "device-info-capture-api${Build.VERSION.SDK_INT}.txt")
            .writeText("Tab preview capture: median ${times[2] / 1000.0} ms, slowest ${times.last() / 1000.0} ms\n")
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
    fun undoForClosedTabsIsWithdrawnOnceItCannotWork() {
        load("/home", "EVO test home")
        var offered: String? = null
        var afterNewTab: String? = null
        // In one block, so that the snackbar's own timeout can't clear it first.
        ui {
            vm.closeTab(vm.tabs.value.selectedId!!)
            offered = vm.message?.text
            vm.newTab()
            afterNewTab = vm.message?.text
        }
        assertEquals("Tab closed", offered)
        assertNull(afterNewTab)
    }

    @Test
    fun swipingACarouselCardAwayShowsTheNextOne() {
        ui { vm.closeAll(private = false) }
        load("/card-a", "Card A")
        val first = checkNotNull(vm.tabs.value.selectedId)
        openNewTab()
        load("/card-b", "Card B")
        ui { vm.select(first) }
        ui { container.updateSettings { it.copy(tabOverviewStyle = TabOverviewStyle.CAROUSEL) } }
        try {
            waitFor("the carousel setting") { container.settings.tabOverviewStyle == TabOverviewStyle.CAROUSEL }
            compose.onNodeWithContentDescription("Tabs:", substring = true).performClick()
            waitFor("the cards") {
                compose.onAllNodesWithContentDescription("Card A").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Card A").performTouchInput { swipeUp() }
            waitFor("the card to close") { vm.tabs.value.tabs.none { it.title == "Card A" } }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Card B").assertIsDisplayed()
        } finally {
            ui { container.updateSettings { it.copy(tabOverviewStyle = TabOverviewStyle.GRID) } }
        }
    }

    @Test
    fun tabOverviewSwitchesBetweenTabs() {
        ui { vm.closeAll(private = false) }
        load("/home", "EVO test home")
        waitForThumbnail()
        openNewTab()
        load("/second", "Second page")
        waitForThumbnail()

        compose.onNodeWithContentDescription("Tabs:", substring = true).performClick()
        waitFor("the tab cards") {
            compose.onAllNodesWithContentDescription("EVO test home").fetchSemanticsNodes().isNotEmpty()
        }
        screenshot("11-tabs")
        compose.onAllNodesWithContentDescription("EVO test home").onFirst().performClick()
        waitFor("the first tab") { UrlDisplay.hostLabel(vm.tabs.value.selected?.url.orEmpty()).isNotEmpty() && pageTitle() == "EVO test home" }
    }

    @Test
    fun newTabFromTheOverviewOpensABlankTab() {
        ui {
            vm.closeAll(private = false)
            vm.setPrivateMode(false)
        }
        load("/home", "EVO test home")
        val before = vm.tabs.value.visibleTabs.size
        compose.onNodeWithContentDescription("Tabs:", substring = true).performClick()
        waitForText("Done")
        // Only the overview is composed now, so its + is the one "New tab" node.
        waitFor("the browser to leave the tree") {
            compose.onAllNodesWithContentDescription("Address:", substring = true).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithContentDescription("New tab").performClick()
        waitFor("a new tab from the overview") { vm.tabs.value.visibleTabs.size == before + 1 }
        waitFor("the blank tab to be selected") { UrlDisplay.isNewTab(vm.tabs.value.selected?.url) }
        waitFor("back on the browser") {
            compose.onAllNodesWithContentDescription("Address:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
