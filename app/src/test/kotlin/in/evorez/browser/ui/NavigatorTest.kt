package `in`.evorez.browser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FIX-12 regression coverage: one back action produces exactly one pop.
 * Duplicate dispatches (predictive-back delivery completing while its
 * transition runs, or an arrow tap racing the system callback) must not
 * pop a second screen, and the root Browser can never be popped.
 */
class NavigatorTest {

    private class Fixture {
        var now = 0L
        val nav = Navigator().apply { nowMs = { now } }

        fun push(screen: Screen) = nav.open(screen)
        fun advance(ms: Long) {
            now += ms
        }
    }

    @Test
    fun startsAtBrowserAndRefusesToPopIt() {
        val f = Fixture()
        assertEquals(Screen.Browser, f.nav.current)
        assertFalse(f.nav.back())
        assertEquals(1, f.nav.stack.size)
        assertEquals(Screen.Browser, f.nav.current)
    }

    @Test
    fun openPushesAndBackPopsOnce() {
        val f = Fixture()
        f.push(Screen.Downloads)
        f.push(Screen.Settings(page = "privacy"))
        assertEquals(Screen.Settings(page = "privacy"), f.nav.current)

        assertTrue(f.nav.back())
        assertEquals(Screen.Downloads, f.nav.current)
        assertEquals(2, f.nav.stack.size)
    }

    @Test
    fun duplicateBackWithinGuardWindowIsIgnored() {
        val f = Fixture()
        f.push(Screen.Settings(page = null))
        f.push(Screen.Settings(page = "downloads"))

        assertTrue(f.nav.back())
        // Same gesture delivered twice / rapid second press: no second pop.
        assertFalse(f.nav.back())
        assertEquals(Screen.Settings(page = null), f.nav.current)

        // After the guard window a genuine new back works again.
        f.advance(300)
        assertTrue(f.nav.back())
        assertEquals(Screen.Browser, f.nav.current)
    }

    @Test
    fun popOpenPopWithinGuardWindowStillPops() {
        val f = Fixture()
        f.push(Screen.Settings(page = null))
        assertTrue(f.nav.back())
        // A new push re-arms back immediately (no 250ms dead zone after open).
        f.push(Screen.Downloads)
        assertTrue(f.nav.back())
        assertEquals(Screen.Browser, f.nav.current)
    }

    @Test
    fun repeatedBacksNeverEmptyTheStack() {
        val f = Fixture()
        f.push(Screen.History)
        repeat(10) {
            f.nav.back()
            f.advance(300)
        }
        assertEquals(listOf<Screen>(Screen.Browser), f.nav.stack.toList())
    }

    @Test
    fun openSameScreenTwiceDoesNotStackDuplicates() {
        val f = Fixture()
        f.push(Screen.Downloads)
        f.push(Screen.Downloads)
        f.push(Screen.Tabs(forPane = "left"))
        f.push(Screen.Tabs(forPane = "left"))
        assertEquals(
            listOf<Screen>(Screen.Browser, Screen.Downloads, Screen.Tabs(forPane = "left")),
            f.nav.stack.toList(),
        )
    }

    @Test
    fun homeClearsToBrowserAndArmsTheGuard() {
        val f = Fixture()
        f.push(Screen.Bookmarks)
        f.push(Screen.Privacy)
        f.nav.home()
        assertEquals(listOf<Screen>(Screen.Browser), f.nav.stack.toList())

        // A back racing the home navigation must not pop the Browser.
        assertFalse(f.nav.back())
        assertEquals(Screen.Browser, f.nav.current)
    }
}
