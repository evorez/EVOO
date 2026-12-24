package `in`.evorez.browser.navigation

import `in`.evorez.browser.model.ParsedUrl
import `in`.evorez.browser.model.isIpv4
import java.net.IDN

/** Internal page shown for a fresh tab. It is rendered natively, never loaded by the engine. */
const val NEW_TAB_URL = "evo://newtab"

object UrlDisplay {
    fun isNewTab(url: String?): Boolean = url.isNullOrEmpty() || url == NEW_TAB_URL || url == "about:blank"

    /** Short label for the collapsed address pill: the host without "www.". */
    fun hostLabel(url: String): String {
        if (isNewTab(url)) return ""
        val parsed = ParsedUrl.parse(url) ?: return url
        if (!parsed.isWeb) return parsed.scheme + ":"
        val host = parsed.host.removePrefix("www.")
        return safeUnicode(host)
    }

    /**
     * Shows internationalised hosts in Unicode only when every label uses a single
     * script, otherwise keeps punycode to avoid homograph spoofing.
     */
    fun safeUnicode(asciiHost: String): String {
        if (!asciiHost.contains("xn--") || isIpv4(asciiHost)) return asciiHost
        val unicode = runCatching { IDN.toUnicode(asciiHost) }.getOrNull() ?: return asciiHost
        val singleScript = unicode.split('.').all { label ->
            label.codePoints().toArray()
                .filter { Character.isLetter(it) }
                .map { Character.UnicodeScript.of(it) }
                .distinct().size <= 1
        }
        val latinLookalikes = unicode.split('.').any { label ->
            label.isNotEmpty() && label.all { it in "асеорхуіјѕ" }
        }
        return if (singleScript && !latinLookalikes) unicode else asciiHost
    }

    /** Title fallback for tabs and history. */
    fun titleOr(title: String?, url: String): String = when {
        !title.isNullOrBlank() && title != url -> title
        isNewTab(url) -> "New Tab"
        else -> hostLabel(url).ifEmpty { url }
    }
}
