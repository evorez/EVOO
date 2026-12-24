package `in`.evorez.browser.navigation

import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.SearchEngine
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

object SearchEngines {
    val builtIn: List<SearchEngine> = listOf(
        SearchEngine(
            "duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=%s",
            "https://duckduckgo.com/ac/?type=list&q=%s", "!d", builtIn = true,
        ),
        SearchEngine(
            "google", "Google", "https://www.google.com/search?q=%s",
            "https://suggestqueries.google.com/complete/search?client=firefox&q=%s", "!g", builtIn = true,
        ),
        SearchEngine(
            "brave", "Brave Search", "https://search.brave.com/search?q=%s",
            "https://search.brave.com/api/suggest?q=%s", "!br", builtIn = true,
        ),
        SearchEngine(
            "bing", "Bing", "https://www.bing.com/search?q=%s",
            "https://api.bing.com/osjson.aspx?query=%s", "!b", builtIn = true,
        ),
        SearchEngine(
            "startpage", "Startpage", "https://www.startpage.com/sp/search?query=%s",
            keyword = "!sp", builtIn = true,
        ),
    )

    fun all(settings: BrowserSettings): List<SearchEngine> = builtIn + settings.customSearchEngines

    fun selected(settings: BrowserSettings): SearchEngine =
        all(settings).firstOrNull { it.id == settings.searchEngineId } ?: builtIn.first()

    fun encode(query: String): String = URLEncoder.encode(query, "UTF-8")

    fun searchUrl(engine: SearchEngine, query: String): String = engine.searchUrl.replace("%s", encode(query))

    fun suggestionUrl(engine: SearchEngine, query: String): String? =
        engine.suggestUrl?.replace("%s", encode(query))

    /** A custom template must be http(s) and contain the `%s` placeholder exactly. */
    fun isValidTemplate(template: String): Boolean =
        (template.startsWith("https://") || template.startsWith("http://")) &&
            template.contains("%s") && !template.contains(' ')

    /** Parses the OpenSearch suggestion format `["query", ["a", "b"], ...]`. */
    fun parseSuggestions(body: String, limit: Int = 8): List<String> = runCatching {
        val root = Json.parseToJsonElement(body) as JsonArray
        (root[1] as JsonArray).mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
            .take(limit)
    }.getOrDefault(emptyList())
}
