package `in`.evorez.browser.browser

/**
 * The text an incoming intent contributes to the omnibox, as plain strings so the
 * extraction can be unit-tested. Every input is capped, so a huge shared page
 * cannot wedge classification.
 */
internal object IntentInputs {

    private val URL_IN_TEXT = Regex("https?://[^\\s]+")
    private const val MAX_INPUT = 8_000

    /** A VIEW intent's address; only http(s) ever enters the browser this way. */
    fun fromView(data: String?): String? =
        data?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }?.take(MAX_INPUT)

    /** Shared text: its first http(s) link when it has one, otherwise the text itself. */
    fun fromSend(text: String?): String? =
        text?.let { (URL_IN_TEXT.find(it)?.value ?: it).take(MAX_INPUT) }

    /** A web-search intent's query, shaped as an omnibox search. */
    fun fromSearch(query: String?): String? = query?.let { "? $it".take(MAX_INPUT) }
}
