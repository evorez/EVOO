package `in`.evorez.browser.blocking

import android.content.Context
import `in`.evorez.browser.blocker.BlockCategory
import `in`.evorez.browser.blocker.FilterEngine
import `in`.evorez.browser.blocker.FilterListCatalog
import `in`.evorez.browser.blocker.FilterSource
import `in`.evorez.browser.data.SettingsStore
import `in`.evorez.browser.model.BrowserSettings
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException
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
    /** Lines in the downloaded file (0 until a download has been counted). */
    val downloadedLines: Int = 0,
)

/**
 * Keeps the filter engine in step with the user's list choices: compiles bundled,
 * downloaded, custom and user rules off the main thread, and refreshes downloaded
 * lists from their publishers.
 */
class BlockerManager(
    private val context: Context,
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

    // FIX-08: only catalog tracker lists compile now. Custom lists and
    // user rules are no longer loaded (their stored settings remain for
    // compatibility but are inert).
    private data class Selection(val enabled: Set<String>)

    init {
        scope.launch {
            mutableStatus.value = withContext(Dispatchers.IO) { readStatus() }
            var first = true
            settingsStore.settings
                .map { Selection(it.enabledFilterLists) }
                .distinctUntilChanged()
                .collectLatest { selection ->
                    compile(selection)
                    ready.complete(Unit)
                    val settings = settingsStore.current()
                    // Fetch newly enabled lists immediately, and stale ones on start.
                    val missing = targets(settings).any { !usableListFile(fileFor(it.id)) }
                    val failed = targets(settings).any { mutableStatus.value[it.id]?.error != null }
                    if (missing || failed || (first && settings.autoUpdateFilterLists)) scope.launch { update(force = false) }
                    first = false
                }
        }
    }

    fun updateNow() {
        scope.launch { update(force = true) }
    }

    /** Retry one list (its settings row offers this after a failure). */
    fun updateList(id: String) {
        scope.launch { update(force = true, onlyId = id) }
    }

    private data class Target(val id: String, val url: String, val category: BlockCategory, val fallbackUrl: String? = null)

    private fun targets(settings: BrowserSettings): List<Target> {
        val catalog = FilterListCatalog.lists.mapNotNull { info -> info.url?.let { Target(info.id, it, info.category, info.fallbackUrl) } }
        return catalog.filter { it.id in settings.enabledFilterLists }
    }

    private fun fileFor(id: String) = File(directory, id.filter { it.isLetterOrDigit() || it == '-' || it == '_' } + ".txt")

    private fun lines(file: File): Sequence<String> = sequence { file.bufferedReader().use { reader -> yieldAll(reader.lineSequence()) } }

    /** Bundled publisher lists, read once (compile runs under [compileLock]). */
    private val bundledCache = HashMap<String, List<String>?>()

    /** The bundled publisher list shipped in the APK, or null when this build has none. */
    private fun bundledLines(id: String): List<String>? {
        if (bundledCache.containsKey(id)) return bundledCache[id]
        val lines = runCatching {
            context.assets.open("filters/$id.txt").bufferedReader().use { it.readLines() }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
        bundledCache[id] = lines
        return lines
    }

    /**
     * Whether [file] may stand in for its catalog list: present, list-sized,
     * and not an HTML/error body. A present-but-unusable file (stub,
     * truncation, captive-portal page) must never shadow the bundled list.
     */
    private fun usableListFile(file: File): Boolean {
        if (!file.isFile) return false
        if (countLines(file) < MIN_LIST_LINES) return false
        val head = runCatching {
            file.bufferedReader().use { reader ->
                generateSequence { reader.readLine() }.firstOrNull { it.isNotBlank() }.orEmpty()
            }
        }.getOrDefault("")
        return !head.trimStart().startsWith("<")
    }

    private suspend fun compile(selection: Selection) = compileLock.withLock {
        withContext(Dispatchers.Default) {
            val sources = mutableListOf<FilterSource>()
            if (FilterListCatalog.BASELINE in selection.enabled) sources += FilterListCatalog.bundledSources()
            FilterListCatalog.lists.filter { it.url != null && it.id in selection.enabled }.forEach { info ->
                val file = fileFor(info.id)
                when {
                    usableListFile(file) -> sources += FilterSource(info.id, info.category, lines(file))
                    // Batch 3: the publishers' lists ship in the APK, so a
                    // fresh install / upgrade is protected before the first
                    // download lands. A downloaded file replaces the bundle.
                    else -> bundledLines(info.id)?.let { sources += FilterSource(info.id, info.category, it.asSequence()) }
                }
            }
            val built = FilterEngine.build(sources)
            mutableEngine.value = built
            mutableStatus.update { current ->
                current + built.statsBySource.filterKeys { usableListFile(fileFor(it)) || bundledLines(it) != null }.mapValues { (id, stats) ->
                    (current[id] ?: ListStatus()).copy(ruleCount = stats.network + stats.cosmetic, skippedCount = stats.unsupported)
                }
            }
            writeStatus()
        }
    }

    private suspend fun update(force: Boolean, onlyId: String? = null) {
        if (updateLock.isLocked) return
        updateLock.withLock {
            mutableUpdating.value = true
            var changed = false
            val settings = settingsStore.current()
            for (target in targets(settings).filter { onlyId == null || it.id == onlyId }) {
                val previous = mutableStatus.value[target.id]
                val file = fileFor(target.id)
                val fresh = previous != null && System.currentTimeMillis() - previous.updatedAt < MAX_AGE_MS
                if (!force && fresh && usableListFile(file)) continue
                // A validator only earns a 304 when the file it describes is
                // still usable; a poisoned file must re-download in full.
                val result = downloadList(target, file, previous?.validator.takeIf { usableListFile(file) })
                val now = System.currentTimeMillis()
                mutableStatus.update { current ->
                    val entry = current[target.id] ?: ListStatus()
                    current + (target.id to when (result) {
                        is Download.Updated -> entry.copy(updatedAt = now, error = null, validator = result.validator, downloadedLines = result.lines)
                        Download.Unchanged -> entry.copy(updatedAt = now, error = null)
                        is Download.Failed -> entry.copy(error = result.reason)
                    })
                }
                if (result is Download.Updated) changed = true
            }
            writeStatus()
            if (changed) {
                val current = settingsStore.current()
                compile(Selection(current.enabledFilterLists))
            }
            mutableUpdating.value = false
        }
    }

    /**
     * One list, three chances with exponential backoff: the publisher, its
     * official mirror after 2 s, then the publisher again after 8 s. A list
     * that still will not come down keeps yesterday's file, and a short
     * friendly reason (never a raw socket error) shows in Settings instead
     * of failing silently into the baseline.
     */
    private suspend fun downloadList(target: Target, file: File, validator: String?): Download {
        val primary = withContext(Dispatchers.IO) { download(target.url, file, validator) }
        if (primary !is Download.Failed) return primary
        delay(2_000)
        val fallback = target.fallbackUrl?.let { url -> withContext(Dispatchers.IO) { download(url, file, null) } }
        if (fallback != null && fallback !is Download.Failed) return fallback
        delay(8_000)
        return withContext(Dispatchers.IO) { download(target.url, file, validator) }
    }

    private sealed interface Download {
        data class Updated(val validator: String?, val lines: Int = 0) : Download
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
                    var lines = 0L
                    active.inputStream.use { input ->
                        temporary.outputStream().use { output ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > MAX_BYTES) throw IOException(TOO_LARGE_MESSAGE)
                                for (i in 0 until count) if (buffer[i].toInt() == 10) lines++
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    val head = temporary.bufferedReader().use { reader ->
                        generateSequence { reader.readLine() }.firstOrNull { it.isNotBlank() }.orEmpty()
                    }
                    val previousLines = if (target.isFile) countLines(target) else 0L
                    when {
                        head.trimStart().startsWith("<") -> Download.Failed("The server returned a web page, not a filter list")
                        !acceptDownload(lines, previousLines) -> Download.Failed("This update looked incomplete, so the previous version was kept")
                        !temporary.renameTo(target) -> Download.Failed("Couldn't store the list on this device")
                        else -> Download.Updated(active.getHeaderField("ETag") ?: active.getHeaderField("Last-Modified"), lines.toInt())
                    }
                }
                else -> Download.Failed(if (code > 0) "The list server returned an error (HTTP $code)" else "Couldn't reach the list server")
            }
        } catch (e: IOException) {
            // Raw exception text leaks local IPs, ports and stack detail
            // (seen in Settings screenshots) — only fixed friendly strings
            // may ever reach the UI.
            Download.Failed(userErrorFor(e))
        } catch (e: Exception) {
            Download.Failed("Couldn't download this list. Check your connection and try again")
        } finally {
            temporary.delete()
            connection?.disconnect()
        }
    }

    private fun countLines(file: File): Long = runCatching {
        var lines = 0L
        file.inputStream().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                for (i in 0 until count) if (buffer[i].toInt() == 10) lines++
            }
        }
        lines
    }.getOrDefault(0L)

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
        private const val TOO_LARGE_MESSAGE = "The list is too large"

        /**
         * A replaced file must look like a list, not a stub or a truncated
         * fetch. EVO4-10: this floor was 10, so a first download returning
         * any short error body became "the list", shadowed the bundled
         * EasyList (compile prefers a present file), and stayed fresh via
         * its ETag — the ~5% real-world blocking users measured while
         * synthetic probes (which feed the engine real lists) passed.
         * Every catalog list is thousands of lines; below this is not a list.
         */
        internal const val MIN_LIST_LINES = 1_000

        /**
         * Whether a download may replace the known-good file: at least
         * [MIN_LIST_LINES] lines, and never less than half of what the
         * previous version had (a real list shrinking by half in one
         * update is a truncated download, not a release).
         */
        internal fun acceptDownload(newLines: Long, previousLines: Long): Boolean =
            newLines >= MIN_LIST_LINES && (previousLines <= 100 || newLines >= previousLines / 2)

        /** Fixed, leak-free reason for a failure; safe to show in Settings verbatim. */
        internal fun userErrorFor(e: Throwable): String = when (e) {
            is SocketTimeoutException -> "The list server took too long to respond"
            is UnknownHostException -> "Couldn't reach the list server"
            is SSLException -> "The secure connection to the list server failed"
            is ConnectException -> "Couldn't connect to the list server"
            is SocketException -> "The connection to the list server was interrupted"
            else -> if (e.message == TOO_LARGE_MESSAGE) "That list is too large to download on this device"
                else "Couldn't download this list. Check your connection and try again"
        }
        private const val MAX_AGE_MS = 4L * 24 * 60 * 60 * 1000
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private const val MAX_BYTES = 40L * 1024 * 1024
        /** List servers sit behind CDNs that refuse UA-less clients; ask like a browser. */
        private const val DOWNLOAD_USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"
    }
}
