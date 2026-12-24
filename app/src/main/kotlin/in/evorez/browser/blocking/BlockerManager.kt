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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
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
                    if (missing || (first && settings.autoUpdateFilterLists)) scope.launch { update(force = false) }
                    first = false
                }
        }
        scope.launch { keepFresh() }
    }

    /** Lists the network refused are asked for again soon; the others once they are old. */
    private suspend fun keepFresh() {
        ready.await()
        var wait = RETRY_FIRST_MS
        while (true) {
            delay(wait)
            val settings = settingsStore.current()
            val missing = targets(settings).any { !fileFor(it.id).isFile }
            if (missing || settings.autoUpdateFilterLists) update(force = false)
            wait = if (missing) (wait * 2).coerceAtMost(RETRY_LAST_MS) else RETRY_LAST_MS
        }
    }

    fun updateNow() {
        scope.launch { update(force = true) }
    }

    private data class Target(val id: String, val addresses: List<String>, val category: BlockCategory)

    private fun targets(settings: BrowserSettings): List<Target> {
        val catalog = FilterListCatalog.lists.filter { it.url != null }.map { Target(it.id, FilterListCatalog.addresses(it), it.category) }
        val custom = settings.customFilterLists.map { Target(it.id, listOf(it.url), BlockCategory.CUSTOM) }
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
            // The built-in rules take a moment, all of them a second or two: cover that gap.
            if (!ready.isCompleted && FilterListCatalog.BASELINE in selection.enabled) {
                mutableEngine.value = FilterEngine.build(FilterListCatalog.bundledSources())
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
            val changed: Boolean
            val settings = settingsStore.current()
            coroutineScope {
                targets(settings).map { target ->
                    async {
                        val previous = mutableStatus.value[target.id]
                        val file = fileFor(target.id)
                        val fresh = previous != null && System.currentTimeMillis() - previous.updatedAt < MAX_AGE_MS
                        if (!force && fresh && file.isFile) return@async false
                        val result = withContext(Dispatchers.IO) { fetch(target.addresses, file, previous?.validator.takeIf { file.isFile }) }
                        val now = System.currentTimeMillis()
                        mutableStatus.update { current ->
                            val entry = current[target.id] ?: ListStatus()
                            current + (target.id to when (result) {
                                is Download.Updated -> entry.copy(updatedAt = now, error = null, validator = result.validator)
                                Download.Unchanged -> entry.copy(updatedAt = now, error = null)
                                is Download.Failed -> entry.copy(error = result.reason)
                            })
                        }
                        result is Download.Updated
                    }
                }.awaitAll()
            }.let { results -> changed = results.any { it } }
            writeStatus()
            if (changed) {
                val current = settingsStore.current()
                compile(Selection(current.enabledFilterLists, current.customFilterLists, current.userRules))
            }
            mutableUpdating.value = false
        }
    }

    private sealed interface Download {
        data class Updated(val validator: String?) : Download
        data object Unchanged : Download
        data class Failed(val reason: String) : Download
    }

    /** The first address that answers; each has its own validators, so only the first is asked for changes. */
    private fun fetch(addresses: List<String>, target: File, validator: String?): Download {
        var failure: Download? = null
        addresses.forEachIndexed { index, address ->
            val result = download(address, target, validator.takeIf { index == 0 })
            if (result !is Download.Failed) return result
            if (failure == null) failure = result
        }
        return failure ?: Download.Failed("No address")
    }

    private fun download(url: String, target: File, validator: String?): Download {
        if (!url.startsWith("https://")) return Download.Failed("Lists must use https")
        var connection: HttpURLConnection? = null
        val temporary = File(directory, target.name + ".tmp")
        return try {
            directory.mkdirs()
            connection = open(URL(url))
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            if (validator != null) {
                connection.setRequestProperty(if (validator.startsWith("\"")) "If-None-Match" else "If-Modified-Since", validator)
            }
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> Download.Unchanged
                HttpURLConnection.HTTP_OK -> {
                    var total = 0L
                    connection.inputStream.use { input ->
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
                        else -> Download.Updated(connection.getHeaderField("ETag") ?: connection.getHeaderField("Last-Modified"))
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
        private const val RETRY_FIRST_MS = 30_000L
        private const val RETRY_LAST_MS = 6L * 60 * 60 * 1000
        private const val MAX_BYTES = 40L * 1024 * 1024
    }
}
