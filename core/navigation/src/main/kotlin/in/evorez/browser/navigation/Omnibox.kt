package `in`.evorez.browser.navigation

import `in`.evorez.browser.model.ParsedUrl
import `in`.evorez.browser.model.SearchEngine
import `in`.evorez.browser.model.asciiHost
import `in`.evorez.browser.model.isIpv4
import `in`.evorez.browser.model.isLocalHost
import `in`.evorez.browser.privacy.PublicSuffixList

sealed interface OmniboxResult {
    val url: String

    /** [schemeInferred] is true when the user typed no scheme, so HTTP fallback is reasonable. */
    data class Navigate(override val url: String, val schemeInferred: Boolean = false) : OmniboxResult

    data class Search(val query: String, val engine: SearchEngine, override val url: String) : OmniboxResult

    /** Schemes handled outside the engine (tel:, mailto:, ...), confirmed before launch. */
    data class External(override val url: String) : OmniboxResult

    data class Internal(override val url: String) : OmniboxResult
}

/** Classifies address-bar input. Never turns input into script execution. */
class Omnibox(private val suffixes: PublicSuffixList = PublicSuffixList.bundled) {

    fun classify(raw: String, engines: List<SearchEngine>, defaultEngine: SearchEngine): OmniboxResult? {
        val input = raw.trim()
        if (input.isEmpty()) return null
        fun search(query: String, engine: SearchEngine = defaultEngine) =
            OmniboxResult.Search(query, engine, SearchEngines.searchUrl(engine, query))

        if (input.startsWith("?")) return input.drop(1).trim().let { if (it.isEmpty()) null else search(it) }

        val firstSpace = input.indexOf(' ')
        if (firstSpace > 0) {
            val keyword = input.substring(0, firstSpace)
            val engine = engines.firstOrNull { it.keyword?.equals(keyword, ignoreCase = true) == true }
            val rest = input.substring(firstSpace + 1).trim()
            if (engine != null && rest.isNotEmpty()) return search(rest, engine)
        }

        val scheme = SCHEME.find(input)?.groupValues?.get(1)?.lowercase()
        if (scheme != null) {
            when (scheme) {
                "http", "https" -> {
                    val parsed = ParsedUrl.parse(input)
                    return if (parsed != null && parsed.host.isNotEmpty() && !parsed.host.contains(' ')) {
                        OmniboxResult.Navigate(input.replace(" ", "%20"))
                    } else {
                        search(input)
                    }
                }
                "about" -> return if (input == "about:blank") OmniboxResult.Navigate(input) else search(input)
                "evo" -> return OmniboxResult.Internal(input)
                // Never execute or open these from the address bar.
                "javascript", "data", "file", "content", "vbscript", "blob" -> return search(input)
                "tel", "mailto", "sms", "geo", "market" -> return OmniboxResult.External(input)
            }
            // "localhost:8080" or "example.com:443/x" look like schemes to the regex.
        }

        return classifyHost(input) ?: search(input)
    }

    /** Interprets scheme-less input as a web address, or returns null if it is a query. */
    private fun classifyHost(input: String): OmniboxResult.Navigate? {
        val authorityEnd = input.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val authority = if (authorityEnd >= 0) input.substring(0, authorityEnd) else input
        if (authority.isEmpty() || authority.any { it.isWhitespace() } || '@' in authority) return null

        val host: String
        var port: String? = null
        if (authority.startsWith("[")) {
            val close = authority.indexOf(']')
            if (close < 0) return null
            host = authority.substring(0, close + 1)
            val after = authority.substring(close + 1)
            if (after.isNotEmpty()) {
                if (!after.startsWith(":")) return null
                port = after.substring(1)
            }
        } else {
            val colon = authority.indexOf(':')
            if (colon >= 0) {
                if (authority.indexOf(':', colon + 1) >= 0) return null
                host = authority.substring(0, colon)
                port = authority.substring(colon + 1)
            } else {
                host = authority
            }
        }
        if (port != null && (port.toIntOrNull() ?: -1) !in 1..65535) return null
        if (host.isEmpty()) return null

        val bare = host.removePrefix("[").removeSuffix("]").lowercase().trimEnd('.')
        val isAddress = host.startsWith("[") || isIpv4(bare)
        if (!isAddress && bare != "localhost") {
            if (!bare.contains('.')) return null
            val labels = bare.split('.')
            if (labels.any { l -> l.isEmpty() || l.startsWith('-') || l.endsWith('-') || l.any { !it.isLetterOrDigit() && it != '-' && it != '_' } }) return null
            val ascii = asciiHost(bare)
            val tld = ascii.substringAfterLast('.')
            val known = suffixes.hasKnownSuffix(tld) || isLocalHost(ascii)
            if (!known) return null
        }
        val scheme = if (isLocalHost(bare)) "http" else "https"
        return OmniboxResult.Navigate("$scheme://${input.replace(" ", "%20")}", schemeInferred = true)
    }

    private companion object {
        val SCHEME = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):")
    }
}
