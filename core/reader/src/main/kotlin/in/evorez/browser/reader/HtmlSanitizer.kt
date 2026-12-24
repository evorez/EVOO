package `in`.evorez.browser.reader

import java.net.URI

/**
 * Allow-list HTML sanitizer that re-serialises only what it understands: every emitted
 * tag is rebuilt from known names with freshly escaped attributes, so unknown markup,
 * scripts, event handlers and script URLs cannot survive.
 */
object HtmlSanitizer {
    private val allowed = setOf(
        "a", "abbr", "acronym", "address", "article", "aside", "b", "bdi", "bdo", "big", "blockquote", "br", "caption", "center",
        "cite", "code", "col", "colgroup", "data", "dd", "del", "details", "dfn", "div", "dl", "dt", "em", "figcaption", "figure",
        "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hr", "i", "img", "ins", "kbd", "li", "main", "mark", "ol", "p",
        "picture", "pre", "q", "rp", "rt", "ruby", "s", "samp", "section", "small", "span", "strike", "strong", "sub", "summary",
        "sup", "table", "tbody", "td", "tfoot", "th", "thead", "time", "tr", "tt", "u", "ul", "var", "wbr",
    )
    private val voidElements = setOf("br", "hr", "img", "wbr", "col")

    /** Removed together with everything inside them. */
    private val rawText = setOf("script", "style", "textarea", "title", "xmp", "iframe", "noembed", "noframes", "noscript", "plaintext")
    private val dropContent = setOf("svg", "math", "object", "template", "select", "button", "canvas", "audio", "video", "frameset", "applet")

    private val attributes = mapOf(
        "a" to setOf("href"),
        "img" to setOf("src", "alt", "width", "height"),
        "td" to setOf("colspan", "rowspan"),
        "th" to setOf("colspan", "rowspan", "scope"),
        "col" to setOf("span"),
        "ol" to setOf("start", "reversed"),
        "time" to setOf("datetime"),
    )
    private val globalAttributes = setOf("title", "lang", "dir", "id")

    private data class Tag(val name: String, val attributes: List<Pair<String, String>>, val closing: Boolean, val end: Int)

    fun sanitize(html: String, baseUrl: String? = null): String {
        val out = StringBuilder(html.length)
        val open = ArrayList<String>()
        var i = 0
        while (i < html.length) {
            val c = html[i]
            if (c != '<') {
                appendText(out, html, i)
                i++
                continue
            }
            if (html.startsWith("<!--", i)) {
                val end = html.indexOf("-->", i + 4)
                i = if (end < 0) html.length else end + 3
                continue
            }
            if (i + 1 < html.length && (html[i + 1] == '!' || html[i + 1] == '?')) {
                val end = html.indexOf('>', i + 1)
                i = if (end < 0) html.length else end + 1
                continue
            }
            val tag = parseTag(html, i)
            if (tag == null) {
                out.append("&lt;")
                i++
                continue
            }
            i = tag.end
            val name = tag.name
            when {
                !tag.closing && name in rawText -> i = skipRawText(html, i, name)
                !tag.closing && name in dropContent -> i = skipElement(html, i, name)
                name !in allowed -> Unit // unknown elements are unwrapped: keep their children
                tag.closing -> {
                    val index = open.lastIndexOf(name)
                    if (index >= 0) {
                        while (open.size > index) out.append("</").append(open.removeAt(open.lastIndex)).append('>')
                    }
                }
                else -> {
                    emit(out, tag, baseUrl)
                    if (name !in voidElements) open.add(name)
                }
            }
        }
        while (open.isNotEmpty()) out.append("</").append(open.removeAt(open.lastIndex)).append('>')
        return out.toString()
    }

    private fun appendText(out: StringBuilder, html: String, at: Int) {
        when (val c = html[at]) {
            '>' -> out.append("&gt;")
            '&' -> if (ENTITY.matchesAt(html, at)) out.append('&') else out.append("&amp;")
            '\u0000' -> Unit
            else -> out.append(c)
        }
    }

    private val ENTITY = Regex("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z][a-zA-Z0-9]{1,31});")

    private fun parseTag(html: String, start: Int): Tag? {
        var i = start + 1
        val closing = i < html.length && html[i] == '/'
        if (closing) i++
        if (i >= html.length || !html[i].isAsciiLetter()) return null
        val nameStart = i
        while (i < html.length && (html[i].isAsciiLetter() || html[i].isDigit() || html[i] == '-' || html[i] == ':')) i++
        val name = html.substring(nameStart, i).lowercase()
        val attrs = ArrayList<Pair<String, String>>()
        while (i < html.length) {
            while (i < html.length && (html[i].isWhitespace() || html[i] == '/')) i++
            if (i >= html.length) break
            if (html[i] == '>') return Tag(name, attrs, closing, i + 1)
            val attrStart = i
            i++
            while (i < html.length && !html[i].isWhitespace() && html[i] != '=' && html[i] != '>' && html[i] != '/') i++
            val attr = html.substring(attrStart, i).lowercase()
            while (i < html.length && html[i].isWhitespace()) i++
            var value = ""
            if (i < html.length && html[i] == '=') {
                i++
                while (i < html.length && html[i].isWhitespace()) i++
                if (i < html.length && (html[i] == '"' || html[i] == '\'')) {
                    val quote = html[i]
                    val end = html.indexOf(quote, i + 1)
                    if (end < 0) return Tag(name, attrs, closing, html.length)
                    value = html.substring(i + 1, end)
                    i = end + 1
                } else {
                    val valueStart = i
                    while (i < html.length && !html[i].isWhitespace() && html[i] != '>') i++
                    value = html.substring(valueStart, i)
                }
            }
            attrs.add(attr to decodeEntities(value))
        }
        // Unterminated tag: swallow the remainder rather than emit it as markup.
        return Tag(name, attrs, closing, html.length)
    }

