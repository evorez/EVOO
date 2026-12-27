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
        ) { it == "b" }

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

        val live = SuspensionPolicy.liveSessions(state, listOf("b"), emptyMap()) { false }

        assertEquals(listOf("b"), live.map { it.id })
        assertEquals(false, live[0].selected)
    }
}
