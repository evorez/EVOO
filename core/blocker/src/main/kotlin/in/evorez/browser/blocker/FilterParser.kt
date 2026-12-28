package `in`.evorez.browser.blocker

/**
 * Parser for the supported subset of Adblock Plus / uBlock Origin / AdGuard syntax.
 * Anything it cannot honour exactly is counted as unsupported and skipped, never
 * approximated in a way that would block more than the author intended.
 */
internal object FilterParser {
    class Parsed {
        val hosts = ArrayList<Pair<String, String>>() // host to signature
        val allowedHosts = ArrayList<Pair<String, String>>()
        val blocks = ArrayList<Pair<NetworkFilter, String>>()
        val allows = ArrayList<Pair<NetworkFilter, String>>()
        val cosmetics = ArrayList<CosmeticRule>()
        val badFilters = HashSet<String>()
        var unsupported = 0
    }

    private val COSMETIC = Regex("^((?:~?[^\\s,#|/$^\"]+(?:,~?[^\\s,#|/$^\"]+)*)?)(#@?\\??\\$?%?#|#@?\\$\\?#)(.+)$")
    private val HOSTS_LINE = Regex("^(?:0\\.0\\.0\\.0|127\\.0\\.0\\.1|::1?)\\s+([A-Za-z0-9_.-]+)\\s*(?:#.*)?$")
    private val OPTIONS = Regex("^~?[A-Za-z0-9_-]+(=[^,]*)?(,~?[A-Za-z0-9_-]+(=[^,]*)?)*$")
    private val PLAIN_HOST = Regex("^[a-z0-9_-]+(\\.[a-z0-9_-]+)+\\^?$")
    private val PROCEDURAL = listOf(
        ":has-text(", ":contains(", ":-abp-", ":xpath(", ":upward(", ":nth-ancestor(", ":matches-css", ":matches-attr(",
        ":matches-path(", ":min-text-length(", ":watch-attr(", ":remove(", ":remove-attr(", ":remove-class(", ":style(", ":others(",
    )

    fun parse(lines: Sequence<String>, into: Parsed = Parsed()): Parsed {
        for (raw in lines) parseLine(raw.trim(), into)
        return into
    }

    private fun parseLine(line: String, out: Parsed) {
        if (line.isEmpty() || line.startsWith("!") || line.startsWith("[")) return
        if (line.startsWith("# ") || line == "#") return // hosts-file comment
        HOSTS_LINE.matchEntire(line)?.let { match ->
            val host = match.groupValues[1].lowercase()
            if (host != "localhost" && host != "localhost.localdomain" && host.contains('.')) out.hosts.add(host to "||$host^")
            return
        }
        val cosmetic = COSMETIC.matchEntire(line)
        if (cosmetic != null) {
            parseCosmetic(cosmetic.groupValues[1], cosmetic.groupValues[2], cosmetic.groupValues[3], out)
        } else {
            parseNetwork(line, out)
        }
    }

    private fun parseCosmetic(domainList: String, marker: String, selector: String, out: Parsed) {
        if (marker != "##" && marker != "#@#") {
            out.unsupported++
            return
        }
        val trimmed = selector.trim()
        // Braces or comments could break out of the injected stylesheet rule.
        if (trimmed.isEmpty() || trimmed.startsWith("+js(") || trimmed.startsWith("^") || trimmed.startsWith("@") ||
            '{' in trimmed || '}' in trimmed || "/*" in trimmed || PROCEDURAL.any { it in trimmed }
        ) {
            out.unsupported++
            return
        }
        val domains = ArrayList<String>()
        val excluded = ArrayList<String>()
        if (domainList.isNotEmpty()) {
            for (d in domainList.lowercase().split(',')) {
                if (d.startsWith("~")) excluded.add(d.substring(1)) else domains.add(d)
            }
        }
        out.cosmetics.add(CosmeticRule(domains, excluded, trimmed, marker == "#@#"))
    }

