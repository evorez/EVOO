package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoPalette.Tiles
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.LocalCardColor
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.dns.DnsProfiles
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settingsState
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

        fun run(action: () -> Unit) {
            dismiss()
            action()
        }
        val readable = tab != null && vm.readerAvailable[tab.id] == true
        if (onPage) {
            PageHeader(url, page.title) { run { scope.activity.shareText(url, page.title) } }
            TileRow {
                val each = Modifier.weight(1f)
                ActionTile(
                    if (bookmarked) Glyphs.StarFilled else Glyphs.Star, if (bookmarked) "Saved" else "Save", each,
                    description = if (bookmarked) "Remove bookmark" else "Bookmark this page", highlighted = bookmarked,
                ) { vm.toggleBookmark() }
                ActionTile(Glyphs.FindInPage, "Find", each, description = "Find in page") { run(onFind) }
                ActionTile(Glyphs.TextSize, "Reader", each, description = "Reader view", enabled = readable) { open(Screen.Reader()) }
                if (page.media.isVideo && page.media.width > 0 && scope.activity.hasPip) {
                    ActionTile(Glyphs.PictureInPicture, "Pop out", each, description = "Picture in picture") { run(scope.activity::enterPip) }
                } else {
                    ActionTile(Glyphs.Reload, "Reload", each) { run(vm::reload) }
                }
            }
        }
        TileRow {
            val each = Modifier.weight(1f)
            PlaceTile(Glyphs.Bookmark, "Bookmarks", Tiles.Blue, each) { open(Screen.Bookmarks) }
            PlaceTile(Glyphs.Reader, "Reading list", Tiles.Orange, each) { open(Screen.ReadingList) }
            PlaceTile(Glyphs.Clock, "History", Tiles.Purple, each) { open(Screen.History) }
            PlaceTile(Glyphs.Download, "Downloads", Tiles.Green, each) { open(Screen.Downloads) }
        }

        @Composable
        fun item(title: String, glyph: Glyph, value: String? = null, onClick: () -> Unit) {
            ListRow(title, glyph = glyph, glyphTint = Evo.colors.text, value = value, onClick = onClick)
        }
        item("New tab", Glyphs.Plus) { run { vm.newTab(private = false) } }
        item("New stealth tab", Glyphs.Private) { run { vm.newTab(private = true) } }
        item("All tabs", Glyphs.Tabs, value = tabs.visibleTabs.size.toString()) {
            vm.captureThumbnail()
            open(Screen.Tabs)
        }
        GroupBreak(12.dp)
        item("Privacy dashboard", Glyphs.ShieldCheck, value = vm.blockedOnPage().takeIf { onPage && it > 0 }?.let { "$it blocked" }) { open(Screen.Privacy) }
        item("Settings", Glyphs.Settings) { open(Screen.Settings()) }
        // One-tap shortcuts: encrypted DNS and dark/light websites, without
        // opening Settings. Tapping applies the choice and closes the menu.
        ShortcutChips(
            onDns = { id -> run { scope.container.updateSettings { it.copy(encryptedDnsProfileId = id) } } },
            onDarkToggle = { run { scope.container.updateSettings { it.copy(websiteDarkMode = !it.websiteDarkMode) } } },
        )
        if (onPage) {
            GroupBreak(12.dp)
            // Back and Forward live here now, not on the toolbar's floating bar.
            ListRow(
                "Back", glyph = Glyphs.Back, glyphTint = Evo.colors.text, enabled = page.canGoBack,
                onClick = { run { vm.goBack() } },
            )
            ListRow(
                "Forward", glyph = Glyphs.Forward, glyphTint = Evo.colors.text, enabled = page.canGoForward,
                onClick = { run(vm::goForward) },
            )
            ListRow(
                "Desktop site", glyph = Glyphs.Desktop, glyphTint = Evo.colors.text, onClick = { run(vm::toggleDesktopMode) },
                trailing = { EvoSwitch(tab?.desktopMode == true, null, label = "Desktop site") },
            )
            item("Site settings", Glyphs.Sliders) { run(onSite) }
            item("Add to Home screen", Glyphs.AddToHome) {
                run { if (!pinShortcut(scope.activity, url, page.title)) vm.message = UiMessage("Your launcher doesn't support shortcuts") }
            }
            item("Print or save as PDF", Glyphs.Print) {
                run {
                    val current = session
                    if (current == null || !printPage(scope.activity, current, page.title)) vm.message = UiMessage("This page can't be printed")
                }
            }
            item("Save page for offline", Glyphs.Save) {
                run {
                    session?.let { current ->
                        savePageArchive(scope.activity, scope.container, current, url, page.title) {
                            vm.message = UiMessage("Could not save this page")
                        }
                    }
                }
            }
            item("Show QR code", Glyphs.QrCode) { qr = true }
        }
        if (qr) QrDialog(url) { qr = false }
    }
}

