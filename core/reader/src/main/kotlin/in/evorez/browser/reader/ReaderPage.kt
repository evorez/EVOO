package `in`.evorez.browser.reader

import `in`.evorez.browser.model.ReaderPreferences
import `in`.evorez.browser.model.ReaderTheme

data class ReaderColors(val background: Long, val text: Long, val secondary: Long, val link: Long) {
    companion object {
        fun of(preferences: ReaderPreferences): ReaderColors = when (preferences.theme) {
            ReaderTheme.PAPER -> ReaderColors(0xFFFBFAF7, 0xFF1C1B19, 0xFF6B6760, 0xFF1F5AA8)
            ReaderTheme.SEPIA -> ReaderColors(0xFFF4ECD8, 0xFF433422, 0xFF7A6850, 0xFF8A4B12)
            ReaderTheme.OBSIDIAN -> ReaderColors(0xFF000000, 0xFFD8D6D1, 0xFF8E8B85, 0xFF8FB8F0)
            ReaderTheme.SOFT_GREY -> ReaderColors(0xFF2A2B2E, 0xFFDEDFE2, 0xFF9A9CA2, 0xFF9CC3FF)
            ReaderTheme.CUSTOM -> ReaderColors(
                preferences.customBackground,
                preferences.customText,
                mix(preferences.customText, preferences.customBackground, 0.35f),
                mix(preferences.customText, 0xFF2F6FE0, 0.6f),
            )
        }

        private fun mix(a: Long, b: Long, amount: Float): Long {
            fun channel(shift: Int) = (((a shr shift) and 0xFF) * (1 - amount) + ((b shr shift) and 0xFF) * amount).toLong() shl shift
            return 0xFF000000 or channel(16) or channel(8) or channel(0)
        }
    }
}

/**
 * The reader document. It is rendered with JavaScript disabled and a CSP that blocks
 * everything except images, as a second line of defence behind the sanitiser.
 */
object ReaderPage {
    private fun css(color: Long) = "#%06x".format(color and 0xFFFFFF)

    fun render(article: Article, preferences: ReaderPreferences, topInsetPx: Int = 0, bottomInsetPx: Int = 0): String {
        val colors = ReaderColors.of(preferences)
        val family = if (preferences.serif) "'Noto Serif', Georgia, serif" else "system-ui, 'Roboto', sans-serif"
        val meta = listOf(article.byline, "${article.readingMinutes} min read").filter { it.isNotBlank() }.joinToString("  ·  ")
        val site = article.siteName.ifBlank { article.url.substringAfter("://").substringBefore('/') }
        return buildString {
            append("<!doctype html><html")
            if (article.language.isNotEmpty()) append(" lang=\"").append(article.language).append('"')
            if (article.rightToLeft) append(" dir=\"rtl\"")
            append("><head><meta charset=\"utf-8\">")
            append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
            append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; img-src https: data:; style-src 'unsafe-inline'\">")
            append("<title>").append(HtmlSanitizer.escapeText(article.title)).append("</title><style>")
            append(":root{color-scheme:light dark}")
            append("html{background:").append(css(colors.background)).append(";color:").append(css(colors.text)).append("}")
            append("body{margin:0;padding:").append(topInsetPx).append("px 22px ").append(bottomInsetPx + 48).append("px;")
            append("font-family:").append(family).append(";font-size:").append(preferences.fontSizeSp).append("px;")
            append("line-height:").append(preferences.lineHeightPercent / 100.0).append(";overflow-wrap:break-word}")
            append("main{max-width:").append(preferences.widthChars).append("ch;margin:0 auto}")
            append("h1{font-size:1.65em;line-height:1.2;letter-spacing:-0.01em;margin:.4em 0 .3em}")
            append("h2{font-size:1.3em;line-height:1.3}h3{font-size:1.1em}")
            append("p,ul,ol,blockquote,pre,table,figure{margin:0 0 ").append(preferences.paragraphSpacingPercent / 100.0).append("em}")
            append(".site,.meta{color:").append(css(colors.secondary)).append(";font-family:system-ui,sans-serif;font-size:.72em}")
            append(".site{text-transform:uppercase;letter-spacing:.14em}")
            append("header{border-bottom:1px solid ").append(css(colors.secondary)).append("40;margin-bottom:1.6em;padding-bottom:.4em}")
            append("a{color:").append(css(colors.link)).append(";text-decoration-thickness:1px;text-underline-offset:3px}")
            append("img{max-width:100%;height:auto;border-radius:12px}")
            if (!preferences.showImages) append("img,figure{display:none}")
            append("figcaption{color:").append(css(colors.secondary)).append(";font-size:.8em;text-align:center}")
            append("blockquote{border-inline-start:3px solid ").append(css(colors.link)).append("80;padding-inline-start:14px;margin-inline:0;font-style:italic}")
            append("pre,code{font-family:monospace;font-size:.85em}pre{white-space:pre-wrap;padding:12px;border-radius:12px;background:")
            append(css(colors.text)).append("10}")
            append("table{display:block;overflow-x:auto;border-collapse:collapse}td,th{border:1px solid ").append(css(colors.secondary)).append("40;padding:6px 10px}")
            append("</style></head><body><main><header><div class=\"site\">").append(HtmlSanitizer.escapeText(site)).append("</div>")
            append("<h1>").append(HtmlSanitizer.escapeText(article.title)).append("</h1>")
            append("<p class=\"meta\">").append(HtmlSanitizer.escapeText(meta)).append("</p></header>")
            append("<article>").append(article.content).append("</article></main></body></html>")
        }
    }

    private val IMAGE_SOURCE = Regex("<img [^>]*?src=\"(https?://[^\"]+)\"")

    /** Remote images referenced by sanitised content, for offline saving. */
    fun imageSources(content: String): List<String> =
        IMAGE_SOURCE.findAll(content).map { HtmlSanitizer.decodeEntities(it.groupValues[1]) }.distinct().toList()

    /** Replaces image URLs with their offline `data:` copies. */
    fun inlineImages(content: String, data: Map<String, String>): String =
        data.entries.fold(content) { html, (url, dataUrl) ->
            html.replace("src=\"${HtmlSanitizer.escapeAttribute(url)}\"", "src=\"${HtmlSanitizer.escapeAttribute(dataUrl)}\"")
        }
}
