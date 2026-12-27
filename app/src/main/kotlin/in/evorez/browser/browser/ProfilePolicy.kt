package `in`.evorez.browser.browser

import `in`.evorez.browser.engine.ProfileKind

/** Profile names as stored: trimmed, runs of whitespace collapsed, at most 40 chars. */
internal fun cleanProfileName(name: String): String =
    name.trim().replace(Regex("\\s+"), " ").take(40)

/**
 * The engine profile kind a tab browses in. Private tabs always get the ephemeral
 * profile; without multi-profile support (or for the built-in profile) tabs share
 * the normal store, and a named profile gets its own.
 */
internal fun profileKindForTab(profileId: String, isPrivate: Boolean, profilesSupported: Boolean): ProfileKind = when {
    isPrivate -> ProfileKind.Private
    !profilesSupported || profileId.isEmpty() -> ProfileKind.Normal
    else -> ProfileKind.Named(profileId)
}
