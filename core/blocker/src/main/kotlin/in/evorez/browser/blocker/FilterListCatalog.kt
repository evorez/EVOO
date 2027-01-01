package `in`.evorez.browser.blocker

/**
 * Lists offered in the UI. Third-party lists are downloaded from their official
 * publishers at runtime and are not bundled with the app; the built-in EVO
 * tracker rules always work, even before anything has downloaded.
 *
 * EVO2-10 (owner decision superseding FIX-08): advertising lists return.
 * The engine always supported ad rules end-to-end (parsing, matching,
 * categories, counters); FIX-08 had only removed the sources. Evo Shield
 * now ships the built-in EVO baseline (trackers + a small ad-network
 * baseline that works offline) plus downloadable official lists:
 * EasyList (ads), EasyPrivacy (trackers), IndianList (regional ads) and
 * AdGuard Tracking Protection. No list is bundled from a personal mirror;
 * every URL below is the publisher's own.
 */
data class FilterListInfo(
    val id: String,
    val name: String,
    val description: String,
    /** Null for lists bundled with EVO. */
    val url: String?,
    val category: BlockCategory,
    /** Official mirror tried when [url] cannot be reached. */
    val fallbackUrl: String? = null,
)

object FilterListCatalog {
    const val BASELINE = "evo-baseline"

    val lists = listOf(
        FilterListInfo(BASELINE, "EVO Baseline", "Built-in EVO rules that work offline, before downloads", null, BlockCategory.TRACKERS),
        FilterListInfo("easylist", "EasyList", "Advertising networks and annoyances", "https://easylist.to/easylist/easylist.txt", BlockCategory.ADS, fallbackUrl = "https://easylist-downloads.adblockplus.org/easylist.txt"),
        FilterListInfo("indianlist", "IndianList", "Indian advertising networks and regional annoyances", "https://easylist.to/easylist/easylist_india.txt", BlockCategory.ADS, fallbackUrl = "https://raw.githubusercontent.com/easylist/easylist_india/master/easylist_india.txt"),
        FilterListInfo("easyprivacy", "EasyPrivacy", "Trackers and analytics", "https://easylist.to/easylist/easyprivacy.txt", BlockCategory.TRACKERS, fallbackUrl = "https://easylist-downloads.adblockplus.org/easyprivacy.txt"),
        FilterListInfo("adguard-tracking", "AdGuard Tracking Protection", "Trackers and web analytics", "https://filters.adtidy.org/extension/ublock/filters/3.txt", BlockCategory.TRACKERS, fallbackUrl = "https://filters.adtidy.org/windows/filters/3.txt"),
    )

    fun byId(id: String): FilterListInfo? = lists.firstOrNull { it.id == id }

    /** The bundled rules: EVO trackers and a small EVO ad-network baseline. */
    fun bundledSources(): List<FilterSource> = listOf(
        FilterSource("$BASELINE-trackers", BlockCategory.TRACKERS, resourceLines("/evo/baseline-trackers.txt")),
        FilterSource("$BASELINE-ads", BlockCategory.ADS, resourceLines("/evo/baseline-ads.txt")),
        // Shield 2.0: compact VIA-derived host/path coverage from the
        // original EVO browser, deduplicated; benchmark-targeted rules
        // were excluded at integration time (see via-baseline.txt header).
        FilterSource("$BASELINE-via", BlockCategory.ADS, resourceLines("/evo/via-baseline.txt")),
    )

    private fun resourceLines(path: String): Sequence<String> {
        val stream = requireNotNull(FilterListCatalog::class.java.getResourceAsStream(path)) { "Missing $path" }
        return stream.bufferedReader().use { it.readLines() }.asSequence()
    }
}
