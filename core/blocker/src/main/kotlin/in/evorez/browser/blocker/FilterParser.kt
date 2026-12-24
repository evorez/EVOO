package `in`.evorez.browser.blocker

/** What a list is made of, handed over rule by rule so that no list has to fit in memory as text. */
internal interface RuleSink {
    fun blockHost(host: String)
    fun allowHost(host: String)
    fun block(filter: NetworkFilter)
    fun allow(filter: NetworkFilter)
    fun cosmetic(rule: CosmeticRule)
    fun unsupported()
}

/**
 * Parser for the supported subset of Adblock Plus / uBlock Origin / AdGuard syntax.
 * Anything it cannot honour exactly is counted as unsupported and skipped, never
 * approximated in a way that would block more than the author intended.
 *
 * Lists run to a couple of hundred thousand lines, so each is looked through by hand:
 * on Android every use of a regular expression costs native memory as well.
 *
 * Rules that a `badfilter` names, in [removed] by their signature, are left out.
 */
internal class FilterParser(private val out: RuleSink, private val removed: Set<String> = emptySet()) {
    private val removedPatterns = removed.mapTo(HashSet()) { it.substringBeforeLast('$') }

    fun parse(lines: Sequence<String>) {
        for (raw in lines) parseLine(raw.trim())
    }

    private fun parseLine(line: String) {
        if (line.isEmpty() || line[0] == '!' || line[0] == '[') return
        if (line[0] == '#' && (line.length == 1 || line[1] == ' ')) return // hosts-file comment
        val host = hostsFileName(line)
        if (host != null) {
            if (host != "localhost" && host != "localhost.localdomain" && '.' in host && !isRemoved("||$host^", emptyList())) out.blockHost(host)
            return
        }
        val hash = line.indexOf('#')
        val marker = if (hash >= 0) cosmeticMarker(line, hash) else null
        if (marker != null && hash + marker.length < line.length && isDomainList(line, hash)) {
            parseCosmetic(line.substring(0, hash), marker, line.substring(hash + marker.length))
        } else {
            parseNetwork(line)
        }
    }

    private fun isRemoved(pattern: String, options: List<String>) = pattern in removedPatterns && signature(pattern, options) in removed

    /** The name in a line of a hosts file (`0.0.0.0 host`), or null when it isn't one. */
    private fun hostsFileName(line: String): String? {
        val address = HOSTS_ADDRESSES.firstOrNull { line.startsWith(it) && line.length > it.length && line[it.length].isWhitespace() } ?: return null
        var from = address.length
        while (from < line.length && line[from].isWhitespace()) from++
        var to = from
        while (to < line.length && line[to].let { it in 'A'..'Z' || isHostChar(it) }) to++
        val rest = line.substring(to).trimStart()
        return if (to > from && (rest.isEmpty() || rest[0] == '#')) line.substring(from, to).lowercase() else null
    }

    /** `##`, `#@#`, `#?#`, `#$#`, `#%#` and their combinations, starting at [at]. */
    private fun cosmeticMarker(line: String, at: Int): String? {
        var i = at + 1
        fun skip(c: Char) = (i < line.length && line[i] == c).also { if (it) i++ }
        skip('@')
        if (skip('?')) skip('$') else if (skip('$')) skip('?')
        skip('%')
        return if (i < line.length && line[i] == '#') line.substring(at, i + 1) else null
    }

    /** Whether everything before [end] is nothing, or domains with commas between them. */
    private fun isDomainList(line: String, end: Int): Boolean {
        var length = 0
        for (i in 0 until end) {
            val c = line[i]
            when {
                c == ',' -> if (length == 0) return false else length = 0
                c == '~' && length == 0 -> if (i + 1 == end || line[i + 1] == ',') return false
                c.isWhitespace() || c == '|' || c == '/' || c == '$' || c == '^' || c == '"' -> return false
                else -> length++
            }
        }
        return end == 0 || length > 0
    }

    private fun parseCosmetic(domainList: String, marker: String, selector: String) {
        if (marker != "##" && marker != "#@#") {
            out.unsupported()
            return
        }
        val trimmed = selector.trim()
        // Braces or comments could break out of the injected stylesheet rule.
        if (trimmed.isEmpty() || trimmed.startsWith("+js(") || trimmed.startsWith("^") || trimmed.startsWith("@") ||
            '{' in trimmed || '}' in trimmed || "/*" in trimmed || PROCEDURAL.any { it in trimmed }
        ) {
            out.unsupported()
            return
        }
        val domains = ArrayList<String>()
        val excluded = ArrayList<String>()
        if (domainList.isNotEmpty()) {
            for (d in domainList.lowercase().split(',')) {
                if (d.startsWith("~")) excluded.add(d.substring(1)) else domains.add(d)
            }
        }
        out.cosmetic(CosmeticRule(domains, excluded, trimmed, marker == "#@#"))
    }

