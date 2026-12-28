package `in`.evorez.browser.browser

import `in`.evorez.browser.engine.PageErrorKind

/**
 * Back navigation inside a tab, decided from plain state so the precedence can be
 * unit-tested without an engine session. The ViewModel performs the side effects
 * of the chosen action; [decide] only picks it.
 */
internal enum class BackAction {
    /** An error overlay was dismissed; the page underneath stays. */
    RevealPrevious,

    /** The engine session has its own back history. */
    SessionBack,

    /** The tab was entered from the new-tab page; show that page again. */
    GoHome,

    /** The tab was opened by another app; close it and fall out of EVO. */
    CloseAndLeave,

    /** Close this tab and return to the tab that opened it. */
    CloseToOpener,

    /** Nothing handled Back; Android leaves the app. */
    FallThrough,
}

internal object BackPolicy {

    fun decide(
        revealedPrevious: Boolean,
        hasSession: Boolean,
        sessionCanGoBack: Boolean,
        fromHome: Boolean,
        currentIsNewTab: Boolean,
        fromOutside: Boolean,
        hasOpener: Boolean,
    ): BackAction = when {
        revealedPrevious -> BackAction.RevealPrevious
        hasSession && sessionCanGoBack -> BackAction.SessionBack
        fromHome && !currentIsNewTab -> BackAction.GoHome
        fromOutside -> BackAction.CloseAndLeave
        hasOpener -> BackAction.CloseToOpener
        else -> BackAction.FallThrough
    }

    /** Whether this tab can go back: engine history, or a new-tab page it replaced. */
    fun canGoBackInTab(pageCanGoBack: Boolean, fromHome: Boolean, currentIsNewTab: Boolean): Boolean =
        pageCanGoBack || (fromHome && !currentIsNewTab)

    /**
     * Whether the error being shown is an HTTPS-only block of a link that never
     * loaded, so the previous page is still underneath. URLs are compared after
     * the scheme: the blocked link is http, the page below it https.
     */
    fun isBlockedLink(
        kind: PageErrorKind?,
        shownUrl: String,
        blockedUrl: String?,
        shownHasError: Boolean,
    ): Boolean =
        kind == PageErrorKind.HTTPS_ONLY && !shownHasError && shownUrl.isNotEmpty() &&
            blockedUrl != null && shownUrl.substringAfter("://") != blockedUrl.substringAfter("://")
}
