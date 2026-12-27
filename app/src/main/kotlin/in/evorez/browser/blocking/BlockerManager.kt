package `in`.evorez.browser.blocking

import android.content.Context
import `in`.evorez.browser.blocker.BlockCategory
import `in`.evorez.browser.blocker.FilterEngine
import `in`.evorez.browser.blocker.FilterListCatalog
import `in`.evorez.browser.blocker.FilterSource
import `in`.evorez.browser.data.SettingsStore
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.CustomFilterList
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Serializable
data class ListStatus(
    val updatedAt: Long = 0,
    val ruleCount: Int = 0,
    /** Rules in the list that EVO doesn't support and therefore ignores. */
    val skippedCount: Int = 0,
    val error: String? = null,
    /** ETag or Last-Modified, so unchanged lists are not downloaded again. */
    val validator: String? = null,
)

/**
 * Keeps the filter engine in step with the user's list choices: compiles bundled,
 * downloaded, custom and user rules off the main thread, and refreshes downloaded
 * lists from their publishers.
 */
class BlockerManager(
    context: Context,
    private val settingsStore: SettingsStore,
    private val scope: CoroutineScope,
    private val open: (URL) -> HttpURLConnection,
) {
    private val directory = File(context.filesDir, "filters")
    private val statusFile = File(directory, "status.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val statusSerializer = MapSerializer(String.serializer(), ListStatus.serializer())

    private val mutableEngine = MutableStateFlow(FilterEngine.empty())
    val engine: StateFlow<FilterEngine> = mutableEngine.asStateFlow()

    private val mutableStatus = MutableStateFlow<Map<String, ListStatus>>(emptyMap())
    val status: StateFlow<Map<String, ListStatus>> = mutableStatus.asStateFlow()

    private val mutableUpdating = MutableStateFlow(false)
    val updating: StateFlow<Boolean> = mutableUpdating.asStateFlow()

    /** Completes once the first engine is compiled, so early page loads can wait briefly for it. */
    val ready = CompletableDeferred<Unit>()

    private val compileLock = Mutex()
    private val updateLock = Mutex()

    private data class Selection(val enabled: Set<String>, val custom: List<CustomFilterList>, val userRules: String)

    init {
        scope.launch {
            mutableStatus.value = withContext(Dispatchers.IO) { readStatus() }
            var first = true
            settingsStore.settings
                .map { Selection(it.enabledFilterLists, it.customFilterLists, it.userRules) }
                .distinctUntilChanged()
                .collectLatest { selection ->
                    compile(selection)
                    ready.complete(Unit)
                    val settings = settingsStore.current()
                    // Fetch newly enabled lists immediately, and stale ones on start.
                    val missing = targets(settings).any { !fileFor(it.id).isFile }
                    val failed = targets(settings).any { mutableStatus.value[it.id]?.error != null }
                    if (missing || failed || (first && settings.autoUpdateFilterLists)) scope.launch { update(force = false) }
                    first = false
                }
        }
    }

    fun updateNow() {
        scope.launch { update(force = true) }
    }

    private data class Target(val id: String, val url: String, val category: BlockCategory, val fallbackUrl: String? = null)

    private fun targets(settings: BrowserSettings): List<Target> {
        val catalog = FilterListCatalog.lists.mapNotNull { info -> info.url?.let { Target(info.id, it, info.category, info.fallbackUrl) } }
        val custom = settings.customFilterLists.map { Target(it.id, it.url, BlockCategory.CUSTOM) }
        return (catalog + custom).filter { it.id in settings.enabledFilterLists }
    }

    private fun fileFor(id: String) = File(directory, id.filter { it.isLetterOrDigit() || it == '-' || it == '_' } + ".txt")

    private fun lines(file: File): Sequence<String> = sequence { file.bufferedReader().use { reader -> yieldAll(reader.lineSequence()) } }

    private suspend fun compile(selection: Selection) = compileLock.withLock {
        withContext(Dispatchers.Default) {
            val sources = mutableListOf<FilterSource>()
            if (FilterListCatalog.BASELINE in selection.enabled) sources += FilterListCatalog.bundledSources()
            FilterListCatalog.lists.filter { it.url != null && it.id in selection.enabled }.forEach { info ->
                val file = fileFor(info.id)
                if (file.isFile) sources += FilterSource(info.id, info.category, lines(file))
            }
            selection.custom.filter { it.id in selection.enabled }.forEach { list ->
                val file = fileFor(list.id)
                if (file.isFile) sources += FilterSource(list.id, BlockCategory.CUSTOM, lines(file))
            }
            if (selection.userRules.isNotBlank()) {
                sources += FilterSource(USER_RULES, BlockCategory.CUSTOM, selection.userRules.lineSequence())
            }
            val built = FilterEngine.build(sources)
            mutableEngine.value = built
            mutableStatus.update { current ->
                current + built.statsBySource.filterKeys { fileFor(it).isFile }.mapValues { (id, stats) ->
                    (current[id] ?: ListStatus()).copy(ruleCount = stats.network + stats.cosmetic, skippedCount = stats.unsupported)
                }
            }
            writeStatus()
        }
    }

    private suspend fun update(force: Boolean) {
        if (updateLock.isLocked) return
        updateLock.withLock {
            mutableUpdating.value = true
            var changed = false
            val settings = settingsStore.current()
            for (target in targets(settings)) {
                val previous = mutableStatus.value[target.id]
                val file = fileFor(target.id)
                val fresh = previous != null && System.currentTimeMillis() - previous.updatedAt < MAX_AGE_MS
                if (!force && fresh && file.isFile) continue
                val result = downloadList(target, file, previous?.validator.takeIf { file.isFile })
                val now = System.currentTimeMillis()
                mutableStatus.update { current ->
                    val entry = current[target.id] ?: ListStatus()
                    current + (target.id to when (result) {
                        is Download.Updated -> entry.copy(updatedAt = now, error = null, validator = result.validator)
                        Download.Unchanged -> entry.copy(updatedAt = now, error = null)
                        is Download.Failed -> entry.copy(error = result.reason)
                    })
                }
                if (result is Download.Updated) changed = true
            }
            writeStatus()
            if (changed) {
                val current = settingsStore.current()
                compile(Selection(current.enabledFilterLists, current.customFilterLists, current.userRules))
            }
            mutableUpdating.value = false
        }
    }

    /**
     * One list, three chances: the publisher, its official mirror, then the publisher
     * again after a pause. A list that still will not come down keeps yesterday's file
     * (and its error shows in Settings instead of failing silently into the baseline).
     */
    private suspend fun downloadList(target: Target, file: File, validator: String?): Download {
        val primary = withContext(Dispatchers.IO) { download(target.url, file, validator) }
        if (primary !is Download.Failed) return primary
        val fallback = target.fallbackUrl?.let { url -> withContext(Dispatchers.IO) { download(url, file, null) } }
        if (fallback != null && fallback !is Download.Failed) return fallback
        delay(1_500)
        return withContext(Dispatchers.IO) { download(target.url, file, validator) }
    }

    private sealed interface Download {
        data class Updated(val validator: String?) : Download
        data object Unchanged : Download
        data class Failed(val reason: String) : Download
    }

    private fun download(url: String, target: File, validator: String?): Download {
        if (!url.startsWith("https://")) return Download.Failed("Lists must use https")
        var connection: HttpURLConnection? = null
        val temporary = File(directory, target.name + ".tmp")
        return try {
            directory.mkdirs()
            // Redirects are followed by hand: HttpURLConnection will not cross http<->https,
            // and some list mirrors only answer with a redirect to their real address.
            var current = URL(url)
            var code = -1
            var hops = 0
            while (true) {
                connection = open(current)
                connection.connectTimeout = 20_000
                connection.readTimeout = 60_000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("User-Agent", DOWNLOAD_USER_AGENT)
                if (hops == 0 && validator != null) {
                    connection.setRequestProperty(if (validator.startsWith("\"")) "If-None-Match" else "If-Modified-Since", validator)
                }
                code = connection.responseCode
                if (code !in REDIRECT_CODES) break
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                connection = null
                if (location.isNullOrBlank() || hops >= 5) break
                val next = URL(current, location)
                if (!next.protocol.equals("https", ignoreCase = true)) return Download.Failed("Lists must use https")
                current = next
                hops++
            }
            val active = connection
            when {
                code == HttpURLConnection.HTTP_NOT_MODIFIED -> Download.Unchanged
                code == HttpURLConnection.HTTP_OK && active != null -> {
                    var total = 0L
                    active.inputStream.use { input ->
                        temporary.outputStream().use { output ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > MAX_BYTES) throw IOException("The list is too large")
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    val head = temporary.bufferedReader().use { reader ->
                        generateSequence { reader.readLine() }.firstOrNull { it.isNotBlank() }.orEmpty()
                    }
                    when {
                        head.trimStart().startsWith("<") -> Download.Failed("The server returned a web page, not a filter list")
                        !temporary.renameTo(target) -> Download.Failed("Could not store the list")
                        else -> Download.Updated(active.getHeaderField("ETag") ?: active.getHeaderField("Last-Modified"))
                    }
                }
                else -> Download.Failed("Server returned HTTP $code")
            }
        } catch (e: IOException) {
            Download.Failed(e.message ?: "Network error")
        } finally {
            temporary.delete()
            connection?.disconnect()
        }
    }

    private fun readStatus(): Map<String, ListStatus> =
        runCatching { json.decodeFromString(statusSerializer, statusFile.readText()) }.getOrDefault(emptyMap())

    private fun writeStatus() {
        runCatching {
            directory.mkdirs()
            statusFile.writeText(json.encodeToString(statusSerializer, mutableStatus.value))
        }
    }

    fun delete(id: String) {
        fileFor(id).delete()
        mutableStatus.update { it - id }
    }

    companion object {
        const val USER_RULES = "user-rules"
        private const val MAX_AGE_MS = 4L * 24 * 60 * 60 * 1000
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private const val MAX_BYTES = 40L * 1024 * 1024
        /** List servers sit behind CDNs that refuse UA-less clients; ask like a browser. */
        private const val DOWNLOAD_USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"
    }
}
