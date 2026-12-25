package `in`.evorez.browser.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.LocalCardColor
import `in`.evorez.browser.dns.DnsProfiles
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.shareText

/**
 * The 3-dots menu as a small glass popup hanging from the button's corner, in the
 * manner of Via Browser: a scrollable column of icon-and-label rows with thin
 * dividers, scaling in from the button. Tapping outside, or Back, closes it.
 */
@Composable
fun BrowserMenuPopup(
    onDismiss: () -> Unit,
    onFind: () -> Unit,
    onSite: () -> Unit,
    backdrop: Backdrop? = null,
    fromTop: Boolean = false,
    topOffset: Dp = 12.dp,
    bottomOffset: Dp = 12.dp,
) {
    val scope = app
    val vm = scope.vm
    val settings = settingsState()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val page by vm.page.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val bookmarks by scope.container.bookmarks.all.collectAsStateWithLifecycle(emptyList())
    val tab = tabs.selected
    val url = tab?.url.orEmpty()
    val onPage = !UrlDisplay.isNewTab(url) && url.startsWith("http")
    val bookmarked = onPage && bookmarks.any { it.url == url }
    var qr by remember { mutableStateOf(false) }
    var dnsOpen by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    BackHandler { onDismiss() }
    fun open(screen: Screen) {
        onDismiss()
        scope.nav.open(screen)
    }
    fun act(block: () -> Unit) {
        onDismiss()
        block()
    }

    @Composable
    fun divider() {
        HorizontalDivider(
            color = Evo.colors.separator.copy(alpha = 0.45f),
            modifier = Modifier.padding(start = 50.dp, end = 16.dp),
        )
    }

    @Composable
    fun row(
        label: String,
        glyph: Glyph,
        subtitle: String? = null,
        value: String? = null,
        checked: Boolean? = null,
        chevron: Boolean = false,
        selectedMark: Boolean = false,
        description: String = label,
        enabled: Boolean = true,
        showDivider: Boolean = true,
        onClick: () -> Unit,
    ) {
        val toggle = checked
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled, role = Role.Button, onClickLabel = label) { onClick() }
                    // Merged into the clickable node (which merges its descendants'
                    // text already); only the spoken name needs saying out loud here.
                    .semantics(mergeDescendants = true) { contentDescription = description }
                    .alpha(if (enabled) 1f else 0.4f)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EvoIcon(glyph, null, tint = Evo.colors.textMuted, size = 20.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        label,
                        style = Evo.type.body.copy(fontSize = 14.sp, lineHeight = 19.sp),
                        color = Evo.colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = Evo.type.caption,
                            color = Evo.colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                when {
                    selectedMark -> EvoIcon(Glyphs.Check, null, tint = Evo.colors.accent, size = 18.dp)
                    toggle != null -> EvoSwitch(toggle, null, label = label)
                    value != null -> Text(value, style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 1)
                }
                if (chevron) {
                    Spacer(Modifier.width(4.dp))
                    EvoIcon(Glyphs.Forward, null, tint = Evo.colors.textMuted, size = 16.dp)
                }
            }
            if (showDivider) divider()
        }
    }

    val dnsProfiles = DnsProfiles.all(settings.customDnsProfiles)
    val chosenDns = dnsProfiles.firstOrNull { it.id == settings.encryptedDnsProfileId }
    val dnsName = chosenDns?.name ?: "System default"

    val motion = Evo.motion
    val origin = if (fromTop) TransformOrigin(1f, 0f) else TransformOrigin(1f, 1f)
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.18f))
                .clickable(interactionSource = null, indication = null) { onDismiss() },
        )
        AnimatedVisibility(
            visible = shown,
            enter = scaleIn(motion.spatial(0.001f), transformOrigin = origin) + fadeIn(motion.effects()),
            exit = scaleOut(motion.spatial(0.001f), transformOrigin = origin) + fadeOut(motion.effects()),
            modifier = Modifier
                .then(if (fromTop) Modifier.align(Alignment.TopEnd) else Modifier.align(Alignment.BottomEnd))
                .padding(end = 12.dp, top = if (fromTop) topOffset else 0.dp, bottom = if (fromTop) 0.dp else bottomOffset),
        ) {
            GlassSurface(
                Modifier.width(288.dp),
                cornerRadius = 20.dp,
                backdrop = backdrop,
                minFill = 0.85f,
            ) {
                Column(
                    Modifier
                        .heightIn(max = 600.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                ) {
                    if (dnsOpen) {
                        row("Private DNS", Glyphs.Back, showDivider = true) { dnsOpen = false }
                        @Composable
                        fun dnsOption(label: String, subtitle: String, profileId: String?, selected: Boolean) {
                            row(label, Glyphs.Server, subtitle = subtitle, selectedMark = selected) {
                                scope.container.updateSettings { it.copy(encryptedDnsProfileId = profileId) }
                                dnsOpen = false
                            }
                        }
                        dnsOption("System default", "Android's DNS", null, chosenDns == null)
                        dnsOption("Cloudflare (1.1.1.1)", "Encrypted by EVO", "cloudflare", chosenDns?.id == "cloudflare")
                        dnsOption("Google (8.8.8.8)", "Encrypted by EVO", "google", chosenDns?.id == "google")
                        dnsOption("AdGuard (dns.adguard.com)", "Encrypted by EVO", "adguard", chosenDns?.id == "adguard")
                        row("All DNS settings", Glyphs.Settings, chevron = true, showDivider = false) {
                            open(Screen.Settings("privacy"))
                        }
                    } else {
                        row("New tab", Glyphs.Plus) { act { vm.newTab(private = false) } }
                        row("New incognito tab", Glyphs.Private) { act { vm.newTab(private = true) } }
                        row("Bookmarks", Glyphs.Bookmark) { open(Screen.Bookmarks) }
                        row("History", Glyphs.Clock) { open(Screen.History) }
                        row("Downloads", Glyphs.Download) { open(Screen.Downloads) }
                        if (onPage) {
                            row("Find in page", Glyphs.FindInPage) { act { onFind() } }
                            row(
                                if (bookmarked) "Remove bookmark" else "Add to bookmarks",
                                if (bookmarked) Glyphs.BookmarkFilled else Glyphs.Bookmark,
                                description = if (bookmarked) "Remove bookmark" else "Bookmark this page",
                            ) { vm.toggleBookmark() }
                            row("Share page", Glyphs.Share) { act { scope.activity.shareText(url, page.title) } }
                        }
                        row("Desktop site", Glyphs.Desktop, checked = tab?.desktopMode == true, enabled = onPage) {
                            vm.toggleDesktopMode()
                        }
                        row("Dark mode", Glyphs.Moon, checked = settings.websiteDarkMode) {
                            vm.setDarkMode(!settings.websiteDarkMode)
                        }
                        row("Private DNS", Glyphs.Server, value = dnsName, chevron = true) { dnsOpen = true }

                        row("Settings", Glyphs.Settings) { open(Screen.Settings()) }
                        row("All tabs", Glyphs.Tabs, value = tabs.visibleTabs.size.toString()) {
                            vm.captureThumbnail()
                            open(Screen.Tabs)
                        }
                        row("Reading list", Glyphs.Reader) { open(Screen.ReadingList) }
                        if (onPage) {
                            val readable = tab != null && vm.readerAvailable[tab.id] == true
                            row("Reload", Glyphs.Reload) { act { vm.reload() } }
                            row("Forward", Glyphs.Forward, enabled = page.canGoForward) { act { vm.goForward() } }
                            row(
                                "Reader view", Glyphs.TextSize, enabled = readable,
                                subtitle = if (readable) null else "No article found on this page",
                            ) { open(Screen.Reader()) }
                            row("Site settings", Glyphs.Sliders) { act { onSite() } }
                            row("Add to Home screen", Glyphs.AddToHome) {
                                act {
                                    if (!pinShortcut(scope.activity, url, page.title)) {
                                        vm.message = UiMessage("Your launcher doesn't support shortcuts")
                                    }
                                }
                            }
                            row("Print or save as PDF", Glyphs.Print) {
                                act {
                                    val current = session
                                    if (current == null || !printPage(scope.activity, current, page.title)) {
                                        vm.message = UiMessage("This page can't be printed")
                                    }
                                }
                            }
                            row("Save page for offline", Glyphs.Save, subtitle = "A web archive in your Downloads folder") {
                                act {
                                    session?.let { current ->
                                        savePageArchive(scope.activity, scope.container, current, url, page.title) {
                                            vm.message = UiMessage("Could not save this page")
                                        }
                                    }
                                }
                            }
                            row("Show QR code", Glyphs.QrCode) { qr = true }
                        }
                        row("Privacy dashboard", Glyphs.ShieldCheck) { open(Screen.Privacy) }
                        row("Exit", Glyphs.External, showDivider = false) {
                            vm.closeAll(private = false)
                            vm.closeAll(private = true)
                            onDismiss()
                            scope.activity.moveTaskToBack(true)
                        }
                    }
                }
            }
        }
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
