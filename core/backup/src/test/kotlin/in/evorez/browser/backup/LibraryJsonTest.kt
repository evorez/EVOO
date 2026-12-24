package `in`.evorez.browser.backup

import `in`.evorez.browser.model.Bookmark
import `in`.evorez.browser.model.HistoryEntry
import `in`.evorez.browser.model.Tags
import `in`.evorez.browser.model.matches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryJsonTest {
    private val folder = Bookmark("f", title = "News", isFolder = true, createdAt = 1)
    private val link = Bookmark("l", "f", "Tides", "https://a.example/tides", createdAt = 2, tags = listOf("science", "Sea"))

    @Test
    fun bookmarksAndHistorySurviveARoundTrip() {
        val visit = HistoryEntry(7, "https://a.example/", "A", 1_000)
        val text = LibraryJson.export(listOf(folder, link), listOf(visit))
        assertTrue(LibraryJson.looksLikeJson(text))
        val read = checkNotNull(LibraryJson.parse(text))
        assertEquals(listOf(folder, link), read.bookmarks)
        assertEquals(listOf(visit.copy(id = 0)), read.history)
        assertEquals(0, read.skipped)
    }

    @Test
    fun onlyWebPagesAndKnownFoldersAreTaken() {
        val text = LibraryJson.export(
            listOf(link.copy(parentId = "gone"), link.copy(id = "js", url = "javascript:alert(1)")),
            listOf(HistoryEntry(1, "file:///etc/hosts", "x", 5)),
        )
        val read = checkNotNull(LibraryJson.parse(text))
        assertEquals("root", read.bookmarks.single().parentId)
        assertEquals(0, read.history.size)
        assertEquals(2, read.skipped)
    }

    @Test
    fun otherFilesAreRefused() {
        assertNull(LibraryJson.parse("""{"format":"evo-backup","version":1}"""))
        assertNull(LibraryJson.parse("""{"format":"evo-library","version":99}"""))
        assertNull(LibraryJson.parse("<html>"))
        assertFalse(LibraryJson.looksLikeJson("<!DOCTYPE NETSCAPE-Bookmark-file-1>"))
    }

    @Test
    fun tagsTravelThroughHtmlToo() {
        val read = NetscapeBookmarks.parse(NetscapeBookmarks.export(listOf(folder, link))).bookmarks
        assertEquals(listOf("science", "Sea"), read.last().tags)
        assertEquals(emptyList<String>(), read.first().tags)
    }

    @Test
    fun tagsAreTidiedAndSearched() {
        assertEquals(listOf("news", "Deep sea"), Tags.parse(" #news, Deep sea ,, NEWS"))
        assertTrue(link.matches("#sci"))
        assertTrue(link.matches("sea"))
        assertFalse(link.matches("#tides"))
        assertTrue(link.matches("tides"))
        assertEquals(listOf("sea", "science"), Tags.inUse(listOf(link.copy(tags = listOf("sea")), link)).map { it.lowercase() })
    }
}
