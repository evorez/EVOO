package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.shareText

@Composable
fun MenuSheet(onDismiss: () -> Unit, onFind: () -> Unit, onSite: () -> Unit) {
    val scope = app
    val vm = scope.vm
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val page by vm.page.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val bookmarks by scope.container.bookmarks.all.collectAsStateWithLifecycle(emptyList())
    val tab = tabs.selected
    val url = tab?.url.orEmpty()
    val onPage = !UrlDisplay.isNewTab(url) && url.startsWith("http")
    val bookmarked = onPage && bookmarks.any { it.url == url }
    var qr by remember { mutableStateOf(false) }

    EvoSheet("Menu", onDismiss) { dismiss ->
        fun open(screen: Screen) {
            dismiss()
            scope.nav.open(screen)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            EvoIconButton(Glyphs.Back, "Back", { vm.goBack(); dismiss() }, enabled = onPage && vm.canGoBackInTab)
            EvoIconButton(Glyphs.Forward, "Forward", { vm.goForward(); dismiss() }, enabled = onPage && page.canGoForward)
            EvoIconButton(Glyphs.Reload, "Reload", { vm.reload(); dismiss() }, enabled = onPage)
            EvoIconButton(
                if (bookmarked) Glyphs.BookmarkFilled else Glyphs.Bookmark,
                if (bookmarked) "Remove bookmark" else "Bookmark this page",
                { vm.toggleBookmark() },
                enabled = onPage,
                tint = if (bookmarked) Evo.colors.accent else Evo.colors.text,
            )
            EvoIconButton(Glyphs.Share, "Share", { scope.activity.shareText(url, page.title); dismiss() }, enabled = onPage)
        }

        @Composable
        fun item(title: String, glyph: Glyph, enabled: Boolean = true, subtitle: String? = null, onClick: () -> Unit) {
            ListRow(title, glyph = glyph, enabled = enabled, subtitle = subtitle, onClick = onClick)
        }
        item("New tab", Glyphs.Plus) {
            vm.newTab(private = false)
            dismiss()
        }
        item("New private tab", Glyphs.Private) {
            vm.newTab(private = true)
            dismiss()
        }
        item("Bookmarks", Glyphs.Bookmark) { open(Screen.Bookmarks) }
        item("History", Glyphs.History) { open(Screen.History) }
        item("Downloads", Glyphs.Download) { open(Screen.Downloads) }
        item("Reading list", Glyphs.Reader) { open(Screen.ReadingList) }
        if (onPage) {
            val readable = tab != null && vm.readerAvailable[tab.id] == true
            item("Reader view", Glyphs.TextSize, subtitle = if (readable) null else "No article found on this page", enabled = readable) {
                open(Screen.Reader())
            }
            item("Find in page", Glyphs.FindInPage) {
                dismiss()
                onFind()
            }
            ListRow(
                "Desktop site", glyph = Glyphs.Desktop, onClick = { vm.toggleDesktopMode(); dismiss() },
                trailing = { EvoSwitch(tab?.desktopMode == true, null, label = "Desktop site") },
            )
            item("Site settings", Glyphs.Lock) {
                dismiss()
                onSite()
            }
            item("Add to Home screen", Glyphs.AddToHome) {
                if (!pinShortcut(scope.activity, url, page.title)) vm.message = UiMessage("Your launcher doesn't support shortcuts")
                dismiss()
            }
            item("Print or save as PDF", Glyphs.Print) {
                dismiss()
                val current = session
                if (current == null || !printPage(scope.activity, current, page.title)) vm.message = UiMessage("This page can't be printed")
            }
            item("Save page for offline", Glyphs.Download, subtitle = "A web archive in your Downloads folder") {
                dismiss()
                session?.let { current ->
                    savePageArchive(scope.activity, scope.container, current, url, page.title) {
                        vm.message = UiMessage("Could not save this page")
                    }
                }
            }
            item("Show QR code", Glyphs.QrCode) { qr = true }
        }
        item("Privacy dashboard", Glyphs.ShieldCheck) { open(Screen.Privacy) }
        item("Settings", Glyphs.Settings) { open(Screen.Settings()) }
        if (qr) QrDialog(url) { qr = false }
    }
}
