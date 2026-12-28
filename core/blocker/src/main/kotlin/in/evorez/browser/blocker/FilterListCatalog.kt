package `in`.evorez.browser.blocker

/**
 * Lists offered in the UI. Third-party lists are downloaded from their official
 * publishers at runtime and are not bundled with the app; the built-in EVO rules
 * always work, even before anything has downloaded.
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
        FilterListInfo(BASELINE, "EVO Ad Blocker", "Built-in EVO rules that work offline", null, BlockCategory.ADS),
        FilterListInfo("easylist", "EasyList", "Primary ad-blocking list", "https://easylist.to/easylist/easylist.txt", BlockCategory.ADS, fallbackUrl = "https://easylist-downloads.adblockplus.org/easylist.txt"),
        FilterListInfo("easyprivacy", "EasyPrivacy", "Trackers and analytics", "https://easylist.to/easylist/easyprivacy.txt", BlockCategory.TRACKERS, fallbackUrl = "https://easylist-downloads.adblockplus.org/easyprivacy.txt"),
        FilterListInfo("adguard-base", "AdGuard Base", "Ads, alternative to EasyList", "https://filters.adtidy.org/extension/ublock/filters/2.txt", BlockCategory.ADS, fallbackUrl = "https://filters.adtidy.org/windows/filters/2.txt"),
        FilterListInfo("adguard-tracking", "AdGuard Tracking Protection", "Trackers and web analytics", "https://filters.adtidy.org/extension/ublock/filters/3.txt", BlockCategory.TRACKERS, fallbackUrl = "https://filters.adtidy.org/windows/filters/3.txt"),
        FilterListInfo("adguard-mobile", "AdGuard Mobile Ads", "Mobile-specific ads", "https://filters.adtidy.org/extension/ublock/filters/11.txt", BlockCategory.ADS, fallbackUrl = "https://filters.adtidy.org/windows/filters/11.txt"),
        FilterListInfo("indian", "IndianList", "Regional: Indian languages", "https://easylist-downloads.adblockplus.org/indianlist.txt", BlockCategory.ADS),
        FilterListInfo("german", "EasyList Germany", "Regional: German", "https://easylist.to/easylistgermany/easylistgermany.txt", BlockCategory.ADS),
        FilterListInfo("french", "Liste FR", "Regional: French", "https://easylist-downloads.adblockplus.org/liste_fr.txt", BlockCategory.ADS),
        FilterListInfo("spanish", "EasyList Spanish", "Regional: Spanish", "https://easylist-downloads.adblockplus.org/easylistspanish.txt", BlockCategory.ADS),
        FilterListInfo("chinese", "EasyList China", "Regional: Chinese", "https://easylist-downloads.adblockplus.org/easylistchina.txt", BlockCategory.ADS),
        FilterListInfo("russian", "RU AdList", "Regional: Russian and Ukrainian", "https://easylist-downloads.adblockplus.org/advblock.txt", BlockCategory.ADS),
        FilterListInfo("arabic", "Liste AR", "Regional: Arabic", "https://easylist-downloads.adblockplus.org/Liste_AR.txt", BlockCategory.ADS),
    )

    fun byId(id: String): FilterListInfo? = lists.firstOrNull { it.id == id }

    /** The bundled baseline, split so ads and trackers are counted separately. */
    fun bundledSources(): List<FilterSource> = listOf(
        FilterSource("$BASELINE-ads", BlockCategory.ADS, resourceLines("/evo/baseline-ads.txt")),
        FilterSource("$BASELINE-trackers", BlockCategory.TRACKERS, resourceLines("/evo/baseline-trackers.txt")),
    )

    private fun resourceLines(path: String): Sequence<String> {
        val stream = requireNotNull(FilterListCatalog::class.java.getResourceAsStream(path)) { "Missing $path" }
        return stream.bufferedReader().use { it.readLines() }.asSequence()
    }
}
