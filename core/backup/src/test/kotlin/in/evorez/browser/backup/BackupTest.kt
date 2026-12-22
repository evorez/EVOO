package `in`.evorez.browser.backup

import `in`.evorez.browser.model.BOOKMARK_ROOT
import `in`.evorez.browser.model.Bookmark
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.ThemeId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val folder = Bookmark("f", BOOKMARK_ROOT, "News & more", null, true, 0, false, 1_700_000_000_000)
    private val link = Bookmark("a", "f", "A \"quoted\" <title>", "https://a.com/?x=1&y=2", false, 0, false, 1_700_000_000_000)
    private val content = BackupContent(1, "0.1.0", BrowserSettings(theme = ThemeId.OBSIDIAN), listOf(folder, link))

    @Test fun plainRoundTrip() {
        val result = BackupCodec.read(BackupCodec.write(content)) as BackupReadResult.Success
        assertEquals(content, result.content)
    }

    @Test fun encryptedRoundTripAndPasswordErrors() {
        val bytes = BackupCodec.write(content, "s3cret".toCharArray(), iterations = 1000)
        assertTrue(!bytes.decodeToString().contains("quoted"))
        assertEquals(BackupReadResult.PasswordRequired, BackupCodec.read(bytes))
        assertEquals(BackupReadResult.WrongPassword, BackupCodec.read(bytes, "nope".toCharArray()))
        val result = BackupCodec.read(bytes, "s3cret".toCharArray()) as BackupReadResult.Success
        assertTrue(result.encrypted)
        assertEquals(content, result.content)
    }

    @Test fun damagedAndForeignFilesAreRejected() {
        val bytes = BackupCodec.write(content).decodeToString().replace("Obsidian", "x").replace("OBSIDIAN", "MIDNIGHT")
        assertTrue(BackupCodec.read(bytes.toByteArray()) is BackupReadResult.Invalid)
        assertTrue(BackupCodec.read("{}".toByteArray()) is BackupReadResult.Invalid)
        assertTrue(BackupCodec.read("hello".toByteArray()) is BackupReadResult.Invalid)
    }

    @Test fun htmlExportImportRoundTrip() {
        val imported = NetscapeBookmarks.parse(NetscapeBookmarks.export(listOf(folder, link)))
        assertEquals(0, imported.skipped)
        val (f, a) = imported.bookmarks
        assertEquals("News & more", f.title)
        assertEquals(f.id, a.parentId)
        assertEquals(link.url, a.url)
        assertEquals(link.title, a.title)
        assertEquals(link.createdAt, a.createdAt)
    }

    @Test fun htmlImportSkipsNonWebLinks() {
        val html = "<DL><p><DT><A HREF=\"javascript:alert(1)\">x</A><DT><A HREF=\"https://ok.com\">ok</A></DL>"
        val imported = NetscapeBookmarks.parse(html)
        assertEquals(1, imported.skipped)
        assertEquals(listOf("https://ok.com"), imported.bookmarks.map { it.url })
    }

    @Test fun mergeAddsOnlyNewItems() {
        val incoming = listOf(folder.copy(id = "other"), link.copy(id = "a", parentId = "other"), link.copy(id = "b", parentId = "other", url = "https://b.com"))
        val additions = BookmarkMerge.additions(listOf(folder, link), incoming)
        assertEquals(listOf("https://b.com"), additions.map { it.url })
        assertEquals("f", additions.single().parentId)
        assertEquals(1, additions.single().position)
        val fresh = BookmarkMerge.additions(emptyList(), listOf(folder, link))
        assertEquals(2, fresh.size)
        assertNotNull(fresh.firstOrNull { it.parentId == "f" })
    }
}
