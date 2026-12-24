package `in`.evorez.browser.browser

import `in`.evorez.browser.engine.ProfileKind

/**
 * The two browsing profiles. Personal is WebView's default profile; Stealth runs
 * on a named androidx.webkit profile with its own cookies, web storage and cache
 * directories, so the two never share a jar, a byte of storage or a cache entry.
 * A tab belongs to exactly one profile at a time ([Tab.isPrivate][in.evorez.browser.tabs.Tab.isPrivate]
 * is the stealth flag) and can be bridged across with
 * [BrowserViewModel.moveTabToOtherProfile].
 */
object ProfileManager {
    const val PROFILE_PERSONAL = "personal"
    const val PROFILE_STEALTH = "stealth"

    /** The engine profile a tab runs in: Personal tabs are NORMAL, stealth tabs PRIVATE. */
    fun kind(isPrivate: Boolean): ProfileKind = if (isPrivate) ProfileKind.PRIVATE else ProfileKind.NORMAL

    /** The profile's stable name, for messages, logs and any future per-profile settings. */
    fun name(kind: ProfileKind): String = when (kind) {
        ProfileKind.NORMAL -> PROFILE_PERSONAL
        ProfileKind.PRIVATE -> PROFILE_STEALTH
    }

    fun name(isPrivate: Boolean): String = name(kind(isPrivate))

    /** What the user sees in the tab overview and menus. */
    fun label(isPrivate: Boolean): String = if (isPrivate) "Stealth" else "Personal"

    /** The profile a tab would move to: "Move to Stealth" from Personal, and back. */
    fun otherLabel(isPrivate: Boolean): String = label(!isPrivate)
}
