package `in`.evorez.browser.tabs

import org.junit.Assert.assertEquals
import `in`.evorez.browser.model.PerformancePreset
import org.junit.Test

class SuspensionPolicyTest {
    private val now = 10_000_000L
    private fun live(
        id: String, minutesAgo: Int, selected: Boolean = false, playing: Boolean = false,
        pinned: Boolean = false, protected: Boolean = false, downloading: Boolean = false,
    ) = LiveSession(id, now - minutesAgo * 60_000L, selected, playing, pinned, protected, downloading)

    @Test
    fun onlyForgottenTabsGiveUpTheirPage() {
        val tabs = listOf(
            live("old", 6), live("exact", 5), live("recent", 4),
            live("shown", 60, selected = true), live("music", 60, playing = true), live("pinned", 60, pinned = true),
        )
        assertEquals(listOf("old", "exact"), SuspensionPolicy.idle(tabs, now, minutes = 5))
    }

    @Test
    fun idleKeepsProtectedTabs() {
        val tabs = listOf(
            live("pane", 600, protected = true),
            live("forgotten", 600),
        )
        assertEquals(listOf("forgotten"), SuspensionPolicy.idle(tabs, now, minutes = 5))
    }

    @Test
    fun excessComesFromUnprotectedTabsFirst() {
        val tabs = listOf(
            live("pane-earliest", 60, protected = true),
            live("background", 50),
            live("shown", 1, selected = true),
        )
        // Cap of 2 with 3 live: the protected pane stays, the background tab goes.
        assertEquals(listOf("background"), SuspensionPolicy.toSuspend(tabs, maxLive = 2))
    }

    @Test
    fun protectedPanesWinOverTheCap() {
        val tabs = listOf(
            live("pane-a", 60, protected = true),
            live("pane-b", 59, protected = true),
        )
        // Two panes alone exceed a cap of 1, but both stay on screen.
        assertEquals(emptyList<String>(), SuspensionPolicy.toSuspend(tabs, maxLive = 1))
    }

    @Test
    fun zeroMinutesNeverSuspends() {
        assertEquals(emptyList<String>(), SuspensionPolicy.idle(listOf(live("old", 6_000)), now, minutes = 0))
    }

    private fun tab(id: String, lastActiveAt: Long = 0, pinned: Boolean = false) =
        Tab(id = id, url = "https://$id.example", lastActiveAt = lastActiveAt, pinned = pinned)

    @Test
    fun liveSessionsMergesTabActivityAndDeparture() {
        val state = TabsState(
            tabs = listOf(tab("a", lastActiveAt = 100), tab("b", lastActiveAt = 50, pinned = true), tab("c")),
            selectedNormalId = "a",
        )

        val live = SuspensionPolicy.liveSessions(
            state,
            sessionIds = listOf("a", "b", "gone"),
            leftAt = mapOf("a" to 300L, "b" to 10L),
            playingById = { it == "b" },
        )

        // "gone" has no tab and is skipped; "a" counts from when it was left (300 > 100).
        assertEquals(listOf("a", "b"), live.map { it.id })
        assertEquals(300L, live[0].lastActiveAt)
        assertEquals(true, live[0].selected)
        assertEquals(false, live[0].playingMedia)
        assertEquals(50L, live[1].lastActiveAt)
        assertEquals(true, live[1].playingMedia)
        assertEquals(true, live[1].pinned)
    }

    @Test
    fun liveSessionsOnlyIncludesGivenSessionIds() {
        val state = TabsState(tabs = listOf(tab("a"), tab("b")))

        val live = SuspensionPolicy.liveSessions(state, listOf("b"), emptyMap(), playingById = { false })

        assertEquals(listOf("b"), live.map { it.id })
        assertEquals(false, live[0].selected)
    }
    // FIX-14: a tab mid-read for a download is never suspended under it.
    @Test
    fun idleKeepsDownloadingTabs() {
        val tabs = listOf(
            live("saving", 600, downloading = true),
            live("forgotten", 600),
        )
        assertEquals(listOf("forgotten"), SuspensionPolicy.idle(tabs, now, minutes = 5))
    }

    @Test
    fun excessCapKeepsDownloadingTabs() {
        val tabs = listOf(
            live("saving", 600, downloading = true),
            live("clickbait", 600),
            live("also-old", 900),
        )
        // Cap of 1: both disposable tabs go, the downloading one stays.
        assertEquals(setOf("clickbait", "also-old"), SuspensionPolicy.toSuspend(tabs, maxLive = 1).toSet())
    }

    @Test
    fun liveSessionsFlagsDownloadingTabs() {
        val state = TabsState(
            tabs = listOf(Tab("a", "https://a.example"), Tab("b", "https://b.example")),
            selectedNormalId = "a",
        )
        val live = SuspensionPolicy.liveSessions(
            state, listOf("a", "b"), emptyMap(), { false }, downloadingById = { it == "b" },
        )
        assertEquals(false, live.first { it.id == "a" }.downloading)
        assertEquals(true, live.first { it.id == "b" }.downloading)
    }

    // EVO2-05: the live-session cap scales with the device memory class.
    @Test
    fun capScalesWithMemoryClass() {
        assertEquals(4, SuspensionPolicy.maxLiveSessions(PerformancePreset.BATTERY_SAVER, 256))
        assertEquals(2, SuspensionPolicy.maxLiveSessions(PerformancePreset.BATTERY_SAVER, 128))
        assertEquals(6, SuspensionPolicy.maxLiveSessions(PerformancePreset.BATTERY_SAVER, 512))
        assertEquals(8, SuspensionPolicy.maxLiveSessions(PerformancePreset.BALANCED, 256))
        assertEquals(12, SuspensionPolicy.maxLiveSessions(PerformancePreset.HIGH, 256))
        assertEquals(18, SuspensionPolicy.maxLiveSessions(PerformancePreset.HIGH, 768))
    }

    // EVO2-05: excess comes from forgotten tabs first, then pinned, then recent.
    @Test
    fun excessPrefersForgottenOverPinnedOverRecent() {
        val tabs = listOf(
            live("recent", 1),
            live("pinned", 60, pinned = true),
            live("forgotten", 120),
            live("shown", 1, selected = true),
        )
        // Cap of 2 with 4 live: the forgotten tab and the pinned tab go;
        // the tab used a minute ago stays loaded longest.
        assertEquals(listOf("forgotten", "pinned"), SuspensionPolicy.toSuspend(tabs, maxLive = 2, now = now))
    }

}
