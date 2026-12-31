package `in`.evorez.browser.passwords

/** One login parsed from (or written to) a passwords CSV file. */
data class PasswordCsvEntry(
    val host: String,
    val username: String,
    val password: String,
)

/**
 * The plain-text CSV dialect EVO exports passwords in, and the ones it
 * accepts on import.
 *
 * Export follows Chrome's shape — `name,url,username,password` — so files
 * move both ways between browsers. Import also understands Firefox's
 * `url,username,password` and a bare `host,username,password`, with or
 * without a header row; fields may be quoted (embedded commas, quotes and
 * newlines). Rows without a usable host or password are skipped.
 */
object PasswordCsv {

    /** Chrome-compatible export. [entries] are written in the given order. */
    fun toCsv(entries: List<PasswordEntry>): String {
        val out = StringBuilder("name,url,username,password\n")
        for (entry in entries) {
            out.append(field(entry.host)).append(',')
                .append(field("https://" + entry.host)).append(',')
                .append(field(entry.username)).append(',')
                .append(field(entry.password)).append('\n')
        }
        return out.toString()
    }

    /** Parses [text] into logins; unusable rows are dropped, never guessed at. */
    fun parse(text: String): List<PasswordCsvEntry> {
        val records = records(text).filter { record -> record.any { it.isNotBlank() } }
        if (records.isEmpty()) return emptyList()
        val header = records.first().map { it.trim().lowercase() }
        val hasHeader = header.any { it == "password" || it == "passwd" || it == "pass" }
        fun column(record: List<String>, names: Set<String>, fallback: Int): String {
            if (hasHeader) {
                val index = header.indexOfFirst { it in names }
                if (index >= 0) return record.getOrElse(index) { "" }
            }
            return record.getOrElse(fallback) { "" }
        }
        val rows = if (hasHeader) records.drop(1) else records
        return rows.mapNotNull { record ->
            // Header-less shapes: Chrome's name,url,user,password (4+) or
            // Firefox/bare url|host,user,password (3). The password is last.
            val urlFallback = if (record.size >= 4) 1 else 0
            val userFallback = if (record.size >= 4) 2 else 1
            val url = column(record, setOf("url", "link", "origin", "host", "site", "website"), fallback = urlFallback)
                .ifBlank { column(record, setOf("name"), fallback = 0) }
            val username = column(record, setOf("username", "user", "login", "account"), fallback = userFallback)
            val password = column(record, setOf("password", "passwd", "pass"), fallback = record.size - 1)
            val host = hostOf(url) ?: return@mapNotNull null
            if (password.isEmpty()) return@mapNotNull null
            PasswordCsvEntry(host, username, password)
        }
    }

    /** The vault keys logins by hostname; a pasted URL's host is what matches fills. */
    fun hostOf(urlOrHost: String): String? {
        var value = urlOrHost.trim()
        if (value.isEmpty()) return null
        val scheme = value.indexOf("://")
        if (scheme >= 0) value = value.substring(scheme + 3)
        value = value.substringBefore('/').substringBefore('?').substringBefore('#')
        value = value.substringAfterLast('@').substringBefore(':').trim().lowercase()
        return value.takeIf { it.isNotEmpty() && it.none { ch -> ch.isWhitespace() } }
    }

    private fun field(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }

    /** Splits CSV text into records, honouring quoted fields (commas/newlines inside quotes). */
    internal fun records(text: String): List<List<String>> {
        val out = mutableListOf<MutableList<String>>()
        var record = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        fun endField() {
            record += field.toString()
            field.setLength(0)
        }
        fun endRecord() {
            endField()
            out += record
            record = mutableListOf()
        }
        while (index < text.length) {
            val ch = text[index]
            if (quoted) {
                if (ch == '"') {
                    if (index + 1 < text.length && text[index + 1] == '"') {
                        field.append('"')
                        index++
                    } else {
                        quoted = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> if (field.isEmpty()) quoted = true else field.append(ch)
                    ',' -> endField()
                    '\n' -> endRecord()
                    '\r' -> if (index + 1 < text.length && text[index + 1] == '\n') index++
                    else -> field.append(ch)
                }
            }
            index++
        }
        if (field.isNotEmpty() || record.isNotEmpty()) endRecord()
        return out
    }
}
