package `in`.evorez.browser.reader

import android.content.Context
import android.util.Base64
import `in`.evorez.browser.data.ArticleRepository
import `in`.evorez.browser.model.SavedArticle
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Reader-mode articles kept for offline reading, images included. */
class OfflineArticles(
    context: Context,
    private val repository: ArticleRepository,
    private val open: (URL) -> HttpURLConnection,
) {
    private val directory = File(context.filesDir, "articles")

    suspend fun save(article: Article, includeImages: Boolean): SavedArticle = withContext(Dispatchers.IO) {
        val existing = repository.byUrl(article.url)
        val id = existing?.id ?: UUID.randomUUID().toString()
        var content = article.content
        if (includeImages) {
            var budget = MAX_TOTAL
            val data = LinkedHashMap<String, String>()
            for (source in ReaderPage.imageSources(content).take(MAX_IMAGES)) {
                val image = fetchImage(source) ?: continue
                if (image.second.size > budget) continue
                budget -= image.second.size
                data[source] = "data:${image.first};base64," + Base64.encodeToString(image.second, Base64.NO_WRAP)
            }
            content = ReaderPage.inlineImages(content, data)
        }
        val json = JSONObject()
            .put("url", article.url)
            .put("title", article.title)
            .put("byline", article.byline)
            .put("siteName", article.siteName)
            .put("excerpt", article.excerpt)
            .put("content", content)
            .put("language", article.language)
            .put("rtl", article.rightToLeft)
        directory.mkdirs()
        val fileName = "$id.json"
        File(directory, fileName).writeText(json.toString())
        val saved = SavedArticle(id, article.url, article.title, article.excerpt, fileName, System.currentTimeMillis(), existing?.read ?: false)
        repository.save(saved)
        saved
    }

    suspend fun load(saved: SavedArticle): Article? = withContext(Dispatchers.IO) {
        runCatching {
            val json = JSONObject(File(directory, saved.fileName).readText())
            Article(
                url = json.getString("url"),
                title = json.getString("title"),
                byline = json.optString("byline"),
                siteName = json.optString("siteName"),
                excerpt = json.optString("excerpt"),
                // Sanitised again on the way in, in case the stored file was modified.
                content = HtmlSanitizer.sanitize(json.getString("content"), json.getString("url")),
                language = json.optString("language"),
                rightToLeft = json.optBoolean("rtl"),
            )
        }.getOrNull()
    }

    suspend fun delete(saved: SavedArticle) = withContext(Dispatchers.IO) {
        File(directory, saved.fileName).delete()
        repository.delete(saved.id)
    }

    private fun fetchImage(source: String): Pair<String, ByteArray>? {
        if (!source.startsWith("https://")) return null
        var connection: HttpURLConnection? = null
        return try {
            connection = open(URL(source))
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            val type = connection.contentType?.substringBefore(';')?.trim()?.lowercase()
            if (connection.responseCode != 200 || type == null || !type.startsWith("image/")) return null
            val output = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    if (output.size() > MAX_IMAGE) return null
                }
            }
            type to output.toByteArray()
        } catch (_: java.io.IOException) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private companion object {
        const val MAX_IMAGE = 4 * 1024 * 1024
        const val MAX_TOTAL = 24 * 1024 * 1024
        const val MAX_IMAGES = 60
    }
}
