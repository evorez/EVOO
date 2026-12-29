package `in`.evorez.browser.blocker

/**
 * Lists offered in the UI. Third-party lists are downloaded from their official
 * publishers at runtime and are not bundled with the app; the built-in EVO
 * tracker rules always work, even before anything has downloaded.
 *
 * FIX-08 (owner decision): advertising lists were removed entirely. Only
 * tracker-protection lists remain — EasyPrivacy and AdGuard Tracking
 * Protection, plus the trackers half of the old built-in baseline. Requests
 * that are also trackers may still be blocked; that is intended.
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
        FilterListInfo(BASELINE, "EVO Tracker Protection", "Built-in EVO tracker rules that work offline", null, BlockCategory.TRACKERS),
        FilterListInfo("easyprivacy", "EasyPrivacy", "Trackers and analytics", "https://easylist.to/easylist/easyprivacy.txt", BlockCategory.TRACKERS, fallbackUrl = "https://easylist-downloads.adblockplus.org/easyprivacy.txt"),
        FilterListInfo("adguard-tracking", "AdGuard Tracking Protection", "Trackers and web analytics", "https://filters.adtidy.org/extension/ublock/filters/3.txt", BlockCategory.TRACKERS, fallbackUrl = "https://filters.adtidy.org/windows/filters/3.txt"),
    )

    fun byId(id: String): FilterListInfo? = lists.firstOrNull { it.id == id }

    /** The bundled tracker rules (the advertising half was removed in FIX-08). */
    fun bundledSources(): List<FilterSource> = listOf(
        FilterSource("$BASELINE-trackers", BlockCategory.TRACKERS, resourceLines("/evo/baseline-trackers.txt")),
    )

    private fun resourceLines(path: String): Sequence<String> {
        val stream = requireNotNull(FilterListCatalog::class.java.getResourceAsStream(path)) { "Missing $path" }
        return stream.bufferedReader().use { it.readLines() }.asSequence()
    }
}
