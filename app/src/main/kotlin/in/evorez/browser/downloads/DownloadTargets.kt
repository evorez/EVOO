package `in`.evorez.browser.downloads

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** A created destination file that a transfer writes into. */
interface DownloadTarget : DownloadSink {
    val location: String
    val name: String

    /** Makes the finished file visible to other apps. */
    fun finish()
    fun delete()
}

private class ChannelOutput(private val channel: FileChannel, private val owner: Closeable) : PositionedOutput {
    constructor(stream: FileOutputStream) : this(stream.channel, stream)

    override fun write(buffer: ByteArray, count: Int, position: Long) {
        val bytes = ByteBuffer.wrap(buffer, 0, count)
        while (bytes.hasRemaining()) channel.write(bytes, position + bytes.position())
    }

    override fun truncate(size: Long) {
        channel.truncate(size)
    }

    override fun sync() = channel.force(false)
    override fun close() = owner.close()
}

private class ContentTarget(
    private val context: Context,
    private val uri: Uri,
    override val name: String,
    private val pending: Boolean,
) : DownloadTarget {
    override val location = uri.toString()

    override fun existingLength(): Long = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
    }.getOrDefault(0L).coerceAtLeast(0)

    override fun open(append: Boolean): OutputStream =
        context.contentResolver.openOutputStream(uri, if (append) "wa" else "rwt") ?: throw IOException("Cannot write the file")

    override fun openAt(): PositionedOutput? {
        val descriptor = runCatching { context.contentResolver.openFileDescriptor(uri, "rw") }.getOrNull() ?: return null
        // Some storage providers hand out a pipe, which can only be written from start to end.
        val seekable = runCatching { Os.lseek(descriptor.fileDescriptor, 0, OsConstants.SEEK_CUR) }.isSuccess
        if (!seekable) {
            descriptor.close()
            return null
        }
        return ChannelOutput(ParcelFileDescriptor.AutoCloseOutputStream(descriptor))
    }

    override fun finish() {
        if (pending && Build.VERSION.SDK_INT >= 29) {
            context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        }
    }

    override fun delete() {
        runCatching {
            if (DocumentsContract.isDocumentUri(context, uri)) DocumentsContract.deleteDocument(context.contentResolver, uri)
            else context.contentResolver.delete(uri, null, null)
        }
    }
}

private class FileTarget(private val context: Context, private val file: File) : DownloadTarget {
    override val location: String = Uri.fromFile(file).toString()
    override val name: String = file.name
    override fun existingLength() = file.length()
    override fun open(append: Boolean): OutputStream = FileOutputStream(file, append)
    override fun openAt(): PositionedOutput = RandomAccessFile(file, "rw").let { ChannelOutput(it.channel, it) }
    override fun finish() {
        android.media.MediaScannerConnection.scanFile(context, arrayOf(file.path), null, null)
    }

    override fun delete() {
        file.delete()
    }
}

object DownloadTargets {
    /** Creates an empty file in the chosen folder, or the system Downloads folder. */
    fun create(context: Context, treeUri: String?, fileName: String, mimeType: String): DownloadTarget {
        val resolver = context.contentResolver
        if (treeUri != null) {
            val tree = treeUri.toUri()
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val created = runCatching { DocumentsContract.createDocument(resolver, parent, mimeType, fileName) }.getOrNull()
                ?: throw IOException("Cannot write to the chosen folder. Pick it again in Settings.")
            return ContentTarget(context, created, displayName(context, created) ?: fileName, pending = false)
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("Cannot create the file")
            return ContentTarget(context, uri, displayName(context, uri) ?: fileName, pending = true)
        }
        @Suppress("DEPRECATION")
        val directory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot open the Downloads folder")
        val file = File(directory, FileNames.unique(fileName) { File(directory, it).exists() })
        if (!file.createNewFile()) throw IOException("Cannot create the file")
        return FileTarget(context, file)
    }

    /** Reopens a partially written destination, or null when it no longer exists. */
    fun existing(context: Context, location: String, fileName: String): DownloadTarget? {
        val uri = location.toUri()
        if (uri.scheme == "file") {
            val file = File(uri.path ?: return null)
            return if (file.isFile) FileTarget(context, file) else null
        }
        val readable = runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { true } }.getOrNull() == true
        if (!readable) return null
        val pending = uri.authority == MediaStore.AUTHORITY
        return ContentTarget(context, uri, fileName, pending)
    }

    /** A URI other apps can be granted access to. */
    fun shareableUri(context: Context, location: String): Uri {
        val uri = location.toUri()
        return if (uri.scheme == "file") {
            FileProvider.getUriForFile(context, "${context.packageName}.files", File(requireNotNull(uri.path)))
        } else {
            uri
        }
    }

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
}
