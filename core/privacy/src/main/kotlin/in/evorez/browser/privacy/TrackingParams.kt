package `in`.evorez.browser.privacy

/** Removes well-known click/campaign identifiers from a navigation URL. */
object TrackingParams {
    private val exact = setOf(
        "fbclid", "gclid", "gclsrc", "gbraid", "wbraid", "dclid", "msclkid", "twclid", "ttclid",
        "li_fat_id", "igshid", "igsh", "mc_eid", "mc_cid", "_hsenc", "_hsmi", "__hssc", "__hstc",
        "__hsfp", "hsctatracking", "mkt_tok", "oly_anon_id", "oly_enc_id", "vero_conv", "vero_id",
        "yclid", "_openstat", "wickedid", "rb_clickid", "s_cid", "ml_subscriber", "ml_subscriber_hash",
        "epik", "srsltid",
    )
    private val prefixes = listOf("utm_", "mtm_", "pk_")

    fun isTracking(name: String): Boolean {
        val n = name.lowercase()
        return n in exact || prefixes.any { n.startsWith(it) }
    }

    /** Returns [url] without tracking parameters; unchanged if it has none or is not http(s). */
    fun strip(url: String): String {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return url
        val hashIndex = url.indexOf('#')
        val fragment = if (hashIndex >= 0) url.substring(hashIndex) else ""
        val base = if (hashIndex >= 0) url.substring(0, hashIndex) else url
        val queryIndex = base.indexOf('?')
        if (queryIndex < 0) return url
        val params = base.substring(queryIndex + 1).split('&')
        val kept = params.filterNot { isTracking(it.substringBefore('=')) }
        if (kept.size == params.size) return url
        val query = kept.filter { it.isNotEmpty() }.joinToString("&")
        val head = base.substring(0, queryIndex)
        return (if (query.isEmpty()) head else "$head?$query") + fragment
    }
}
