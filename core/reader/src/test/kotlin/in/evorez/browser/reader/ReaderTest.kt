package `in`.evorez.browser.reader

import `in`.evorez.browser.model.ReaderPreferences
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTest {
    private fun clean(html: String) = HtmlSanitizer.sanitize(html, "https://site.com/news/a.html")

    @Test fun removesScriptsHandlersAndScriptUrls() {
        val attacks = listOf(
            "<script>alert(1)</script>", "<ScRiPt src=x></sCrIpT>", "<img src=x onerror=alert(1)>", "<a href=\"javascript:alert(1)\">x</a>",
            "<a href=\"JaVa&#x09;ScRiPt:alert(1)\">x</a>", "<a href=\"&#106;avascript&colon;alert(1)\">x</a>", "<svg onload=alert(1)><a/></svg>",
            "<iframe srcdoc=\"<script>alert(1)</script>\"></iframe>", "<math><mi href=\"javascript:1\">x</mi></math>", "<p onclick='x'>t</p>",
            "<img src=\"data:text/html,<script>1</script>\">", "<form action=javascript:1><button formaction=javascript:1>go</button></form>",
            "<meta http-equiv=refresh content=0;url=javascript:1>", "<base href=//evil/>", "<object data=x></object>", "<style>*{}</style>",
            "<!--><script>alert(1)</script>-->", "<<script>alert(1)//<</script>", "<div style=\"background:url(javascript:1)\">x</div>",
        )
        for (attack in attacks) {
            val result = clean(attack).lowercase()
            for (bad in listOf("<script", "javascript:", "onerror", "onload", "onclick", "<iframe", "<svg", "<style", "<meta", "<base", "<object", "style=", "<form", "data:text")) {
                assertFalse("$attack -> $result", bad in result)
            }
        }
    }

    @Test fun keepsStructureAndResolvesLinks() {
        val result = clean("<h2>T</h2><p>A &amp; B <a href=\"/x?a=1&amp;b=2\">link</a> <img src=\"pic.jpg\" alt='p\"q'></p>")
        assertEquals(
            "<h2>T</h2><p>A &amp; B <a href=\"https://site.com/x?a=1&amp;b=2\" rel=\"noreferrer noopener\">link</a> " +
                "<img src=\"https://site.com/news/pic.jpg\" alt=\"p&quot;q\" loading=\"lazy\"></p>",
            result,
        )
    }

    @Test fun balancesTagsAndEscapesStrayMarkup() {
        assertEquals("<div><p>x</p></div>", clean("<div><p>x</div></main></body>"))
        assertEquals("a &lt; b &gt; c &amp; d", clean("a < b > c & d"))
        assertEquals("<b>bold</b>", clean("<blink><b>bold</b></blink>"))
    }

    @Test fun readingTimeAndSegments() {
        assertEquals(1, ReadingTime.minutes("short text"))
        assertEquals(2, ReadingTime.minutes("word ".repeat(400)))
        assertEquals(2, ReadingTime.minutes("漢".repeat(900)))
        assertEquals(listOf("One", "Two & three"), TextSegments.of("<p>One</p><p>Two &amp; <b>three</b></p>"))
        assertTrue(TextSegments.of("<p>" + "Sentence. ".repeat(900) + "</p>").all { it.length <= 3500 })
    }

    private fun evaluation(content: String): String {
        val json = buildJsonObject {
            put("title", "Title <x>")
            put("content", content)
            put("lang", "en")
        }
        return JsonPrimitive(json.toString()).toString()
    }

    @Test fun parsesEvaluationResults() {
        val article = ArticleExtractor.parse(evaluation("<p>" + "Readable words. ".repeat(40) + "</p><script>x</script>"), "https://a.com/p")!!
        assertEquals("Title <x>", article.title)
        assertFalse(article.content.contains("script"))
        val page = ReaderPage.render(article, ReaderPreferences())
        assertTrue(page.contains("Title &lt;x&gt;"))
        assertTrue(page.contains("default-src 'none'"))
        assertNull(ArticleExtractor.parse("null", "https://a.com"))
        assertNull(ArticleExtractor.parse(evaluation("<p>too short</p>"), "https://a.com"))
        assertNull(ArticleExtractor.parse("garbage", "https://a.com"))
    }

    @Test fun extractionScriptEmbedsReadability() {
        assertTrue(ArticleExtractor.extractScript.contains("function Readability("))
        assertNotNull(ArticleExtractor.probeScript)
    }

    @Test fun offlineImages() {
        val content = clean("<img src=\"https://cdn.com/a.png?x=1&amp;y=2\">")
        assertEquals(listOf("https://cdn.com/a.png?x=1&y=2"), ReaderPage.imageSources(content))
        val inlined = ReaderPage.inlineImages(content, mapOf("https://cdn.com/a.png?x=1&y=2" to "data:image/png;base64,AAAA"))
        assertTrue(inlined.contains("data:image/png;base64,AAAA"))
    }
}
