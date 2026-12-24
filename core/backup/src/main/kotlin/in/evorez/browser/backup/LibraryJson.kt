package `in`.evorez.browser.backup

import `in`.evorez.browser.model.BOOKMARK_ROOT
import `in`.evorez.browser.model.Bookmark
import `in`.evorez.browser.model.HistoryEntry
import `in`.evorez.browser.model.Tags
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Bookmarks or history as plain JSON, for scripts and other apps. Backups are a separate format. */
object LibraryJson {
    const val FORMAT = "evo-library"
    private const val VERSION = 1

    @Serializable
    private data class File(
        val format: String,
        val version: Int,
        val bookmarks: List<Bookmark> = emptyList(),
        val history: List<HistoryEntry> = emptyList(),
    )

    data class Imported(val bookmarks: List<Bookmark>, val history: List<HistoryEntry>, val skipped: Int)

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    fun export(bookmarks: List<Bookmark> = emptyList(), history: List<HistoryEntry> = emptyList()): String =
        json.encodeToString(File.serializer(), File(FORMAT, VERSION, bookmarks, history))

    /** Whether [text] is worth trying here rather than as an HTML bookmark file. */
    fun looksLikeJson(text: String): Boolean = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("{")

    /** Null when [text] isn't one of these files. Entries that aren't web pages are skipped and counted. */
    fun parse(text: String): Imported? {
        val file = runCatching { json.decodeFromString(File.serializer(), text.trimStart('\uFEFF')) }.getOrNull() ?: return null
        if (file.format != FORMAT || file.version > VERSION) return null
        val ids = file.bookmarks.filter { it.isFolder }.mapTo(HashSet()) { it.id }
        val bookmarks = file.bookmarks.filter { it.id.isNotBlank() && (it.isFolder || isWeb(it.url)) }
            .distinctBy { it.id }
            .map {
                it.copy(
                    url = if (it.isFolder) null else it.url,
                    parentId = if (it.parentId in ids) it.parentId else BOOKMARK_ROOT,
                    tags = Tags.clean(it.tags),
                )
            }
        val history = file.history.filter { isWeb(it.url) && it.visitedAt > 0 }.map { it.copy(id = 0) }
        return Imported(bookmarks, history, file.bookmarks.size - bookmarks.size + file.history.size - history.size)
    }

    private fun isWeb(url: String?) = url != null && (url.startsWith("http://", true) || url.startsWith("https://", true))
}