    private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'

    private fun skipRawText(html: String, from: Int, name: String): Int {
        val close = html.indexOf("</$name", from, ignoreCase = true)
        if (close < 0) return html.length
        val end = html.indexOf('>', close)
        return if (end < 0) html.length else end + 1
    }

    private fun skipElement(html: String, from: Int, name: String): Int {
        var depth = 1
        var i = from
        while (depth > 0) {
            val next = html.indexOf('<', i)
            if (next < 0) return html.length
            val tag = parseTag(html, next)
            if (tag == null) {
                i = next + 1
                continue
            }
            if (tag.name in rawText && !tag.closing) {
                i = skipRawText(html, tag.end, tag.name)
                continue
            }
            if (tag.name == name) depth += if (tag.closing) -1 else 1
            i = tag.end
        }
        return i
    }

    private fun emit(out: StringBuilder, tag: Tag, baseUrl: String?) {
        out.append('<').append(tag.name)
        val extra = attributes[tag.name].orEmpty()
        val seen = HashSet<String>()
        for ((name, value) in tag.attributes) {
            if ((name !in globalAttributes && name !in extra) || !seen.add(name)) continue
            val safe = when (name) {
                "href" -> safeLink(value, baseUrl) ?: continue
                "src" -> safeImage(value, baseUrl) ?: continue
                else -> value
            }
            out.append(' ').append(name).append("=\"").append(escapeAttribute(safe)).append('"')
        }
        if (tag.name == "a") out.append(" rel=\"noreferrer noopener\"")
        if (tag.name == "img") out.append(" loading=\"lazy\"")
        out.append('>')
    }

    private fun scheme(url: String): String? {
        val colon = url.indexOf(':')
        if (colon <= 0) return null
        val candidate = url.substring(0, colon)
        return if (candidate.all { it.isAsciiLetter() || it.isDigit() || it in "+.-" } && candidate[0].isAsciiLetter()) candidate.lowercase() else null
    }

    private fun clean(url: String) = url.trim().filterNot { it == '\t' || it == '\n' || it == '\r' || it == '\u0000' }

    private fun resolve(url: String, baseUrl: String?): String? =
        if (scheme(url) != null) url
        else baseUrl?.let { base -> runCatching { URI(base).resolve(url).toString() }.getOrNull() }

    internal fun safeLink(value: String, baseUrl: String?): String? {
        val url = clean(value)
        if (url.startsWith("#")) return url
        val resolved = resolve(url, baseUrl) ?: return null
        return resolved.takeIf { scheme(it) in setOf("http", "https", "mailto", "tel") }
    }

    private val DATA_IMAGE = Regex("^data:image/(png|jpe?g|gif|webp|avif);base64,[A-Za-z0-9+/=\\s]+$", RegexOption.IGNORE_CASE)

    internal fun safeImage(value: String, baseUrl: String?): String? {
        val url = clean(value)
        if (url.startsWith("data:", ignoreCase = true)) return url.takeIf { DATA_IMAGE.matches(it) }
        val resolved = resolve(url, baseUrl) ?: return null
        return resolved.takeIf { scheme(it) in setOf("http", "https") }
    }

    fun escapeText(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun escapeAttribute(value: String): String = escapeText(value).replace("\"", "&quot;").replace("'", "&#39;")

    private val namedEntities = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0", "colon" to ":", "tab" to "\t",
        "newline" to "\n", "NewLine" to "\n", "Tab" to "\t", "sol" to "/", "lpar" to "(", "rpar" to ")", "period" to ".",
        "mdash" to "—", "ndash" to "–", "hellip" to "…", "rsquo" to "’", "lsquo" to "‘", "rdquo" to "”", "ldquo" to "“", "copy" to "©",
    )

    fun decodeEntities(text: String): String {
        if ('&' !in text) return text
        return Regex("&(#[0-9]+|#[xX][0-9a-fA-F]+|[a-zA-Z][a-zA-Z0-9]*);?").replace(text) { match ->
            val body = match.groupValues[1]
            val code = when {
                body.startsWith("#x") || body.startsWith("#X") -> body.substring(2).toIntOrNull(16)
                body.startsWith("#") -> body.substring(1).toIntOrNull()
                else -> null
            }
            when {
                code != null && Character.isValidCodePoint(code) -> String(Character.toChars(code))
                body in namedEntities && match.value.endsWith(";") -> namedEntities.getValue(body)
                else -> match.value
            }
        }
    }
}
