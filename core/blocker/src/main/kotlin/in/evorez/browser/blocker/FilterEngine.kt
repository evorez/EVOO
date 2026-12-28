package `in`.evorez.browser.blocker

import `in`.evorez.browser.model.ParsedUrl
import `in`.evorez.browser.model.hostMatches
import `in`.evorez.browser.privacy.PublicSuffixList

data class FilterSource(val id: String, val category: BlockCategory, val lines: Sequence<String>)

data class BlockedMatch(val category: BlockCategory)

data class PageCosmetics(val disabled: Boolean, val genericDisabled: Boolean, val selectors: List<String>, val genericExceptions: List<String>)

/**
 * Immutable, thread-safe matching engine compiled from filter lists. Build it off the
 * main thread and swap the reference atomically when lists change.
 */
class FilterEngine private constructor(
    private val blocks: FilterIndex,
    private val allows: FilterIndex,
    private val pageAllows: List<NetworkFilter>,
    val cosmetics: CosmeticIndex,
    private val suffixes: PublicSuffixList,
    val statsBySource: Map<String, ParseStats>,
) {
    val networkRuleCount: Int get() = blocks.size + allows.size + pageAllows.size

    /**
     * Unique rules really enforced — duplicates across lists counted once.
     * This (not the sum of downloaded lines) is the number the UI may show
     * as "active rules"; a rule count is a coverage fact, not a score.
     */
    val activeRuleCount: Int get() = networkRuleCount + cosmetics.size

    private fun prepare(url: String, pageUrl: String?, types: Int): PreparedRequest? {
        val parsed = ParsedUrl.parse(url) ?: return null
        if (parsed.host.isEmpty()) return null
        val lower = url.lowercase()
        val hostStart = lower.indexOf(parsed.host, lower.indexOf("//") + 2)
        if (hostStart < 0) return null
        val pageHost = pageUrl?.let { ParsedUrl.parse(it)?.host }?.takeIf { it.isNotEmpty() }
        val thirdParty = pageHost != null && suffixes.isThirdParty(parsed.host, pageHost)
        return PreparedRequest(lower, url, parsed.host, hostStart, pageHost, types, thirdParty)
    }

    private fun domainMatches(host: String, domain: String) =
        if (domain.endsWith(".*")) entityMatches(suffixes, host, domain) else hostMatches(host, domain)

    private fun accepts(request: PreparedRequest): (NetworkFilter) -> Boolean = accept@{ filter ->
        val page = request.pageHost
        filter.domains?.let { list -> if (page == null || list.none { domainMatches(page, it) }) return@accept false }
        filter.excludedDomains?.let { list -> if (page != null && list.any { domainMatches(page, it) }) return@accept false }
        filter.denyAllow?.let { list -> if (list.any { domainMatches(request.host, it) }) return@accept false }
        true
    }

    /** True when a `@@...$document` exception disables blocking for the whole page. */
    fun isPageAllowed(pageUrl: String): Boolean = pageFlagMatches(pageUrl) { it.types and ResourceTypes.DOCUMENT != 0 }

    private fun pageFlagMatches(pageUrl: String, wanted: (NetworkFilter) -> Boolean): Boolean {
        val request = prepare(pageUrl, pageUrl, ResourceTypes.DOCUMENT) ?: return false
        val accept = accepts(request)
        return pageAllows.any { filter ->
            wanted(filter) && accept(filter) &&
                (filter.regex?.containsMatchIn(pageUrl) ?: PatternMatcher.matches(request.url, request.hostStart, request.host.length, filter))
        }
    }

    /** Decides whether a request made by [pageUrl] should be blocked. Returns null to allow. */
    fun match(url: String, pageUrl: String?, types: Int): BlockedMatch? {
        val request = prepare(url, pageUrl, types) ?: return null
        val accept = accepts(request)
        val block = blocks.match(request, accept) ?: return null
        if (!block.important && allows.match(request, accept) != null) return null
        if (pageUrl != null && isPageAllowed(pageUrl)) return null
        return BlockedMatch(block.category)
    }

    /** Popup protection for windows opened by [openerUrl]. */
    fun matchPopup(url: String, openerUrl: String?): BlockedMatch? = match(url, openerUrl, ResourceTypes.POPUP)

    fun cosmeticsFor(pageUrl: String): PageCosmetics {
        val host = ParsedUrl.parse(pageUrl)?.host.orEmpty()
        if (host.isEmpty() || pageFlagMatches(pageUrl) { it.pageFlags and PAGE_ELEMHIDE != 0 || it.types and ResourceTypes.DOCUMENT != 0 }) {
            return PageCosmetics(disabled = true, genericDisabled = true, emptyList(), emptyList())
        }
        val genericDisabled = pageFlagMatches(pageUrl) { it.pageFlags and PAGE_GENERICHIDE != 0 }
        return PageCosmetics(false, genericDisabled, cosmetics.selectorsFor(host), cosmetics.genericExceptionsFor(host))
    }

    companion object {
        /** Identity of a rule for dedup: pattern, anchors, types, parties, domains, flags. */
        private fun signature(filter: NetworkFilter): String = buildString {
            filter.segments.forEach { append(it).append('\u0001') }
            append('\u0002').append(filter.anchors).append(',').append(filter.types).append(',').append(filter.party)
            append(',').append(filter.important).append(',').append(filter.matchCase)
            filter.domains?.forEach { append('\u0003').append(it) }
            filter.excludedDomains?.forEach { append('\u0004').append(it) }
            filter.denyAllow?.forEach { append('\u0005').append(it) }
            filter.regex?.let { append('\u0006').append(it.pattern) }
        }

        private fun entityMatches(suffixes: PublicSuffixList, host: String, entity: String): Boolean {
            val name = entity.removeSuffix(".*")
            val base = host.removeSuffix("." + suffixes.publicSuffix(host))
            return base == name || base.endsWith(".$name")
        }

        fun empty(suffixes: PublicSuffixList = PublicSuffixList.bundled) = build(emptyList(), suffixes)

        fun build(sources: List<FilterSource>, suffixes: PublicSuffixList = PublicSuffixList.bundled): FilterEngine {
            val parsed = sources.map { it to FilterParser.parse(it.lines) }
            val badFilters = parsed.flatMapTo(HashSet()) { it.second.badFilters }
            val blocks = FilterIndex()
            val allows = FilterIndex()
            val pageAllows = ArrayList<NetworkFilter>()
            // Identical rules appear in several lists (EasyList inside AdGuard
            // Base, …). Enforcing each copy wastes memory and inflates every
            // published count, so build-time dedup keeps only the first copy —
            // per-source *parsed* stats below still count what was downloaded.
            val seenBlocks = HashSet<String>()
            val seenAllows = HashSet<String>()
            val seenPageAllows = HashSet<String>()
            val cosmetics = ArrayList<CosmeticRule>()
            val stats = LinkedHashMap<String, ParseStats>()
            for ((source, result) in parsed) {
                var network = 0
                result.hosts.filterNot { it.second in badFilters }.forEach { blocks.addHost(it.first, source.category); network++ }
                result.allowedHosts.filterNot { it.second in badFilters }.forEach { allows.addHost(it.first, source.category); network++ }
                result.blocks.filterNot { it.second in badFilters }.forEach { (filter, _) ->
                    filter.category = source.category
                    if (seenBlocks.add(signature(filter))) blocks.add(filter)
                    network++
                }
                result.allows.filterNot { it.second in badFilters }.forEach { (filter, _) ->
                    val sig = signature(filter)
                    if ((filter.pageFlags != 0 || filter.types and ResourceTypes.DOCUMENT != 0) && seenPageAllows.add(sig)) {
                        pageAllows.add(filter)
                    }
                    if (filter.types and ResourceTypes.DOCUMENT.inv() != 0 && seenAllows.add(sig)) allows.add(filter)
                    network++
                }
                cosmetics.addAll(result.cosmetics)
                stats[source.id] = ParseStats(network, result.cosmetics.size, result.unsupported)
            }
            return FilterEngine(
                blocks, allows, pageAllows,
                CosmeticIndex.build(cosmetics) { host, entity -> entityMatches(suffixes, host, entity) },
                suffixes, stats,
            )
        }
    }
}
