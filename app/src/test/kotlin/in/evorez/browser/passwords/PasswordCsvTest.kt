package `in`.evorez.browser.passwords

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordCsvTest {

    @Test
    fun exportIsChromeShapedAndQuoted() {
        val csv = PasswordCsv.toCsv(
            listOf(
                PasswordEntry("example.com", "ann, the admin", "p\"a\nss", 1L),
                PasswordEntry("bank.test", "bob", "plain", 2L),
            ),
        )
        assertEquals("name,url,username,password", csv.lineSequence().first())
        assertTrue(csv.contains("\"ann, the admin\""))
        assertTrue(csv.contains("\"p\"\"a\nss\""))
        assertTrue(csv.contains("bank.test,https://bank.test,bob,plain"))
    }

    @Test
    fun chromeRoundTrip() {
        val entries = listOf(
            PasswordEntry("example.com", "ann", "s3cret", 1L),
            PasswordEntry("news.site", "", "x,y", 2L),
        )
        assertEquals(
            entries.map { PasswordCsvEntry(it.host, it.username, it.password) },
            PasswordCsv.parse(PasswordCsv.toCsv(entries)),
        )
    }

    @Test
    fun firefoxThreeColumnImport() {
        val parsed = PasswordCsv.parse("https://example.com/login,ann,s3cret\nexample.org,bob,hunter2\n")
        assertEquals(
            listOf(
                PasswordCsvEntry("example.com", "ann", "s3cret"),
                PasswordCsvEntry("example.org", "bob", "hunter2"),
            ),
            parsed,
        )
    }

    @Test
    fun headeredImportUsesHeaderColumns() {
        val parsed = PasswordCsv.parse("\"Password\",\"Username\",\"URL\"\n\"s3cret\",\"ann\",\"https://Example.COM:443/path?q=1\"\n")
        assertEquals(listOf(PasswordCsvEntry("example.com", "ann", "s3cret")), parsed)
    }

    @Test
    fun junkRowsAreSkipped() {
        val parsed = PasswordCsv.parse(
            "name,url,username,password\n" +
                ",,, \n" +
                "Thing,https://ok.test,u,\n" +
                "Thing,https://ok.test,u,kept\n",
        )
        assertEquals(listOf(PasswordCsvEntry("ok.test", "u", "kept")), parsed)
        assertEquals(emptyList<PasswordCsvEntry>(), PasswordCsv.parse(""))
    }
}
