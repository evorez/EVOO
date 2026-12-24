package `in`.evorez.browser.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.math.ceil

/** A sanitised article ready to render. */
data class Article(
    val url: String,
    val title: String,
    val byline: String,
    val siteName: String,
    val excerpt: String,
    /** Sanitised HTML. */
    val content: String,
    val language: String,
    val rightToLeft: Boolean,
) {
    val readingMinutes: Int get() = ReadingTime.minutes(TextSegments.of(content).joinToString(" "))
}

/** JavaScript that runs Mozilla Readability on a copy of the current page. */
object ArticleExtractor {
    private fun resource(name: String): String =
        requireNotNull(ArticleExtractor::class.java.getResourceAsStream("/evo/$name")) { "Missing $name" }
            .bufferedReader().use { it.readText() }

    val extractScript: String by lazy {
        """
        (function(){
          try {
            var module = undefined;
            ${resource("Readability.js")}
            var article = new Readability(document.cloneNode(true)).parse();
            if (!article || !article.content) return null;
            return JSON.stringify({title: article.title, byline: article.byline, content: article.content,
              excerpt: article.excerpt, siteName: article.siteName, dir: article.dir, lang: article.lang});
          } catch (e) { return JSON.stringify({error: String(e)}); }
        })()
        """.trimIndent()
    }

    /** Cheap heuristic used to decide whether to offer reader mode. */
    val probeScript: String by lazy {
        """
        (function(){
          try {
            var module = undefined;
            ${resource("Readability-readerable.js")}
            return isProbablyReaderable(document);
          } catch (e) { return false; }
        })()
        """.trimIndent()
    }

    /**
     * Decodes the value `evaluateJavascript` passes back (a JSON string containing JSON).
     * Returns null when the page has no readable article.
     */
    fun parse(evaluationResult: String?, url: String): Article? {
        if (evaluationResult == null || evaluationResult == "null") return null
        val json = runCatching {
            val inner = (Json.parseToJsonElement(evaluationResult) as? JsonPrimitive)?.contentOrNull ?: return null
            Json.parseToJsonElement(inner) as JsonObject
        }.getOrNull() ?: return null
        fun text(key: String) = (json[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val content = HtmlSanitizer.sanitize(text("content"), url)
        if (TextSegments.of(content).sumOf { it.length } < MIN_TEXT) return null
        return Article(
            url = url,
            title = text("title").ifEmpty { url },
            byline = text("byline"),
            siteName = text("siteName"),
            excerpt = text("excerpt").take(300),
            content = content,
            language = text("lang").takeIf { it.matches(Regex("[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*")) }.orEmpty(),
            rightToLeft = text("dir").equals("rtl", true),
        )
    }

    private const val MIN_TEXT = 200
}

/** Plain-text paragraphs, used for reading time, progress and text-to-speech. */
object TextSegments {
    private val BLOCK_TAGS = Regex("</?(p|div|h[1-6]|li|blockquote|pre|tr|figcaption|br|hr|section|article|ul|ol|table|dt|dd)(\\s[^>]*)?>", RegexOption.IGNORE_CASE)
    private val ANY_TAG = Regex("<[^>]*>")

    /** [maxLength] keeps segments within TextToSpeech's input limit. */
    fun of(sanitizedHtml: String, maxLength: Int = 3500): List<String> =
        sanitizedHtml.split(BLOCK_TAGS)
            .map { HtmlSanitizer.decodeEntities(it.replace(ANY_TAG, "")).replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .flatMap { split(it, maxLength) }

    private fun split(text: String, maxLength: Int): List<String> {
        if (text.length <= maxLength) return listOf(text)
        val parts = ArrayList<String>()
        var rest = text
        while (rest.length > maxLength) {
            val window = rest.substring(0, maxLength)
            var cut = window.indexOfLast { it == '.' || it == '!' || it == '?' || it == '。' }
            if (cut < maxLength / 2) cut = window.lastIndexOf(' ')
            if (cut <= 0) cut = maxLength - 1
            parts.add(rest.substring(0, cut + 1).trim())
            rest = rest.substring(cut + 1).trim()
        }
        if (rest.isNotEmpty()) parts.add(rest)
        return parts
    }
}

object ReadingTime {
    private val CJK = setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL, Character.UnicodeScript.THAI)

    /** About 230 words per minute, or 500 characters for scripts without word spaces. */
    fun minutes(text: String): Int {
        var words = 0
        var characters = 0
        var inWord = false
        text.codePoints().forEach { code ->
            when {
                Character.UnicodeScript.of(code) in CJK -> {
                    characters++
                    inWord = false
                }
                Character.isLetterOrDigit(code) -> {
                    if (!inWord) words++
                    inWord = true
                }
                code != '\''.code && code != '’'.code -> inWord = false
            }
        }
        return maxOf(1, ceil(words / 230.0 + characters / 500.0).toInt())
    }
}
