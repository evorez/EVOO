package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.LocalCardColor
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
        if (onPage) {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val each = Modifier.weight(1f)
                ActionTile(Glyphs.Share, "Share", each) { scope.activity.shareText(url, page.title); dismiss() }
                ActionTile(
                    if (bookmarked) Glyphs.BookmarkFilled else Glyphs.Bookmark, if (bookmarked) "Saved" else "Save", each,
                    description = if (bookmarked) "Remove bookmark" else "Bookmark this page", highlighted = bookmarked,
                ) { vm.toggleBookmark() }
                ActionTile(Glyphs.Reload, "Reload", each) { vm.reload(); dismiss() }
                ActionTile(Glyphs.Forward, "Forward", each, enabled = page.canGoForward) { vm.goForward(); dismiss() }
            }
        }

        @Composable
        fun item(title: String, glyph: Glyph, enabled: Boolean = true, subtitle: String? = null, value: String? = null, onClick: () -> Unit) {
            ListRow(title, glyph = glyph, enabled = enabled, subtitle = subtitle, value = value, onClick = onClick)
        }
        item("All tabs", Glyphs.Tabs, value = tabs.visibleTabs.size.toString()) {
            vm.captureThumbnail()
            open(Screen.Tabs)
        }
        item("New tab", Glyphs.Plus) {
            vm.newTab(private = false)
            dismiss()
        }
        item("New private tab", Glyphs.Private) {
            vm.newTab(private = true)
            dismiss()
        }
        GroupBreak(12.dp)
        item("Bookmarks", Glyphs.Bookmark) { open(Screen.Bookmarks) }
        item("Reading list", Glyphs.Reader) { open(Screen.ReadingList) }
        item("History", Glyphs.Clock) { open(Screen.History) }
        item("Downloads", Glyphs.Download) { open(Screen.Downloads) }
        GroupBreak(12.dp)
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
            item("Site settings", Glyphs.Sliders) {
                dismiss()
                onSite()
            }
            GroupBreak(12.dp)
            item("Add to Home screen", Glyphs.AddToHome) {
                if (!pinShortcut(scope.activity, url, page.title)) vm.message = UiMessage("Your launcher doesn't support shortcuts")
                dismiss()
            }
            item("Print or save as PDF", Glyphs.Print) {
                dismiss()
                val current = session
                if (current == null || !printPage(scope.activity, current, page.title)) vm.message = UiMessage("This page can't be printed")
            }
            item("Save page for offline", Glyphs.Save, subtitle = "A web archive in your Downloads folder") {
                dismiss()
                session?.let { current ->
                    savePageArchive(scope.activity, scope.container, current, url, page.title) {
                        vm.message = UiMessage("Could not save this page")
                    }
                }
            }
            item("Show QR code", Glyphs.QrCode) { qr = true }
            GroupBreak(12.dp)
        }
        item("Privacy dashboard", Glyphs.ShieldCheck) { open(Screen.Privacy) }
        item("Settings", Glyphs.Settings) { open(Screen.Settings()) }
        if (qr) QrDialog(url) { qr = false }
    }
}

/** A card with a symbol over its name, for what is done most. */
@Composable
internal fun ActionTile(
    glyph: Glyph,
    label: String,
    modifier: Modifier = Modifier,
    description: String = label,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val color = LocalCardColor.current ?: Evo.colors.surface
    Column(
        modifier
            .clip(RoundedCornerShape(Evo.glass.corner(22.dp)))
            .background(color)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                if (enabled) onClick { onClick(); true } else disabled()
            }
            .alpha(if (enabled) 1f else 0.35f)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EvoIcon(glyph, null, tint = Evo.colors.accent, size = 24.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            label, style = Evo.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (highlighted) Evo.colors.accent else Evo.colors.text,
        )
    }
}
