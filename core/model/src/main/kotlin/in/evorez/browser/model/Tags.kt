package `in`.evorez.browser.model

/** Short labels on bookmarks. Commas separate them wherever they are written as text. */
object Tags {
    const val MAX_LENGTH = 32
    const val MAX_COUNT = 20

    /** Reads what someone typed or a file holds: trimmed, without "#", empty ones or repeats. */
    fun parse(text: String): List<String> = clean(text.split(',', '\n'))

    fun clean(tags: List<String>): List<String> =
        tags.map { it.replace(',', ' ').replace('\n', ' ').trim().trimStart('#').trim().take(MAX_LENGTH) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(MAX_COUNT)

    fun format(tags: List<String>): String = tags.joinToString(", ")

    /** Every tag in use, most used first. */
    fun inUse(bookmarks: List<Bookmark>): List<String> =
        bookmarks.flatMap { it.tags }.groupBy { it.lowercase() }.values
            .sortedWith(compareByDescending<List<String>> { it.size }.thenBy { it.first().lowercase() })
            .map { it.first() }
}

/** Whether [query] is in the name, address or tags. "#news" looks at tags alone. */
fun Bookmark.matches(query: String): Boolean {
    val wanted = query.trim()
    if (wanted.startsWith("#")) return tags.any { it.startsWith(wanted.drop(1), ignoreCase = true) }
    return title.contains(wanted, true) || url.orEmpty().contains(wanted, true) || tags.any { it.contains(wanted, true) }
}