    private fun parseNetwork(line: String, out: Parsed) {
        var text = line
        val exception = text.startsWith("@@")
        if (exception) text = text.substring(2)

        var options: List<String> = emptyList()
        val dollar = text.lastIndexOf('$')
        if (dollar >= 0 && dollar < text.length - 1 && OPTIONS.matches(text.substring(dollar + 1))) {
            options = text.substring(dollar + 1).split(',')
            text = text.substring(0, dollar)
        }

        var types = 0
        var negatedTypes = 0
        var party = PARTY_ANY
        var important = false
        var matchCase = false
        var badFilter = false
        var pageFlags = 0
        var domains: MutableList<String>? = null
        var excluded: MutableList<String>? = null
        var denyAllow: List<String>? = null

        for (option in options) {
            val negated = option.startsWith("~")
            val name = option.removePrefix("~").substringBefore('=').lowercase()
            val value = option.substringAfter('=', "")
            val type = ResourceTypes.forOption(name)
            when {
                type != null -> if (negated) negatedTypes = negatedTypes or type else types = types or type
                name == "third-party" || name == "3p" -> party = if (negated) PARTY_FIRST else PARTY_THIRD
                name == "first-party" || name == "1p" -> party = if (negated) PARTY_THIRD else PARTY_FIRST
                name == "important" -> important = true
                name == "match-case" -> matchCase = true
                name == "badfilter" -> badFilter = true
                name == "all" -> types = types or ResourceTypes.DEFAULT or ResourceTypes.DOCUMENT or ResourceTypes.POPUP
                name == "elemhide" || name == "ehide" -> pageFlags = pageFlags or PAGE_ELEMHIDE
                name == "generichide" || name == "ghide" -> pageFlags = pageFlags or PAGE_GENERICHIDE
                name == "domain" || name == "from" -> for (d in value.lowercase().split('|')) {
                    if (d.isEmpty()) continue
                    if (d.startsWith("~")) (excluded ?: ArrayList<String>().also { excluded = it }).add(d.substring(1))
                    else (domains ?: ArrayList<String>().also { domains = it }).add(d)
                }
                name == "denyallow" -> denyAllow = value.lowercase().split('|').filter { it.isNotEmpty() }
                else -> {
                    out.unsupported++
                    return
                }
            }
        }

        val signature = (if (exception) "@@" else "") + text + options.filter { it != "badfilter" }.sorted().joinToString(",", prefix = "$")
        if (badFilter) {
            out.badFilters.add(signature)
            return
        }
        if (pageFlags != 0 && !exception) {
            out.unsupported++
            return
        }

        var regex: Regex? = null
        var anchors = 0
        if (text.length > 2 && text.startsWith("/") && text.endsWith("/")) {
            // Untargeted regular expressions would have to run for every request.
            if (domains == null) {
                out.unsupported++
                return
            }
            regex = runCatching {
                Regex(text.substring(1, text.length - 1), if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE))
            }.getOrNull() ?: run {
                out.unsupported++
                return
            }
            text = ""
        } else {
            if (!matchCase) text = text.lowercase()
            if (text.startsWith("||")) {
                anchors = ANCHOR_HOST
                text = text.substring(2)
            } else if (text.startsWith("|")) {
                anchors = ANCHOR_START
                text = text.substring(1)
            }
            if (text.endsWith("|")) {
                anchors = anchors or ANCHOR_END
                text = text.dropLast(1)
            }
            while (text.startsWith("*")) {
                text = text.substring(1)
                anchors = anchors and (ANCHOR_START or ANCHOR_HOST).inv()
            }
            while (text.endsWith("*")) {
                text = text.dropLast(1)
                anchors = anchors and ANCHOR_END.inv()
            }
            if (text.isEmpty() && domains == null && types == 0 && !exception) {
                out.unsupported++
                return
            }
            if (' ' in text) {
                out.unsupported++
                return
            }
        }

        var effectiveTypes = if (types != 0) types else ResourceTypes.DEFAULT
        if (negatedTypes != 0) effectiveTypes = effectiveTypes and negatedTypes.inv()
        if (exception && types == 0 && negatedTypes == 0 && pageFlags == 0) effectiveTypes = ResourceTypes.DEFAULT or ResourceTypes.POPUP
        if (pageFlags != 0 && types == 0) effectiveTypes = 0

        val isPlainHost = anchors == ANCHOR_HOST && regex == null && PLAIN_HOST.matches(text)
        if (isPlainHost && options.isEmpty()) {
            val host = text.removeSuffix("^")
            (if (exception) out.allowedHosts else out.hosts).add(host to signature)
            return
        }

        val filter = NetworkFilter(
            segments = if (regex != null) emptyArray() else text.split('*').filter { it.isNotEmpty() }.toTypedArray(),
            anchors = anchors,
            types = effectiveTypes,
            party = party,
            domains = domains?.toTypedArray(),
            excludedDomains = excluded?.toTypedArray(),
            denyAllow = denyAllow?.toTypedArray(),
            important = important,
            matchCase = matchCase,
            regex = regex,
            pageFlags = pageFlags,
        )
        (if (exception) out.allows else out.blocks).add(filter to signature)
    }
}

/** Whether [line] is a rule EVO can honour exactly; blanks and comments count as fine. */
fun isSupportedFilterRule(line: String): Boolean {
    val trimmed = line.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("!")) return true
    return FilterParser.parse(sequenceOf(trimmed)).unsupported == 0
}