/**
 * One-tap shortcuts at the foot of the menu: the encrypted-DNS resolver and
 * dark websites. Both write the same settings the Settings screens use, so
 * live sessions reconfigure immediately (darkening) and the next loads use
 * the new resolver.
 */
@Composable
private fun ShortcutChips(onDns: (String?) -> Unit, onDarkToggle: () -> Unit) {
    val settings = settingsState()
    val dnsOptions = listOf(null to "Off") + listOf("cloudflare", "google", "adguard")
        .mapNotNull { id -> DnsProfiles.builtIn.firstOrNull { it.id == id } }
        .map { it.id to it.name }
    Text(
        "DNS", style = Evo.type.caption, color = Evo.colors.textMuted,
        modifier = Modifier.padding(start = 20.dp, top = 4.dp, bottom = 8.dp),
    )
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val chipWeight = Modifier.weight(1f)
        dnsOptions.forEach { (id, name) ->
            val chosen = settings.encryptedDnsProfileId == id
            ShortcutChip(
                name, chosen,
                description = if (id == null) "DNS off" else "DNS via $name",
                modifier = chipWeight,
            ) { onDns(id) }
        }
    }
    Text(
        "Websites", style = Evo.type.caption, color = Evo.colors.textMuted,
        modifier = Modifier.padding(start = 20.dp, bottom = 8.dp),
    )
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val dark = settings.websiteDarkMode
        ShortcutChip(
            if (dark) "Dark sites" else "Light sites", dark,
            glyph = if (dark) Glyphs.Moon else Glyphs.Sun,
            description = if (dark) "Dark websites on. Tap for light websites" else "Light websites. Tap for dark websites",
            modifier = Modifier.weight(1f),
        ) { onDarkToggle() }
    }
}

/** A tappable pill in [ShortcutChips]; the chosen one is filled with the accent. */
@Composable
private fun ShortcutChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    glyph: Glyph? = null,
    description: String = label,
    onClick: () -> Unit,
) {
    val colors = Evo.colors
    val tint = if (selected) colors.onAccent else colors.text
    Box(
        modifier.clip(CircleShape)
            .background(if (selected) colors.accent else colors.fill)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = description
                this.selected = selected
            }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (glyph != null) {
                EvoIcon(glyph, null, tint = tint, size = 16.dp)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                label, style = Evo.type.caption.copy(fontSize = 13.sp, lineHeight = 16.sp),
                color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

/** Which page the menu is about, with the button to share it. */
@Composable
private fun PageHeader(url: String, title: String, onShare: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 2.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        SiteBadge(url, title, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(UrlDisplay.titleOr(title, url), style = Evo.type.headline, color = Evo.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(UrlDisplay.hostLabel(url), style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        EvoIconButton(
            Glyphs.Share, "Share", onShare, Modifier.clip(CircleShape).background(LocalCardColor.current ?: Evo.colors.fill), size = 42.dp, iconSize = 20.dp,
        )
    }
}

@Composable
private fun TileRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content,
    )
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
    val tint = if (highlighted) Evo.colors.accent else Evo.colors.text
    Tile(label, modifier, description, enabled, tint, onClick) { EvoIcon(glyph, null, tint = tint, size = 23.dp) }
}

/** One of EVO's own places, in its own colour. */
@Composable
private fun PlaceTile(glyph: Glyph, label: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Tile(label, modifier, label, enabled = true, Evo.colors.text, onClick) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            EvoIcon(glyph, null, tint = Color.White, size = 19.dp)
        }
    }
}

@Composable
private fun Tile(
    label: String,
    modifier: Modifier,
    description: String,
    enabled: Boolean,
    color: Color,
    onClick: () -> Unit,
    symbol: @Composable () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(LocalCardColor.current ?: Evo.colors.surface)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                if (enabled) onClick { onClick(); true } else disabled()
            }
            .alpha(if (enabled) 1f else 0.35f)
            .padding(horizontal = 3.dp, vertical = 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(34.dp), contentAlignment = Alignment.Center) { symbol() }
        Spacer(Modifier.height(5.dp))
        Text(label, style = Evo.type.caption.copy(fontSize = 12.sp, lineHeight = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, color = color)
    }
}
