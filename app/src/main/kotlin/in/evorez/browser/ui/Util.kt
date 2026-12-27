package `in`.evorez.browser.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.text.format.DateUtils
import java.io.ByteArrayOutputStream
import java.text.DateFormat
import java.util.Date
import kotlin.math.ln
import kotlin.math.pow

fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "Unknown size"
    if (bytes < 1024) return "$bytes B"
    val unit = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(1, 4)
    val value = bytes / 1024.0.pow(unit)
    val suffix = listOf("KB", "MB", "GB", "TB")[unit - 1]
    return if (value >= 100) "${value.toInt()} $suffix" else "%.1f %s".format(value, suffix)
}

fun formatRelative(time: Long): String {
    val now = System.currentTimeMillis()
    if (now - time in 0 until DateUtils.MINUTE_IN_MILLIS) return "Just now"
    return DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
}

fun formatDay(time: Long): String = when {
    DateUtils.isToday(time) -> "Today"
    DateUtils.isToday(time + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
    else -> DateFormat.getDateInstance(DateFormat.FULL).format(Date(time))
}

fun formatDate(time: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))

/** Copies to the clipboard, flagging private-tab content so keyboards don't preview it. */
fun Context.copyText(label: String, text: String, sensitive: Boolean = false) {
    val clip = ClipData.newPlainText(label, text)
    if (sensitive) {
        val key = if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE"
        clip.description.extras = PersistableBundle().apply { putBoolean(key, true) }
    }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

fun Context.shareText(text: String, title: String? = null) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    if (title != null) send.putExtra(Intent.EXTRA_SUBJECT, title)
    startActivity(Intent.createChooser(send, null))
}

/** Reads a small text file the user picked; null when it can't be read or is over [limit] bytes. */
internal fun Context.readText(uri: Uri, limit: Int): String? = runCatching {
    contentResolver.openInputStream(uri)?.use { stream ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (output.size() <= limit) {
            val count = stream.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
        }
        if (output.size() > limit) null else output.toByteArray().decodeToString()
    }
}.getOrNull()

internal fun Context.writeText(uri: Uri, text: String): Boolean = runCatching {
    val out = contentResolver.openOutputStream(uri, "wt") ?: return@runCatching false
    out.use { it.write(text.toByteArray()) }
    true
}.getOrDefault(false)
