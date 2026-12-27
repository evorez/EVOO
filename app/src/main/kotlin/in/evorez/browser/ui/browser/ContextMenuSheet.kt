package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.engine.ContextTarget
import `in`.evorez.browser.engine.DownloadRequest
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.shareText

/** Long-press menu for links and images. */
@Composable
fun ContextMenuSheet(source: EngineSession, target: ContextTarget) {
    val scope = app
    val vm = scope.vm
    val context = LocalContext.current
    val settings = settingsState()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val page by vm.page.collectAsStateWithLifecycle()
    val private = source.profile == ProfileKind.Private
    val link = target.linkUrl?.takeIf { it.isNotBlank() }
    val image = target.imageUrl?.takeIf { it.isNotBlank() }
    val main = link ?: image ?: return

    fun web(url: String) = url.startsWith("http://") || url.startsWith("https://")

    fun download(url: String) {
        val userAgent = scope.container.engine.defaultUserAgent(context)
        vm.requestDownload(source, DownloadRequest(url, userAgent, null, null, -1, page.url.takeIf { web(it) }))
    }

    fun copy(label: String, url: String) {
        context.copyText(label, url, sensitive = private && settings.markPrivateClipboardSensitive)
        vm.message = UiMessage("$label copied")
    }

    EvoSheet("Link options", onDismiss = { vm.contextTarget = null }) { dismiss ->
        Text(
            main.take(300), style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 2.dp, bottom = 12.dp),
        )
        fun run(action: () -> Unit) {
            action()
            dismiss()
        }
        if (link != null && web(link)) {
            val opener = tabs.selectedId
            ListRow("Open in new tab", glyph = Glyphs.Plus, onClick = { run { vm.newTab(link, private, openerId = opener) } })
            ListRow("Open in new tab group", glyph = Glyphs.Grid, onClick = { run { vm.openInNewGroup(link, private, opener) } })
            ListRow("Open in background", glyph = Glyphs.TabSquare, onClick = {
                run {
                    if (vm.newTab(link, private, select = false, openerId = opener) != null) vm.message = UiMessage("Opened in a new tab")
                }
            })
            if (!private) ListRow("Open in private tab", glyph = Glyphs.Private, onClick = { run { vm.newTab(link, private = true) } })
            ListRow("Download link", glyph = Glyphs.Download, onClick = { run { download(link) } })
        }
        if (link != null) {
            GroupBreak(12.dp)
            ListRow("Copy link address", glyph = Glyphs.Copy, onClick = { run { copy("Link", link) } })
            ListRow("Share link", glyph = Glyphs.Share, onClick = { run { context.shareText(link) } })
        }
        if (image != null) {
            GroupBreak(12.dp)
            if (web(image)) ListRow("Open image in new tab", glyph = Glyphs.Globe, onClick = { run { vm.newTab(image, private) } })
            ListRow("Download image", glyph = Glyphs.Download, onClick = { run { download(image) } })
            if (web(image)) ListRow("Copy image address", glyph = Glyphs.Copy, onClick = { run { copy("Image address", image) } })
        }
        target.text?.takeIf { it.isNotBlank() && it != main }?.let { text ->
            ListRow("Copy link text", glyph = Glyphs.Copy, onClick = { run { copy("Text", text) } })
        }
    }
}
