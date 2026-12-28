package `in`.evorez.browser.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import `in`.evorez.browser.tabs.SessionCodec
import `in`.evorez.browser.tabs.TabsState
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.Executors

/**
 * Disk persistence for normal tabs: the tab list, each tab's back/forward state and
 * its overview thumbnail. Private tabs are never written.
 */
class SessionFiles(context: Context) {
    private val root = File(context.filesDir, "session")
    private val tabsFile = File(root, "tabs.json")
    private val states = File(root, "state")
    private val thumbnails = File(context.cacheDir, "thumbnails")
    private val writer = Executors.newSingleThreadExecutor()

    fun load(): TabsState? = runCatching { SessionCodec.decode(tabsFile.readText()) }.getOrNull()

    fun save(state: TabsState) {
        val encoded = SessionCodec.encode(state)
        val keep = state.normalTabs.mapTo(HashSet()) { it.id }
        writer.execute {
            root.mkdirs()
            writeAtomically(tabsFile, encoded.toByteArray())
            prune(states, keep)
            prune(thumbnails, keep)
        }
    }

    fun saveState(tabId: String, url: String, state: ByteArray) = writer.execute {
        states.mkdirs()
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeUTF(url.take(20_000))
            out.write(state)
        }
        writeAtomically(File(states, safe(tabId)), bytes.toByteArray())
    }

    /** The saved engine state, only if it was taken while the tab showed [url]. */
    fun loadState(tabId: String, url: String): ByteArray? = runCatching {
        DataInputStream(File(states, safe(tabId)).inputStream().buffered()).use { input ->
            if (input.readUTF() != url.take(20_000)) null else input.readBytes()
        }
    }.getOrNull()

    fun saveThumbnail(tabId: String, bitmap: Bitmap) = writer.execute {
        thumbnails.mkdirs()
        runCatching {
            File(thumbnails, safe(tabId)).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        }
    }

    fun loadThumbnail(tabId: String): Bitmap? =
        File(thumbnails, safe(tabId)).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) }

    /** Drops a tab's saved page state and thumbnail (a profile move leaves no copy behind). */
    fun forgetTab(tabId: String) = writer.execute {
        File(states, safe(tabId)).delete()
        File(thumbnails, safe(tabId)).delete()
    }

    fun clear() = writer.execute {
        root.deleteRecursively()
        thumbnails.deleteRecursively()
    }

    private fun safe(tabId: String) = tabId.filter { it.isLetterOrDigit() || it == '-' }

    private fun prune(directory: File, keep: Set<String>) {
        directory.listFiles()?.forEach { if (it.name !in keep) it.delete() }
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        runCatching {
            val temporary = File(target.parentFile, target.name + ".tmp")
            temporary.writeBytes(bytes)
            temporary.renameTo(target)
        }
    }
}
