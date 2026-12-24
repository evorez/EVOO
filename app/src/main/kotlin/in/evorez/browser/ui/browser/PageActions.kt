package `in`.evorez.browser.ui.browser

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.print.PrintManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.qrcode.QRCodeWriter
import `in`.evorez.browser.AppContainer
import `in`.evorez.browser.MainActivity
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.downloads.FileNames
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.model.hostOf
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens the system print dialog, which can also save the page as a PDF. */
fun printPage(activity: MainActivity, session: EngineSession, title: String): Boolean {
    val name = title.ifBlank { "EVO page" }.take(80)
    val adapter = session.createPrintAdapter(name) ?: return false
    activity.getSystemService(PrintManager::class.java).print(name, adapter, null)
    return true
}

/** Saves a self-contained web archive of the page into Downloads. */
fun savePageArchive(context: Context, container: AppContainer, session: EngineSession, url: String, title: String, onFailed: () -> Unit) {
    val temporary = File(context.cacheDir, "shared/page-${System.currentTimeMillis()}.mht")
    temporary.parentFile?.mkdirs()
    val name = FileNames.sanitize("${title.ifBlank { hostOf(url) ?: "page" }.take(80)}.mht")
    val private = session.profile == ProfileKind.PRIVATE
    session.saveArchive(temporary.path) { saved ->
        container.scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { temporary.readBytes() }.getOrNull().also { temporary.delete() }
            }
            if (saved && bytes != null) container.downloads.saveBytes(name, "multipart/related", bytes, url, private)
            else onFailed()
        }
    }
}

/** Asks the launcher to pin a shortcut that opens [url] in EVO. */
fun pinShortcut(context: Context, url: String, title: String): Boolean {
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
    val label = title.ifBlank { hostOf(url) ?: url }
    val intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(url.toUri())
    val shortcut = ShortcutInfoCompat.Builder(context, "site-" + url.hashCode())
        .setShortLabel(label.take(24))
        .setLongLabel(label.take(80))
        .setIcon(IconCompat.createWithAdaptiveBitmap(monogram(url, label)))
        .setIntent(intent)
        .build()
    return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
}

private fun monogram(url: String, label: String): Bitmap {
    val host = hostOf(url)?.removePrefix("www.") ?: label
    val letter = host.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "E"
    val hue = ((host.hashCode() and 0x7fffffff) % 360).toFloat()
    val size = 432
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.35f, 0.35f)))
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = size * 0.34f
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.NORMAL)
    }
    canvas.drawText(letter, size / 2f, size / 2f - (paint.ascent() + paint.descent()) / 2, paint)
    return bitmap
}

private fun qrBitmap(text: String, size: Int = 720): Bitmap? = try {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 2))
    val pixels = IntArray(size * size) { i -> if (matrix.get(i % size, i / size)) -0x1000000 else -0x1 }
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
} catch (e: WriterException) {
    null
}

@Composable
fun QrDialog(url: String, onDismiss: () -> Unit) {
    val bitmap = remember(url) { qrBitmap(url) }
    EvoDialog(title = "Scan to open", onDismiss = onDismiss, confirmText = null, dismissText = "Close") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (bitmap != null) {
                Image(
                    bitmap.asImageBitmap(), contentDescription = "QR code for this address",
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.size(240.dp).background(androidx.compose.ui.graphics.Color.White),
                )
            } else {
                Text("This address is too long for a QR code.", style = Evo.type.body, color = Evo.colors.text)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(url, style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
    }
}
