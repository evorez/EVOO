package `in`.evorez.browser.ui.browser

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.shareText

/** What holding the address offers. [url] is empty on the new tab page. */
@Composable
internal fun AddressMenu(url: String, onDismiss: () -> Unit) {
    val scope = app
    val vm = scope.vm
    val settings = settingsState()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val page by vm.page.collectAsStateWithLifecycle()
    val context = scope.activity
    var qr by remember { mutableStateOf(false) }

    EvoSheet("Page actions", onDismiss) { dismiss ->
        if (url.isNotEmpty()) {
            Text(
                url, style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 2.dp, bottom = 12.dp),
            )
            ListRow("Copy link", glyph = Glyphs.Copy, onClick = {
                context.copyText("Link", url, sensitive = tabs.privateMode && settings.markPrivateClipboardSensitive)
                vm.message = UiMessage("Link copied")
                dismiss()
            })
            ListRow("Share", glyph = Glyphs.Share, onClick = {
                context.shareText(url, page.title)
                dismiss()
            })
            ListRow("QR code", glyph = Glyphs.QrCode, onClick = { qr = true })
        }
        ListRow("Paste and go", glyph = Glyphs.Clipboard, onClick = {
            val text = context.clipboardText()
            if (text != null) vm.submit(text) else vm.message = UiMessage("Nothing to paste")
            dismiss()
        })
        if (url.isNotEmpty() && !vm.toolbarMinimized) {
            ListRow("Shrink the address bar to a dot", glyph = Glyphs.Pin, onClick = {
                vm.toolbarMinimized = true
                dismiss()
            })
        }
        ListRow("History", glyph = Glyphs.History, onClick = {
            dismiss()
            scope.nav.open(Screen.History)
        })
        if (qr) QrDialog(url) { qr = false }
    }
}

/** Text on the clipboard that could be an address or a search, or null. */
internal fun Context.clipboardText(): String? {
    val clip = getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 } ?: return null
    return clip.getItemAt(0)?.coerceToText(this)?.toString()?.trim()?.take(4_000)?.ifEmpty { null }
}
