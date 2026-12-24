package `in`.evorez.browser.tabs

import org.junit.Assert.assertEquals
import org.junit.Test

class SuspensionPolicyTest {
    private val now = 10_000_000L
    private fun live(id: String, minutesAgo: Int, selected: Boolean = false, playing: Boolean = false, pinned: Boolean = false) =
        LiveSession(id, now - minutesAgo * 60_000L, selected, playing, pinned)

    @Test
    fun onlyForgottenTabsGiveUpTheirPage() {
        val tabs = listOf(
            live("old", 6), live("exact", 5), live("recent", 4),
            live("shown", 60, selected = true), live("music", 60, playing = true), live("pinned", 60, pinned = true),
        )
        assertEquals(listOf("old", "exact"), SuspensionPolicy.idle(tabs, now, minutes = 5))
    }

    @Test
    fun zeroMinutesNeverSuspends() {
        assertEquals(emptyList<String>(), SuspensionPolicy.idle(listOf(live("old", 6_000)), now, minutes = 0))
    }
}
