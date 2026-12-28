package `in`.evorez.browser.navigation

import `in`.evorez.browser.model.ParsedUrl

enum class SchemeAction {
    /** Load in the rendering engine. */
    LOAD,
    /** Ask the user, then hand off to another app. */
    EXTERNAL,
    /** Refuse: local files, content providers and script URLs from web pages. */
    BLOCK,
}

object ExternalSchemes {
    private val loadable = setOf("http", "https", "about", "blob", "data")
    private val blocked = setOf("file", "content", "javascript", "vbscript", "res", "android_asset", "jar")

    /** How to treat a navigation requested by web content. */
    fun classify(url: String, isMainFrame: Boolean): SchemeAction {
        // No recognisable scheme: never load it as a top-level page.
        val scheme = ParsedUrl.parse(url)?.scheme
            ?: return if (isMainFrame) SchemeAction.BLOCK else SchemeAction.LOAD
        return when {
            scheme in blocked -> SchemeAction.BLOCK
            // Top-level data: navigations are a classic phishing vector.
            scheme == "data" && isMainFrame -> SchemeAction.BLOCK
            scheme in loadable -> SchemeAction.LOAD
            else -> SchemeAction.EXTERNAL
        }
    }
}
