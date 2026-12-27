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
import androidx.core.net.toUri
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
import java.io.FileInputStream
import java.io.IOException
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Transfer(val bytes: Long, val total: Long, val bytesPerSecond: Long)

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
    private val chunkExecutor = Executors.newFixedThreadPool(8)
    /** Part-file locations by chunk index, for one record each; in-memory only. */
    private val chunkParts = ConcurrentHashMap<String, ConcurrentHashMap<Int, String>>()

    /** Writes the first record of each transfer, so queued downloads are listed immediately. */
    private val recordWriter = Executors.newSingleThreadExecutor()
    /** Serialized record writes: ordered like the old blocking saves, but never blocking a worker. */
    private val writerDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val writerScope = CoroutineScope(SupervisorJob() + writerDispatcher)
    private val stops = ConcurrentHashMap<String, AtomicReference<Stop?>>()
    private val privateRecords = MutableStateFlow<List<DownloadRecord>>(emptyList())
    private val privateIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    /** Ids the user removed; a late progress persist must not resurrect them. */
    private val removedIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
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

    init {
        scope.launch { repository.markInterrupted() }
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
            // start() reads cookies, which must happen on the main thread.
            scope.launch { start(record.copy(targetUri = null, validator = null, receivedBytes = 0)) }
        }
    }

    fun remove(record: DownloadRecord, deleteFile: Boolean) {
        removedIds.add(record.id)
        stops[record.id]?.set(Stop.CANCEL)
        executor.execute {
            if (deleteFile) record.targetUri?.let { DownloadTargets.existing(context, it, record.fileName)?.delete() }
            deleteParts(record)
            chunkParts.remove(record.id)
            if (privateIds.remove(record.id)) privateRecords.update { list -> list.filterNot { it.id == record.id } }
            else writerScope.launch { repository.delete(record.id) }
        }
    }

    /** Removes several records at once (clear-all and delete-selected in Downloads). */
    fun removeAll(records: List<DownloadRecord>, deleteFile: Boolean) {
        records.forEach { remove(it, deleteFile) }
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
        val cookies = engine.get().cookieSource(if (initial.id in privateIds) ProfileKind.Private else ProfileKind.Normal)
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
        if (settings.value.fastDownloads && initial.url.startsWith("http")) {
            val request = TransferRequest(initial.url, initial.userAgent, initial.referrer, initial.validator)
            val probe = runCatching { HttpDownloader(cookies = cookies, opener = dns::open).probeRanges(request) }.getOrNull()
            if (probe != null && probe.totalBytes >= CHUNK_MIN_BYTES) {
                transferChunked(initial, stop, cookies, probe)
                return
            }
        }
        transferStream(initial, stop, cookies)
    }

    private fun transferStream(initial: DownloadRecord, stop: AtomicReference<Stop?>, cookies: (String) -> String?) {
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
        val result = HttpDownloader(cookies = cookies, opener = dns::open).download(
            TransferRequest(record.url, record.userAgent, record.referrer, record.validator),
            target,
            { stop.get() != null },
            onResponse = { info ->
                record = record.copy(totalBytes = info.totalBytes, validator = info.validator, receivedBytes = info.resumedFrom)
                persist(record)
            },
            onProgress = { bytes, total ->
                val now = System.currentTimeMillis()
                if (now - lastShown >= 400) {
                    lastShown = now
                    val speed = meter.sample(now, bytes)
                    mutableProgress.update { it + (record.id to Transfer(bytes, total, speed)) }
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
                persist(record.copy(status = DownloadStatus.CANCELLED, targetUri = null, receivedBytes = 0))
            } else {
                persist(record.copy(status = DownloadStatus.PAUSED, receivedBytes = result.bytes))
            }
            is TransferResult.Failed -> fail(record.copy(receivedBytes = result.bytes), result.reason)
        }
    }

    /**
     * 2X mode: the file is split into [CHUNKS] byte ranges fetched in parallel into
     * part files beside the pre-created destination, then merged into it. Pausing
     * keeps the parts for a same-session resume; cancelling deletes them.
     */
    private fun transferChunked(
        initial: DownloadRecord,
        stop: AtomicReference<Stop?>,
        cookies: (String) -> String?,
        probe: RangeProbe,
    ) {
        var record = initial
        val total = probe.totalBytes
        // The file changed since the parts were fetched: start over clean.
        if (record.validator != null && probe.validator != null && record.validator != probe.validator) {
            deleteParts(record)
            chunkParts.remove(record.id)
            record.targetUri?.let { runCatching { DownloadTargets.existing(context, it, record.fileName)?.delete() } }
            record = record.copy(targetUri = null, validator = null, receivedBytes = 0)
        }
        val finalTarget = try {
            record.targetUri?.let { DownloadTargets.existing(context, it, record.fileName) }
                ?: DownloadTargets.create(context, settings.value.downloadTreeUri, record.fileName, record.mimeType)
        } catch (e: IOException) {
            fail(record, e.message ?: "Cannot create the file")
            return
        } catch (e: SecurityException) {
            fail(record, "Permission to write the file was lost")
            return
        }
        if (finalTarget == null) {
            fail(record, "Cannot create the file")
            return
        }
        record = record.copy(
            targetUri = finalTarget.location,
            fileName = finalTarget.name,
            validator = probe.validator ?: record.validator,
            totalBytes = total,
            status = DownloadStatus.RUNNING,
            error = null,
        )
        persist(record)

        val chunkSize = (total + CHUNKS - 1) / CHUNKS
        val current = Array(CHUNKS) { AtomicLong(0) }
        val failure = AtomicReference<String?>(null)
        val latch = CountDownLatch(CHUNKS)
        val meter = SpeedMeter()
        val progressLock = Any()
        var lastShown = 0L
        var lastSaved = 0L
        fun aggregate(): Long = current.sumOf { it.get() }

        for (index in 0 until CHUNKS) {
            val start = index * chunkSize
            val end = minOf(start + chunkSize, total) - 1
            if (start > end) {
                latch.countDown()
                continue
            }
            chunkExecutor.execute {
                try {
                    val knownLocation = chunkParts[record.id]?.get(index)
                    val part = knownLocation?.let { DownloadTargets.existing(context, it, partName(record.fileName, index)) }
                        ?: DownloadTargets.create(context, settings.value.downloadTreeUri, partName(record.fileName, index), record.mimeType)
                            .also { created ->
                                chunkParts.computeIfAbsent(record.id) { ConcurrentHashMap() }[index] = created.location
                            }
                    current[index].set(part.existingLength().coerceIn(0, end - start + 1))
                    val request = TransferRequest(record.url, record.userAgent, record.referrer, probe.validator)
                    val result = HttpDownloader(cookies = cookies, opener = dns::open).downloadRange(
                        request, part, start, end,
                        isCancelled = { stop.get() != null || failure.get() != null },
                        onProgress = { bytes ->
                            current[index].set(bytes)
                            val now = System.currentTimeMillis()
                            synchronized(progressLock) {
                                if (now - lastShown >= 400) {
                                    lastShown = now
                                    val received = aggregate()
                                    val speed = meter.sample(now, received)
                                    mutableProgress.update { it + (record.id to Transfer(received, total, speed)) }
                                }
                                if (now - lastSaved >= 3_000) {
                                    lastSaved = now
                                    persist(record.copy(receivedBytes = aggregate()))
                                }
                            }
                        },
                    )
                    if (result is TransferResult.Failed) failure.compareAndSet(null, result.reason)
                } catch (e: Exception) {
                    failure.compareAndSet(null, e.message ?: "Network error")
                } finally {
                    latch.countDown()
                }
            }
        }
        latch.await()
        val received = aggregate()
        val failureError = failure.get()
        when {
            stop.get() == Stop.CANCEL -> {
                deleteParts(record)
                chunkParts.remove(record.id)
                runCatching { finalTarget.delete() }
                persist(record.copy(status = DownloadStatus.CANCELLED, targetUri = null, receivedBytes = 0))
            }
            failureError != null -> fail(record.copy(receivedBytes = received), failureError)
            stop.get() == Stop.PAUSE -> persist(record.copy(status = DownloadStatus.PAUSED, receivedBytes = received))
            else -> {
                try {
                    mergeParts(record, finalTarget)
                    deleteParts(record)
                    chunkParts.remove(record.id)
                    val done = record.copy(status = DownloadStatus.COMPLETED, receivedBytes = total, totalBytes = total)
                    persist(done)
                    notifyDone(done)
                } catch (e: Exception) {
                    fail(record.copy(receivedBytes = received), e.message ?: "Could not finish the file")
                }
            }
        }
    }

    private fun partName(fileName: String, index: Int): String = "$fileName.part$index"

    private fun mergeParts(record: DownloadRecord, target: DownloadTarget) {
        val parts = chunkParts[record.id]
        target.open(false).use { output ->
            for (index in 0 until CHUNKS) {
                val location = parts?.get(index) ?: continue
                val uri = location.toUri()
                val input = if (uri.scheme == "file") FileInputStream(File(requireNotNull(uri.path)))
                else context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot read a part file")
                input.use { it.copyTo(output) }
            }
        }
        target.finish()
    }

    private fun deleteParts(record: DownloadRecord) {
        chunkParts[record.id]?.values?.forEach { location ->
            runCatching { DownloadTargets.existing(context, location, record.fileName)?.delete() }
        }
    }

    private fun fail(record: DownloadRecord, reason: String) {
        persist(record.copy(status = DownloadStatus.FAILED, error = reason))
        mutableMessages.tryEmit("${announcedName(record)}: $reason")
    }

    private fun persist(record: DownloadRecord) {
        if (record.id in removedIds) return
        if (record.id in privateIds) {
            privateRecords.update { list -> listOf(record) + list.filterNot { it.id == record.id } }
        } else {
            writerScope.launch {
                if (record.id !in removedIds) repository.save(record)
            }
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
        const val CHUNKS = 4
        const val CHUNK_MIN_BYTES = 4L * 1024 * 1024
    }
}
