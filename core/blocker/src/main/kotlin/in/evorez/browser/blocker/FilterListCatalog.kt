package `in`.evorez.browser.blocker

/**
 * Lists offered in the UI. Third-party lists are downloaded from their official
 * publishers at runtime and are not bundled with the app.
 */
data class FilterListInfo(
    val id: String,
    val name: String,
    val description: String,
    /** Null for lists bundled with EVO. */
    val url: String?,
    val category: BlockCategory,
    val license: String,
    /** The same list elsewhere, for networks that can't reach its publisher. */
    val mirrors: List<String> = emptyList(),
)

object FilterListCatalog {
    const val BASELINE = "evo-baseline"
    private const val EASYLIST_LICENSE = "GPL-3.0 or CC BY-SA 3.0"
    private const val ADGUARD_LICENSE = "GPL-3.0"

    /** Every address a published list can be downloaded from, the publisher's first. */
    fun addresses(info: FilterListInfo): List<String> = listOfNotNull(info.url) + info.mirrors

    val lists = listOf(
        FilterListInfo(BASELINE, "EVO Baseline", "Small built-in list that works offline", null, BlockCategory.ADS, "EVO"),
        FilterListInfo(
            "easylist", "EasyList", "Primary ad-blocking list", "https://easylist.to/easylist/easylist.txt", BlockCategory.ADS, EASYLIST_LICENSE,
            listOf(
                "https://cdn.jsdelivr.net/gh/uBlockOrigin/uAssetsCDN@main/thirdparties/easylist.txt",
                "https://ublockorigin.github.io/uAssetsCDN/thirdparties/easylist.txt",
            ),
        ),
        FilterListInfo(
            "easyprivacy", "EasyPrivacy", "Trackers and analytics", "https://easylist.to/easylist/easyprivacy.txt", BlockCategory.TRACKERS, EASYLIST_LICENSE,
            listOf(
                "https://cdn.jsdelivr.net/gh/uBlockOrigin/uAssetsCDN@main/thirdparties/easyprivacy.txt",
                "https://ublockorigin.github.io/uAssetsCDN/thirdparties/easyprivacy.txt",
            ),
        ),
        FilterListInfo(
            "hagezi-pro-mini", "HaGeZi Pro mini", "Ads, trackers, telemetry of phone makers and social networks",
            "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/adblock/pro.mini.txt", BlockCategory.TRACKERS, "GPL-3.0",
            listOf("https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/pro.mini.txt"),
        ),
        FilterListInfo(
            "adaway", "AdAway", "Ads and analytics inside mobile sites and apps",
            "https://adaway.org/hosts.txt", BlockCategory.ADS, "CC BY 3.0",
            listOf("https://raw.githubusercontent.com/AdAway/adaway.github.io/master/hosts.txt"),
        ),
        FilterListInfo("adguard-base", "AdGuard Base", "Ads, alternative to EasyList", "https://filters.adtidy.org/extension/ublock/filters/2.txt", BlockCategory.ADS, ADGUARD_LICENSE),
        FilterListInfo("adguard-tracking", "AdGuard Tracking Protection", "Trackers and web analytics", "https://filters.adtidy.org/extension/ublock/filters/3.txt", BlockCategory.TRACKERS, ADGUARD_LICENSE),
        FilterListInfo("adguard-mobile", "AdGuard Mobile Ads", "Mobile-specific ads", "https://filters.adtidy.org/extension/ublock/filters/11.txt", BlockCategory.ADS, ADGUARD_LICENSE),
        FilterListInfo("indian", "IndianList", "Regional: Indian languages", "https://easylist-downloads.adblockplus.org/indianlist.txt", BlockCategory.ADS, EASYLIST_LICENSE),
        FilterListInfo("german", "EasyList Germany", "Regional: German", "https://easylist.to/easylistgermany/easylistgermany.txt", BlockCategory.ADS, EASYLIST_LICENSE),
        FilterListInfo("french", "Liste FR", "Regional: French", "https://easylist-downloads.adblockplus.org/liste_fr.txt", BlockCategory.ADS, EASYLIST_LICENSE),
        FilterListInfo("spanish", "EasyList Spanish", "Regional: Spanish", "https://easylist-downloads.adblockplus.org/easylistspanish.txt", BlockCategory.ADS, EASYLIST_LICENSE),
        FilterListInfo("chinese", "EasyList China", "Regional: Chinese", "https://easylist-downloads.adblockplus.org/easylistchina.txt", BlockCategory.ADS, EASYLIST_LICENSE),
        FilterListInfo("russian", "RU AdList", "Regional: Russian and Ukrainian", "https://easylist-downloads.adblockplus.org/advblock.txt", BlockCategory.ADS, EASYLIST_LICENSE),
        FilterListInfo("arabic", "Liste AR", "Regional: Arabic", "https://easylist-downloads.adblockplus.org/Liste_AR.txt", BlockCategory.ADS, EASYLIST_LICENSE),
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
