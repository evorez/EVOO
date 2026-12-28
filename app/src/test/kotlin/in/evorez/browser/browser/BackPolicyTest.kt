package `in`.evorez.browser.browser

import `in`.evorez.browser.engine.PageErrorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackPolicyTest {

    private fun decide(
        revealedPrevious: Boolean = false,
        hasSession: Boolean = false,
        sessionCanGoBack: Boolean = false,
        fromHome: Boolean = false,
        currentIsNewTab: Boolean = false,
        fromOutside: Boolean = false,
        hasOpener: Boolean = false,
    ) = BackPolicy.decide(
        revealedPrevious, hasSession, sessionCanGoBack, fromHome, currentIsNewTab, fromOutside, hasOpener,
    )

    @Test
    fun revealedPreviousWinsOverEverything() {
        assertEquals(
            BackAction.RevealPrevious,
            decide(
                revealedPrevious = true, hasSession = true, sessionCanGoBack = true,
                fromHome = true, fromOutside = true, hasOpener = true,
            ),
        )
    }

    @Test
    fun sessionBackOnlyWhenTheSessionCanGoBack() {
        assertEquals(BackAction.SessionBack, decide(hasSession = true, sessionCanGoBack = true, fromHome = true))
        assertEquals(BackAction.GoHome, decide(hasSession = true, sessionCanGoBack = false, fromHome = true))
    }

    @Test
    fun fromHomeNeedsANonNewTabPage() {
        assertEquals(BackAction.GoHome, decide(fromHome = true))
        assertEquals(BackAction.FallThrough, decide(fromHome = true, currentIsNewTab = true))
    }

    @Test
    fun outsideAndOpenerPrecedence() {
        assertEquals(BackAction.CloseAndLeave, decide(fromOutside = true, hasOpener = true))
        assertEquals(BackAction.CloseToOpener, decide(hasOpener = true))
        assertEquals(BackAction.FallThrough, decide())
    }

    @Test
    fun canGoBackInTabCases() {
        assertTrue(BackPolicy.canGoBackInTab(pageCanGoBack = true, fromHome = false, currentIsNewTab = false))
        assertTrue(BackPolicy.canGoBackInTab(pageCanGoBack = false, fromHome = true, currentIsNewTab = false))
        assertFalse(BackPolicy.canGoBackInTab(pageCanGoBack = false, fromHome = true, currentIsNewTab = true))
        assertFalse(BackPolicy.canGoBackInTab(pageCanGoBack = false, fromHome = false, currentIsNewTab = false))
    }

    @Test
    fun blockedLinkCases() {
        // The blocked http link never loaded; the https page is still shown underneath.
        assertTrue(
            BackPolicy.isBlockedLink(
                PageErrorKind.HTTPS_ONLY, "https://example.com/a", "http://example.com/b", shownHasError = false,
            ),
        )
        // Same address after the scheme: the shown page IS the blocked one.
        assertFalse(
            BackPolicy.isBlockedLink(
                PageErrorKind.HTTPS_ONLY, "https://example.com/a", "http://example.com/a", shownHasError = false,
            ),
        )
        // Only an HTTPS-only block leaves the previous page underneath.
        assertFalse(
            BackPolicy.isBlockedLink(
                PageErrorKind.OFFLINE, "https://example.com/a", "http://example.com/b", shownHasError = false,
            ),
        )
        assertFalse(
            BackPolicy.isBlockedLink(null, "https://example.com/a", "http://example.com/b", shownHasError = false),
        )
        // A shown page carrying its own error is not revealable.
        assertFalse(
            BackPolicy.isBlockedLink(
                PageErrorKind.HTTPS_ONLY, "https://example.com/a", "http://example.com/b", shownHasError = true,
            ),
        )
        assertFalse(
            BackPolicy.isBlockedLink(PageErrorKind.HTTPS_ONLY, "", "http://example.com/b", shownHasError = false),
        )
        assertFalse(
            BackPolicy.isBlockedLink(PageErrorKind.HTTPS_ONLY, "https://example.com/a", null, shownHasError = false),
        )
    }
}
