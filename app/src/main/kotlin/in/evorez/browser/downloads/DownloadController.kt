package `in`.evorez.browser.downloads

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.evorez.browser.EvoApplication
import `in`.evorez.browser.MainActivity
import `in`.evorez.browser.R
import `in`.evorez.browser.data.DownloadRepository
import `in`.evorez.browser.di.AppSettings
import `in`.evorez.browser.di.ApplicationScope
import `in`.evorez.browser.dns.EncryptedDns
import `in`.evorez.browser.engine.DownloadRequest
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.engine.webview.WebViewEngine
import `in`.evorez.browser.model.DownloadRecord
import `in`.evorez.browser.model.DownloadStatus
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

data class Transfer(val bytes: Long, val total: Long, val bytesPerSecond: Long, val connections: Int = 1)

/**
 * Runs downloads on background threads while [DownloadService] keeps the process in
 * the foreground. Records of private-tab downloads stay in memory only.
 */
@Singleton
class DownloadController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: AppSettings,
    private val repository: DownloadRepository,
    private val dns: EncryptedDns,
    private val engine: Lazy<WebViewEngine>,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private enum class Stop { PAUSE, CANCEL }

    private val executor = Executors.newFixedThreadPool(3)

    /** Writes the first record of each transfer, so queued downloads are listed immediately. */
    private val recordWriter = Executors.newSingleThreadExecutor()
    private val stops = ConcurrentHashMap<String, AtomicReference<Stop?>>()
    private val privateRecords = MutableStateFlow<List<DownloadRecord>>(emptyList())
    private val privateIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val sessionEnded: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val mutableProgress = MutableStateFlow<Map<String, Transfer>>(emptyMap())
    val progress: StateFlow<Map<String, Transfer>> = mutableProgress.asStateFlow()

    private val mutableActive = MutableStateFlow(0)
    val active: StateFlow<Int> = mutableActive.asStateFlow()

    private val mutableMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = mutableMessages.asSharedFlow()

    val records: Flow<List<DownloadRecord>> = combine(repository.all, privateRecords) { stored, private ->
        (private + stored).sortedByDescending { it.createdAt }
    }

    private val partsFolder = File(context.filesDir, "transfers")

    init {
        val started = System.currentTimeMillis()
        scope.launch {
            repository.markInterrupted()
            // Private downloads leave no record, so what was noted about them is of no use now.
            val known = repository.all.first().mapTo(HashSet()) { it.id }
            withContext(Dispatchers.IO) {
                partsFolder.listFiles()?.filter { it.name !in known && it.lastModified() < started }?.forEach { it.delete() }
            }
        }
    }

    /** Which parts of an unfinished file are stored. It names neither the file nor the site. */
    private fun partsOf(id: String): PartsStore = object : PartsStore {
        private val file = File(partsFolder, id)

        override fun load(): String? = if (file.isFile) runCatching { file.readText() }.getOrDefault("") else null

        override fun save(parts: String) {
            partsFolder.mkdirs()
            val next = File(partsFolder, "$id.new")
            next.writeText(parts)
            if (!next.renameTo(file)) throw IOException("Cannot note the progress of the download")
        }

        override fun clear() {
            file.delete()
        }
    }

    /** The runtime permission still needed before a file can be written, if any. */
    fun requiredPermission(): String? {
        if (Build.VERSION.SDK_INT >= 29 || settings.value.downloadTreeUri != null) return null
        val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
        return permission.takeIf { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
    }

    fun enqueue(request: DownloadRequest, fileName: String, private: Boolean) {
        if (request.url.startsWith("data:")) {
            val bytes = decodeDataUrl(request.url)
            if (bytes == null) mutableMessages.tryEmit("The file data is invalid")
            else saveBytes(fileName, request.mimeType, bytes, "data:", private)
            return
        }
        if (!request.url.startsWith("http://") && !request.url.startsWith("https://")) {
            mutableMessages.tryEmit("EVO can't download this kind of link")
            return
        }
        val record = DownloadRecord(
            id = UUID.randomUUID().toString(),
            url = request.url,
            fileName = fileName,
            mimeType = request.mimeType?.substringBefore(';')?.trim()?.ifEmpty { null } ?: "application/octet-stream",
            totalBytes = request.contentLength.takeIf { it > 0 } ?: -1,
            userAgent = request.userAgent,
            referrer = request.referrer,
            createdAt = System.currentTimeMillis(),
        )
        if (private) privateIds.add(record.id)
        start(record)
    }

    fun saveBytes(fileName: String, mimeType: String?, bytes: ByteArray, sourceUrl: String, private: Boolean = false) {
        val id = UUID.randomUUID().toString()
        if (private) privateIds.add(id)
        executor.execute {
            val record = DownloadRecord(
                id = id,
                url = sourceUrl.take(200),
                fileName = fileName,
                mimeType = mimeType?.substringBefore(';') ?: "application/octet-stream",
                totalBytes = bytes.size.toLong(),
                createdAt = System.currentTimeMillis(),
            )
            val result = runCatching {
                val target = DownloadTargets.create(context, settings.value.downloadTreeUri, fileName, record.mimeType)
                target.open(append = false).use { it.write(bytes) }
                target.finish()
                record.copy(
                    fileName = target.name, targetUri = target.location, receivedBytes = bytes.size.toLong(),
                    status = DownloadStatus.COMPLETED,
                )
            }.getOrElse { record.copy(status = DownloadStatus.FAILED, error = it.message) }
            persist(result)
            if (result.status == DownloadStatus.COMPLETED) notifyDone(result) else mutableMessages.tryEmit("Could not save $fileName")
        }
    }

    fun pause(id: String) {
        stops[id]?.set(Stop.PAUSE)
    }

    fun pauseAll() {
        stops.values.forEach { it.set(Stop.PAUSE) }
    }

    fun cancel(record: DownloadRecord) {
        val running = stops[record.id]
        if (running != null) {
            running.set(Stop.CANCEL)
        } else {
            executor.execute {
                record.targetUri?.let { DownloadTargets.existing(context, it, record.fileName)?.delete() }
                partsOf(record.id).clear()
                persist(record.copy(status = DownloadStatus.CANCELLED, targetUri = null, receivedBytes = 0))
            }
        }
    }

    fun resume(record: DownloadRecord) {
        if (!stops.containsKey(record.id) && record.url.startsWith("http")) start(record)
    }

    /** Starts again from the beginning into a new file. */
    fun restart(record: DownloadRecord) {
        if (stops.containsKey(record.id) || !record.url.startsWith("http")) return
        executor.execute {
            record.targetUri?.let { DownloadTargets.existing(context, it, record.fileName)?.delete() }
            partsOf(record.id).clear()
            // start() reads cookies, which must happen on the main thread.
            scope.launch { start(record.copy(targetUri = null, validator = null, receivedBytes = 0)) }
        }
    }

    fun remove(record: DownloadRecord, deleteFile: Boolean) {
        stops[record.id]?.set(Stop.CANCEL)
        executor.execute {
            partsOf(record.id).clear()
            if (deleteFile) record.targetUri?.let { DownloadTargets.existing(context, it, record.fileName)?.delete() }
            if (privateIds.remove(record.id)) privateRecords.update { list -> list.filterNot { it.id == record.id } }
            else runBlocking { repository.delete(record.id) }
        }
    }

    /**
     * Files downloaded in private tabs stay on the device, but their records are dropped with
     * the private session; downloads still running are dropped from the list when they finish.
     */
    fun endPrivateSession() {
        sessionEnded.addAll(privateIds)
        privateRecords.update { list -> list.filter { stops.containsKey(it.id) } }
    }

    fun isPrivate(record: DownloadRecord) = record.id in privateIds

    /** A private tab's file name isn't announced: it may finish long after that tab was left. */
    private fun announcedName(record: DownloadRecord) = if (isPrivate(record)) "a private file" else record.fileName

    fun openIntent(record: DownloadRecord): Intent? {
        val location = record.targetUri ?: return null
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(DownloadTargets.shareableUri(context, location), record.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun shareIntent(record: DownloadRecord): Intent? {
        val location = record.targetUri ?: return null
        val send = Intent(Intent.ACTION_SEND)
            .setType(record.mimeType)
            .putExtra(Intent.EXTRA_STREAM, DownloadTargets.shareableUri(context, location))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, record.fileName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun start(initial: DownloadRecord) {
        val stop = AtomicReference<Stop?>(null)
        stops[initial.id] = stop
        mutableActive.value = stops.size
        // Cookie access for the private profile has to be obtained on the main thread.
        val cookies = engine.get().cookieSource(if (initial.id in privateIds) ProfileKind.PRIVATE else ProfileKind.NORMAL)
        DownloadService.start(context)
        recordWriter.execute {
            persist(initial.copy(status = DownloadStatus.QUEUED, error = null))
            executor.execute {
                try {
                    transfer(initial, stop, cookies)
                } finally {
                    stops.remove(initial.id)
                    mutableProgress.update { it - initial.id }
                    mutableActive.value = stops.size
                    if (initial.id in sessionEnded) privateRecords.update { list -> list.filterNot { it.id == initial.id } }
                }
            }
        }
    }

    private fun transfer(initial: DownloadRecord, stop: AtomicReference<Stop?>, cookies: (String) -> String?) {
        if (stop.get() != null) {
            persist(initial.copy(status = if (stop.get() == Stop.CANCEL) DownloadStatus.CANCELLED else DownloadStatus.PAUSED))
            return
        }
        var record = initial
        val target = try {
            record.targetUri?.let { DownloadTargets.existing(context, it, record.fileName) }
                ?: DownloadTargets.create(context, settings.value.downloadTreeUri, record.fileName, record.mimeType)
                    .also { record = record.copy(validator = null) }
        } catch (e: IOException) {
            fail(record, e.message ?: "Cannot create the file")
            return
        } catch (e: SecurityException) {
            fail(record, "Permission to write the file was lost")
            return
        }
        record = record.copy(targetUri = target.location, fileName = target.name, status = DownloadStatus.RUNNING, error = null)
        persist(record)

        val meter = SpeedMeter()
        var lastShown = 0L
        var lastSaved = 0L
        val parts = partsOf(record.id)
        val connections = if (settings.value.fastDownloads) MAX_CONNECTIONS else 1
        var open = 1
        val result = HttpDownloader(cookies = cookies, opener = dns::open).download(
            TransferRequest(record.url, record.userAgent, record.referrer, record.validator, connections),
            target,
            { stop.get() != null },
            parts,
            onConnections = { open = it },
            onResponse = { info ->
                record = record.copy(totalBytes = info.totalBytes, validator = info.validator, receivedBytes = info.resumedFrom)
                persist(record)
            },
            onProgress = { bytes, total ->
                val now = System.currentTimeMillis()
                if (now - lastShown >= 400) {
                    lastShown = now
                    val speed = meter.sample(now, bytes)
                    mutableProgress.update { it + (record.id to Transfer(bytes, total, speed, open)) }
                }
                if (now - lastSaved >= 3_000) {
                    lastSaved = now
                    persist(record.copy(receivedBytes = bytes))
                }
            },
        )
        when (result) {
            is TransferResult.Completed -> {
                target.finish()
                val done = record.copy(status = DownloadStatus.COMPLETED, receivedBytes = result.bytes, totalBytes = result.bytes)
                persist(done)
                notifyDone(done)
            }
            is TransferResult.Cancelled -> if (stop.get() == Stop.CANCEL) {
                target.delete()
                parts.clear()
                persist(record.copy(status = DownloadStatus.CANCELLED, targetUri = null, receivedBytes = 0))
            } else {
                persist(record.copy(status = DownloadStatus.PAUSED, receivedBytes = result.bytes))
            }
            is TransferResult.Failed -> fail(record.copy(receivedBytes = result.bytes), result.reason)
        }
    }

    private fun fail(record: DownloadRecord, reason: String) {
        persist(record.copy(status = DownloadStatus.FAILED, error = reason))
        mutableMessages.tryEmit("${announcedName(record)}: $reason")
    }

    private fun persist(record: DownloadRecord) {
        if (record.id in privateIds) {
            privateRecords.update { list -> listOf(record) + list.filterNot { it.id == record.id } }
        } else {
            runBlocking { repository.save(record) }
        }
    }

    private fun notifyDone(record: DownloadRecord) {
        mutableMessages.tryEmit("Downloaded ${announcedName(record)}")
        val manager = context.getSystemService(NotificationManager::class.java)
        val open = Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_SHOW_DOWNLOADS)
        val pending = PendingIntent.getActivity(context, record.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, EvoApplication.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (isPrivate(record)) "Private download" else record.fileName)
            .setContentText("Download complete")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        if (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            manager.notify(record.id.hashCode(), notification)
        }
    }

    private fun decodeDataUrl(url: String): ByteArray? = runCatching {
        val comma = url.indexOf(',')
        val header = url.substring(5, comma)
        val body = url.substring(comma + 1)
        if (header.endsWith(";base64", ignoreCase = true)) Base64.decode(body, Base64.DEFAULT)
        else URLDecoder.decode(body.replace("+", "%2B"), "ISO-8859-1").toByteArray(Charsets.ISO_8859_1)
    }.getOrNull()

    private companion object {
        /** Only reached with servers that limit each connection; see ParallelTransfer. */
        const val MAX_CONNECTIONS = 32
    }
}