    private fun parseNetwork(line: String) {
        var text = line
        val exception = text.startsWith("@@")
        if (exception) text = text.substring(2)

        var options: List<String> = emptyList()
        val dollar = text.lastIndexOf('$')
        if (dollar >= 0 && dollar < text.length - 1 && isOptions(text, dollar + 1)) {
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
                    out.unsupported()
                    return
                }
            }
        }

        // Those were gathered before; see badFilters().
        if (badFilter || removed.isNotEmpty() && isRemoved((if (exception) "@@" else "") + text, options)) return
        if (pageFlags != 0 && !exception) {
            out.unsupported()
            return
        }

        var regex: Regex? = null
        var anchors = 0
        if (text.length > 2 && text.startsWith("/") && text.endsWith("/")) {
            // Untargeted regular expressions would have to run for every request.
            if (domains == null) {
                out.unsupported()
                return
            }
            regex = runCatching {
                Regex(text.substring(1, text.length - 1), if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE))
            }.getOrNull() ?: run {
                out.unsupported()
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
                out.unsupported()
                return
            }
            if (' ' in text) {
                out.unsupported()
                return
            }
        }

        var effectiveTypes = if (types != 0) types else ResourceTypes.DEFAULT
        if (negatedTypes != 0) effectiveTypes = effectiveTypes and negatedTypes.inv()
        if (exception && types == 0 && negatedTypes == 0 && pageFlags == 0) effectiveTypes = ResourceTypes.DEFAULT or ResourceTypes.POPUP
        if (pageFlags != 0 && types == 0) effectiveTypes = 0

        if (anchors == ANCHOR_HOST && regex == null && options.isEmpty() && isPlainHost(text)) {
            val host = text.removeSuffix("^")
            if (exception) out.allowHost(host) else out.blockHost(host)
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
        if (exception) out.allow(filter) else out.block(filter)
    }

    companion object {
        private val HOSTS_ADDRESSES = arrayOf("0.0.0.0", "127.0.0.1", "::1", "::")
        private val PROCEDURAL = listOf(
            ":has-text(", ":contains(", ":-abp-", ":xpath(", ":upward(", ":nth-ancestor(", ":matches-css", ":matches-attr(",
            ":matches-path(", ":min-text-length(", ":watch-attr(", ":remove(", ":remove-attr(", ":remove-class(", ":style(", ":others(",
        )

        /** The rules that `badfilter` lines among [lines] take back, by signature. */
        fun badFilters(lines: Sequence<String>): List<String> = lines.filter { "badfilter" in it && '$' in it }.mapNotNull { raw ->
            val line = raw.trim()
            val dollar = line.lastIndexOf('$')
            if (line.startsWith("!") || !isOptions(line, dollar + 1)) return@mapNotNull null
            val options = line.substring(dollar + 1).split(',')
            if (options.none { it.equals("badfilter", ignoreCase = true) }) null
            else signature(line.substring(0, dollar), options.filterNot { it.equals("badfilter", ignoreCase = true) })
        }.toList()

        private fun signature(pattern: String, options: List<String>) = pattern + options.sorted().joinToString(",", prefix = "$")

        private fun isHostChar(c: Char) = c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '-' || c == '.'

        /** `host.name`, with a `^` after it or not. */
        private fun isPlainHost(text: String): Boolean {
            val end = if (text.endsWith("^")) text.length - 1 else text.length
            var dots = 0
            for (i in 0 until end) {
                val c = text[i]
                if (!isHostChar(c)) return false
                if (c == '.') {
                    if (i == 0 || i == end - 1 || text[i - 1] == '.') return false
                    dots++
                }
            }
            return dots > 0
        }

        /** Whether everything from [start] is options: `name`, `~name` or `name=value`, with commas between. */
        private fun isOptions(text: String, start: Int): Boolean {
            var i = start
            while (true) {
                if (i < text.length && text[i] == '~') i++
                val name = i
                while (i < text.length && text[i].let { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-' }) i++
                if (i == name) return false
                if (i < text.length && text[i] == '=') while (i < text.length && text[i] != ',') i++
                if (i == text.length) return true
                if (text[i] != ',') return false
                i++
            }
        }
    }
}
