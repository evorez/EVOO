package `in`.evorez.browser.backup

import `in`.evorez.browser.model.BOOKMARK_ROOT
import `in`.evorez.browser.model.Bookmark
import `in`.evorez.browser.model.Tags
import java.util.UUID

/** Netscape bookmark HTML, the interchange format of all major browsers. */
object NetscapeBookmarks {
    data class Imported(val bookmarks: List<Bookmark>, val skipped: Int)

    fun export(bookmarks: List<Bookmark>): String = buildString {
        append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
        append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
        append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
        val children = bookmarks.groupBy { it.parentId }
        fun write(parent: String, depth: Int) {
            val indent = "    ".repeat(depth)
            for (item in children[parent].orEmpty().sortedBy { it.position }) {
                val date = item.createdAt / 1000
                if (item.isFolder) {
                    append(indent).append("<DT><H3 ADD_DATE=\"$date\">").append(escape(item.title)).append("</H3>\n")
                    append(indent).append("<DL><p>\n")
                    write(item.id, depth + 1)
                    append(indent).append("</DL><p>\n")
                } else {
                    append(indent).append("<DT><A HREF=\"").append(escape(item.url.orEmpty())).append("\" ADD_DATE=\"$date\"")
                    if (item.tags.isNotEmpty()) append(" TAGS=\"").append(escape(item.tags.joinToString(","))).append('"')
                    append('>')
                    append(escape(item.title)).append("</A>\n")
                }
            }
        }
        write(BOOKMARK_ROOT, 1)
        append("</DL><p>\n")
    }

    private val TOKEN = Regex("<h3([^>]*)>(.*?)</h3>|<a\\s([^>]*)>(.*?)</a>|<dl[^>]*>|</dl>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val HREF = Regex("href\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE)
    private val TAGS = Regex("\\stags\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE)
    private val DATE = Regex("add_date\\s*=\\s*\"(\\d+)\"", RegexOption.IGNORE_CASE)

    /** Only web links are imported; bookmarklets and file links are skipped and counted. */
    fun parse(html: String, parentId: String = BOOKMARK_ROOT): Imported {
        val result = ArrayList<Bookmark>()
        var skipped = 0
        val folders = ArrayList<String>()
        var pendingFolder: String? = null
        val positions = HashMap<String, Int>()
        fun current() = folders.lastOrNull() ?: parentId
        fun nextPosition(parent: String) = positions.getOrDefault(parent, 0).also { positions[parent] = it + 1 }
        fun date(attributes: String) = (DATE.find(attributes)?.groupValues?.get(1)?.toLongOrNull() ?: 0) * 1000

        for (match in TOKEN.findAll(html)) {
            val value = match.value.lowercase()
            when {
                value.startsWith("<h3") -> {
                    val parent = current()
                    val folder = Bookmark(
                        UUID.randomUUID().toString(), parent, text(match.groupValues[2]).ifEmpty { "Folder" }, null, true,
                        nextPosition(parent), false, date(match.groupValues[1]),
                    )
                    result.add(folder)
                    pendingFolder = folder.id
                }
                value.startsWith("<a") -> {
                    val attributes = match.groupValues[3]
                    val url = HREF.find(attributes)?.groupValues?.get(1)?.let(::unescape)?.trim().orEmpty()
                    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
                        skipped++
                        continue
                    }
                    val parent = current()
                    result.add(
                        Bookmark(
                            UUID.randomUUID().toString(), parent, text(match.groupValues[4]).ifEmpty { url }, url, false,
                            nextPosition(parent), false, date(attributes),
                            Tags.parse(TAGS.find(" $attributes")?.groupValues?.get(1)?.let(::unescape).orEmpty()),
                        ),
                    )
                }
                value.startsWith("<dl") -> {
                    folders.add(pendingFolder ?: current())
                    pendingFolder = null
                }
                else -> folders.removeLastOrNull()
            }
        }
        return Imported(result, skipped)
    }

    private fun text(html: String) = unescape(html.replace(Regex("<[^>]*>"), "")).trim()

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun unescape(text: String) = Regex("&(#[0-9]+|#x[0-9a-fA-F]+|amp|lt|gt|quot|apos);").replace(text) { match ->
        when (val body = match.groupValues[1]) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            else -> {
                val code = if (body.startsWith("#x")) body.substring(2).toIntOrNull(16) else body.substring(1).toIntOrNull()
                if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else match.value
            }
        }
    }
}

object BookmarkMerge {
    /**
     * Returns the incoming items to add without duplicating existing ones: folders are
     * matched by name within their parent, links by URL within their parent.
     */
    fun additions(existing: List<Bookmark>, incoming: List<Bookmark>): List<Bookmark> {
        val idMap = HashMap<String, String>()
        val folders = HashMap<Pair<String, String>, String>()
        val links = HashSet<Pair<String, String>>()
        val positions = HashMap<String, Int>()
        val usedIds = existing.mapTo(HashSet()) { it.id }
        for (item in existing) {
            if (item.isFolder) folders.putIfAbsent(item.parentId to item.title, item.id) else links.add(item.parentId to item.url.orEmpty())
            positions[item.parentId] = maxOf(positions.getOrDefault(item.parentId, 0), item.position + 1)
        }

        val byParent = incoming.groupBy { it.parentId }
        val incomingIds = incoming.mapTo(HashSet()) { it.id }
        val roots = incoming.filter { it.parentId !in incomingIds }
        val result = ArrayList<Bookmark>()
        val visited = HashSet<String>()
        fun add(item: Bookmark, parent: String) {
            if (!visited.add(item.id)) return
            if (item.isFolder) {
                val existingFolder = folders[parent to item.title]
                val id = existingFolder ?: if (item.id in usedIds) UUID.randomUUID().toString() else item.id
                if (existingFolder == null) {
                    usedIds.add(id)
                    folders[parent to item.title] = id
                    val position = positions.getOrDefault(parent, 0)
                    positions[parent] = position + 1
                    result.add(item.copy(id = id, parentId = parent, position = position))
                }
                idMap[item.id] = id
                byParent[item.id].orEmpty().sortedBy { it.position }.forEach { add(it, id) }
            } else if (links.add(parent to item.url.orEmpty())) {
                val id = if (item.id in usedIds) UUID.randomUUID().toString() else item.id
                usedIds.add(id)
                val position = positions.getOrDefault(parent, 0)
                positions[parent] = position + 1
                result.add(item.copy(id = id, parentId = parent, position = position))
            }
        }
        // Items whose parent is unknown (outside the incoming set) are placed at the root.
        val knownParents = existing.mapTo(HashSet()) { it.id }.apply { add(BOOKMARK_ROOT) }
        roots.sortedBy { it.position }.forEach { add(it, it.parentId.takeIf { p -> p in knownParents } ?: BOOKMARK_ROOT) }
        return result
    }
}
