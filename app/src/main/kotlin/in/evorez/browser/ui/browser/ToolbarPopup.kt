package `in`.evorez.browser.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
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
import `in`.evorez.browser.model.BOOKMARK_ROOT
import `in`.evorez.browser.model.DownloadStatus
import `in`.evorez.browser.model.ThemeId
import `in`.evorez.browser.model.FullscreenMode
import `in`.evorez.browser.model.ProfileInfo
import `in`.evorez.browser.model.ToolbarShortcut
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.settings.label
import `in`.evorez.browser.ui.shareText

/**
 * The Toolbar (the 3-dots menu) as a small glass popup hanging from the button's corner, in the
 * manner of Via Browser: a scrollable column of icon-and-label rows with thin
 * dividers, scaling in from the button. Tapping outside, or Back, closes it.
 */
@Composable
fun ToolbarPopup(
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
    val shownShortcuts = settings.toolbarShortcuts
    val systemDarkNow = isSystemInDarkTheme()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val page by vm.page.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val bookmarks by scope.container.bookmarks.all.collectAsStateWithLifecycle(emptyList())
    val tab = tabs.selected
    val url = tab?.url.orEmpty()
    val onPage = !UrlDisplay.isNewTab(url) && url.startsWith("http")
    val bookmarked = onPage && bookmarks.any { it.url == url }
    var qr by remember { mutableStateOf(false) }
    // EVO2-15: compact sub-panels inside this popup (null = main menu). Back
    // from a panel returns here; Settings and wallet flows stay full-page.
    var panel by remember { mutableStateOf<String?>(null) }
    val dnsOpen = panel == "dns"
    val profilesOpen = panel == "profiles"
    val popupOn = settings.evoPopup
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    // Repair (EVO2 popup growth): the panel grows from the row that was
    // tapped, not a fixed corner. Row centres are recorded as fractions of
    // the panel height (plain holders — no recomposition from layout), and
    // a tap copies its row's fraction into the transform origin / size
    // alignment before the sub-panel swaps in.
    var anchorFraction by remember { mutableFloatStateOf(if (fromTop) 0f else 1f) }
    val panelBounds = remember { floatArrayOf(0f, 1f) } // top, height (window coords)
    val rowAnchors = remember { HashMap<String, Float>() }

    // EVO4-15: the panel owns its scroll position; every sub-panel entry
    // saves the parent menu's offset and returning (Back or the panel's
    // own back row) restores it, so the menu resumes where it was left.
    val scrollState = rememberScrollState()
    var savedScroll by remember { mutableIntStateOf(0) }
    LaunchedEffect(panel) {
        if (panel == null) scrollState.scrollTo(savedScroll)
    }
    BackHandler { if (panel != null) panel = null else onDismiss() }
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
                    .onGloballyPositioned { coords ->
                        val bounds = coords.boundsInWindow()
                        val height = panelBounds[1]
                        if (height > 0f) {
                            rowAnchors[label] = (((bounds.top + bounds.bottom) / 2f - panelBounds[0]) / height)
                                .coerceIn(0f, 1f)
                        }
                    }
                    .clickable(enabled = enabled, role = Role.Button, onClickLabel = label) {
                        anchorFraction = rowAnchors[label] ?: anchorFraction
                        onClick()
                    }
                    // Merged into the clickable node (which merges its descendants'
                    // text already); only the spoken name needs saying out loud here.
                    .semantics(mergeDescendants = true) { contentDescription = description }
                    .alpha(if (enabled) 1f else 0.4f)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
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
    val origin = TransformOrigin(1f, anchorFraction)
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
                .onGloballyPositioned { coords ->
                    val bounds = coords.boundsInWindow()
                    panelBounds[0] = bounds.top
                    panelBounds[1] = bounds.height
                }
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
                        .animateContentSize(
                            motion.size(),
                            alignment = if (anchorFraction < 0.5f) Alignment.TopEnd else Alignment.BottomEnd,
                        )
                        .verticalScroll(scrollState)
                        .padding(vertical = 6.dp),
                ) {
                    if (dnsOpen) {
                        row("Private DNS", Glyphs.Back, showDivider = true) { panel = null }
                        @Composable
                        fun dnsOption(label: String, subtitle: String, profileId: String?, selected: Boolean) {
                            row(label, Glyphs.Server, subtitle = subtitle, selectedMark = selected) {
                                scope.container.updateSettings { it.copy(encryptedDnsProfileId = profileId) }
                                panel = null
                            }
                        }
                        dnsOption("System default", "Android's DNS", null, chosenDns == null)
                        dnsOption("Cloudflare (1.1.1.1)", "Encrypted by EVO", "cloudflare", chosenDns?.id == "cloudflare")
                        dnsOption("Google (8.8.8.8)", "Encrypted by EVO", "google", chosenDns?.id == "google")
                        dnsOption("AdGuard (dns.adguard.com)", "Encrypted by EVO", "adguard", chosenDns?.id == "adguard")
                        row("All DNS settings", Glyphs.Settings, chevron = true, showDivider = false) {
                            open(Screen.Settings("privacy"))
                        }
                    } else if (profilesOpen) {
                        // Compact floating switcher (like the DNS one above): picking a
                        // profile switches instantly on this screen; Settings is only
                        // reached through Manage Profiles.
                        row("Profiles", Glyphs.Back) { panel = null }

                        @Composable
                        fun profileOption(profile: ProfileInfo) {
                            val active = profile.id == settings.activeProfile.id
                            Column {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Button, onClickLabel = "Switch to ${profile.name}") {
                                            vm.switchProfile(profile.id)
                                            onDismiss()
                                        }
                                        .semantics(mergeDescendants = true) {
                                            contentDescription =
                                                if (active) "${profile.name}, current profile" else "Switch to ${profile.name}"
                                        }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier.size(36.dp).clip(CircleShape).background(profileColor(profile)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            profile.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                            style = Evo.type.body.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White,
                                        )
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            profile.name,
                                            style = Evo.type.body.copy(fontSize = 14.sp, lineHeight = 19.sp),
                                            color = Evo.colors.text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (active) {
                                            Text(
                                                "Current profile",
                                                style = Evo.type.caption,
                                                color = Evo.colors.textMuted,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    if (active) EvoIcon(Glyphs.Check, null, tint = Evo.colors.accent, size = 18.dp)
                                }
                                divider()
                            }
                        }

                        settings.profiles.forEach { profile -> profileOption(profile) }
                        row("Manage Profiles", Glyphs.Settings, chevron = true, showDivider = false) {
                            open(Screen.Settings("profiles"))
                        }
                    } else if (panel == "bookmarks") {
                        row("Bookmarks", Glyphs.Back) { panel = null }
                        bookmarks.filter { it.parentId == BOOKMARK_ROOT && !it.isFolder && it.url != null }.take(8).forEach { bookmark ->
                            row(bookmark.title, Glyphs.Bookmark, subtitle = UrlDisplay.hostLabel(bookmark.url.orEmpty())) {
                                act { vm.load(bookmark.url.orEmpty()) }
                            }
                        }
                        row("All bookmarks", Glyphs.Bookmark, chevron = true, showDivider = false) { open(Screen.Bookmarks) }
                    } else if (panel == "history") {
                        val recent by scope.container.history.observe("", 8).collectAsStateWithLifecycle(emptyList())
                        row("History", Glyphs.Back) { panel = null }
                        recent.forEach { entry ->
                            row(UrlDisplay.titleOr(entry.title, entry.url), Glyphs.History, subtitle = UrlDisplay.hostLabel(entry.url)) {
                                act { vm.load(entry.url) }
                            }
                        }
                        row("All history", Glyphs.History, chevron = true, showDivider = false) { open(Screen.History) }
                    } else if (panel == "downloads") {
                        val allRecords by scope.container.downloads.records.collectAsStateWithLifecycle(emptyList())
                        val progress by scope.container.downloads.progress.collectAsStateWithLifecycle()
                        // EVO2-15 honesty: the panel must honour the private-tab
                        // lock exactly like the full Downloads screen does.
                        val popupSettings = settingsState()
                        val privateLocked = popupSettings.privateTabLock && !scope.activity.privateUnlocked
                        val records = if (privateLocked) {
                            allRecords.filterNot(scope.container.downloads::isPrivate)
                        } else {
                            allRecords
                        }
                        row("Downloads", Glyphs.Back) { panel = null }
                        if (records.isEmpty()) {
                            row("No downloads yet", Glyphs.Download, enabled = false, showDivider = false) {}
                        } else {
                            records.take(8).forEach { record ->
                                val transfer = progress[record.id]
                                val subtitle = when (record.status) {
                                    DownloadStatus.RUNNING -> if (transfer != null && transfer.total > 0) {
                                        "${(transfer.bytes * 100 / transfer.total)}% · downloading"
                                    } else "Downloading\u2026"
                                    DownloadStatus.PAUSED -> "Paused"
                                    DownloadStatus.COMPLETED -> "Completed"
                                    DownloadStatus.FAILED -> "Failed \u2014 tap to retry in Downloads"
                                    DownloadStatus.CANCELLED -> "Cancelled"
                                    DownloadStatus.QUEUED -> "Queued"
                                }
                                row(record.fileName, Glyphs.Download, subtitle = subtitle) {
                                    if (record.status == DownloadStatus.COMPLETED) {
                                        act {
                                            runCatching {
                                                scope.activity.startActivity(scope.container.downloads.openIntent(record))
                                            }.onFailure { vm.message = UiMessage("Couldn't open this file") }
                                        }
                                    } else open(Screen.Downloads)
                                }
                            }
                            row("All downloads", Glyphs.Download, chevron = true, showDivider = false) { open(Screen.Downloads) }
                        }
                    } else if (panel == "reading") {
                        val articles by scope.container.articles.all.collectAsStateWithLifecycle(emptyList())
                        row("Reading list", Glyphs.Back) { panel = null }
                        if (articles.isEmpty()) {
                            row("Nothing saved yet", Glyphs.Reader, enabled = false, showDivider = false) {}
                        } else {
                            articles.take(8).forEach { article ->
                                row(article.title, Glyphs.Reader, subtitle = UrlDisplay.hostLabel(article.url)) {
                                    open(Screen.Reader(article.id))
                                }
                            }
                            row("All reading list", Glyphs.Reader, chevron = true, showDivider = false) { open(Screen.ReadingList) }
                        }
                    } else if (panel == "privacy") {
                        val stats by scope.container.stats.daily.collectAsStateWithLifecycle(emptyList())
                        val blockedToday = stats.sumOf { it.adsBlocked + it.trackersBlocked }
                        row("Privacy", Glyphs.Back) { panel = null }
                        row("Blocked overall", Glyphs.ShieldCheck, value = blockedToday.toString(), enabled = false) {}
                        row("Evo Shield", Glyphs.Filter, subtitle = "Ads, trackers, pop-ups and rules", chevron = true) {
                            open(Screen.Settings("blocking"))
                        }
                        row("All privacy settings", Glyphs.ShieldCheck, chevron = true, showDivider = false) { open(Screen.Privacy) }
                    } else {
                        if (ToolbarShortcut.NEW_TAB in shownShortcuts) row("New tab", Glyphs.Plus) { act { vm.newTab(private = false) } }
                        if (ToolbarShortcut.NEW_INCOGNITO_TAB in shownShortcuts) row("New incognito tab", Glyphs.Private) { act { vm.newTab(private = true) } }
                        if (ToolbarShortcut.BOOKMARKS in shownShortcuts) row("Bookmarks", Glyphs.Bookmark) { if (popupOn) { savedScroll = scrollState.value; panel = "bookmarks" } else open(Screen.Bookmarks) }
                        if (ToolbarShortcut.HISTORY in shownShortcuts) row("History", Glyphs.Clock) { if (popupOn) { savedScroll = scrollState.value; panel = "history" } else open(Screen.History) }
                        if (ToolbarShortcut.DOWNLOADS in shownShortcuts) row("Downloads", Glyphs.Download) { if (popupOn) { savedScroll = scrollState.value; panel = "downloads" } else open(Screen.Downloads) }
                        if (ToolbarShortcut.SPLIT_VIEW in shownShortcuts) {
                            val splitNow = vm.splitState
                            row(
                                if (splitNow != null) "Exit split view" else "Split view",
                                if (splitNow != null) Glyphs.Close else Glyphs.SplitSide,
                            ) {
                                act {
                                    if (splitNow != null) vm.exitSplit()
                                    else vm.openInSplit(url, vm.splitPrefersSideBySide())
                                }
                            }
                        }
                        if (onPage) {
                            if (ToolbarShortcut.FIND_IN_PAGE in shownShortcuts) row("Find in page", Glyphs.FindInPage) { act { onFind() } }
                            if (ToolbarShortcut.BOOKMARK_PAGE in shownShortcuts) row(
                                if (bookmarked) "Remove bookmark" else "Add to bookmarks",
                                if (bookmarked) Glyphs.BookmarkFilled else Glyphs.Bookmark,
                                description = if (bookmarked) "Remove bookmark" else "Bookmark this page",
                            ) { vm.toggleBookmark() }
                            if (ToolbarShortcut.SHARE_PAGE in shownShortcuts) row("Share page", Glyphs.Share) { act { scope.activity.shareText(url, page.title) } }
                            if (ToolbarShortcut.COPY_LINK in shownShortcuts) row("Copy link", Glyphs.Copy) {
                                act {
                                    scope.activity.copyText("Link", url, sensitive = tab?.isPrivate == true)
                                    vm.message = UiMessage("Link copied")
                                }
                            }
                        }
                        if (ToolbarShortcut.DESKTOP_SITE in shownShortcuts) row("Desktop site", Glyphs.Desktop, checked = tab?.desktopMode == true, enabled = onPage) {
                            vm.toggleDesktopMode()
                        }
                        if (ToolbarShortcut.DARK_MODE in shownShortcuts) {
                            ThemeSlider(settings.theme) { chosen -> vm.setTheme(chosen, systemDarkNow) }
                        }
                        if (ToolbarShortcut.HIGH_CONTRAST in shownShortcuts) row(
                            "High contrast", Glyphs.Contrast, checked = settings.highContrast,
                        ) {
                            scope.container.updateSettings { it.copy(highContrast = !settings.highContrast) }
                        }
                        // Batch 3: Lite Mode lives in the menu too, independent
                        // of High contrast — toggling it never touches that flag.
                        if (ToolbarShortcut.LITE_MODE in shownShortcuts) row(
                            "Lite Mode", Glyphs.Gauge, checked = settings.liteMode,
                        ) {
                            scope.container.updateSettings { it.copy(liteMode = !settings.liteMode) }
                        }
                        if (ToolbarShortcut.PRIVATE_DNS in shownShortcuts) row("Private DNS", Glyphs.Server, value = dnsName, chevron = true) { savedScroll = scrollState.value; panel = "dns" }

                        if (ToolbarShortcut.SETTINGS in shownShortcuts) row("Settings", Glyphs.Settings) { open(Screen.Settings()) }
                        if (ToolbarShortcut.PROFILES in shownShortcuts && vm.splitState == null) row(
                            "Profiles", Glyphs.Layers,
                            value = settings.activeProfile.name, chevron = true,
                        ) {
                            if (vm.profilesSupported) { savedScroll = scrollState.value; panel = "profiles" } else open(Screen.Settings("profiles"))
                        }
                        if (ToolbarShortcut.ALL_TABS in shownShortcuts) row("All tabs", Glyphs.Tabs, value = tabs.visibleTabs.size.toString()) {
                            vm.captureThumbnail()
                            open(Screen.Tabs())
                        }
                        if (ToolbarShortcut.READING_LIST in shownShortcuts) row("Reading list", Glyphs.Reader) { if (popupOn) { savedScroll = scrollState.value; panel = "reading" } else open(Screen.ReadingList) }
                        if (ToolbarShortcut.PIN_TAB in shownShortcuts) row("Pin tab", Glyphs.Pin, checked = tab?.pinned == true, enabled = tab != null) {
                            tab?.let { vm.setPinned(it.id, !it.pinned) }
                        }
                        if (ToolbarShortcut.DUPLICATE_TAB in shownShortcuts) row("Duplicate tab", Glyphs.Tabs, enabled = tab != null) { act { tab?.let { vm.duplicate(it.id) } } }
                        if (ToolbarShortcut.CLOSE_TAB in shownShortcuts) row("Close current tab", Glyphs.Close, enabled = tab != null) { act { tab?.let { vm.closeTab(it.id) } } }
                        if (ToolbarShortcut.CLOSE_OTHER_TABS in shownShortcuts) row("Close other tabs", Glyphs.List, enabled = tab != null) { act { tab?.let { vm.closeOthers(it.id) } } }
                        if (ToolbarShortcut.REOPEN_CLOSED_TAB in shownShortcuts) row("Reopen closed tab", Glyphs.History, enabled = tabs.undoStack.isNotEmpty()) { act { vm.undoClose() } }
                        if (onPage) {
                            val readable = tab != null && vm.readerAvailable[tab.id] == true
                            if (ToolbarShortcut.RELOAD in shownShortcuts) row("Reload", Glyphs.Reload) { act { vm.reload() } }
                            if (ToolbarShortcut.STOP_LOADING in shownShortcuts && page.loading) row("Stop loading", Glyphs.Stop) { act { vm.stop() } }
                            if (ToolbarShortcut.BACK in shownShortcuts) row("Back", Glyphs.Back, enabled = page.canGoBack) { act { vm.goBack() } }
                            if (ToolbarShortcut.FORWARD in shownShortcuts) row("Forward", Glyphs.Forward, enabled = page.canGoForward) { act { vm.goForward() } }
                            if (ToolbarShortcut.HOME in shownShortcuts) row("Home", Glyphs.Home) { act { vm.goHome() } }
                            if (ToolbarShortcut.READER_VIEW in shownShortcuts) row(
                                "Reader view", Glyphs.TextSize, enabled = readable,
                                subtitle = if (readable) null else "No article found on this page",
                            ) { open(Screen.Reader()) }
                            if (ToolbarShortcut.SITE_SETTINGS in shownShortcuts) row("Site settings", Glyphs.Sliders) { act { onSite() } }
                            if (ToolbarShortcut.ADD_TO_HOME in shownShortcuts) row("Add to Home screen", Glyphs.AddToHome) {
                                act {
                                    if (!pinShortcut(scope.activity, url, page.title)) {
                                        vm.message = UiMessage("Your launcher doesn't support shortcuts")
                                    }
                                }
                            }
                            if (ToolbarShortcut.PRINT in shownShortcuts) row("Print or save as PDF", Glyphs.Print) {
                                act {
                                    val current = session
                                    if (current == null || !printPage(scope.activity, current, page.title)) {
                                        vm.message = UiMessage("This page can't be printed")
                                    }
                                }
                            }
                            if (ToolbarShortcut.SAVE_OFFLINE in shownShortcuts) row("Save page for offline", Glyphs.Save, subtitle = "A web archive in your Downloads folder") {
                                act {
                                    session?.let { current ->
                                        savePageArchive(scope.activity, scope.container, current, url, page.title) {
                                            vm.message = UiMessage("Could not save this page")
                                        }
                                    }
                                }
                            }
                            if (ToolbarShortcut.QR_CODE in shownShortcuts) row("Show QR code", Glyphs.QrCode) { qr = true }
                        }
                        if (ToolbarShortcut.FULLSCREEN in shownShortcuts) row(
                            "Fullscreen", Glyphs.Expand,
                            value = settings.fullscreenMode.label().takeIf { settings.fullscreenMode != FullscreenMode.OFF },
                            checked = settings.fullscreenMode != FullscreenMode.OFF,
                        ) {
                            act {
                                scope.container.updateSettings { current ->
                                    current.copy(
                                        fullscreenMode = when (current.fullscreenMode) {
                                            FullscreenMode.OFF -> FullscreenMode.FULLSCREEN
                                            FullscreenMode.FULLSCREEN -> FullscreenMode.IMMERSIVE
                                            FullscreenMode.IMMERSIVE -> FullscreenMode.OFF
                                        },
                                    )
                                }
                            }
                        }
                        row("Wallet", Glyphs.Wallet) { open(Screen.Settings("wallet")) }
                        if (ToolbarShortcut.PRIVACY_DASHBOARD in shownShortcuts) row("Privacy dashboard", Glyphs.ShieldCheck) { if (popupOn) { savedScroll = scrollState.value; panel = "privacy" } else open(Screen.Privacy) }
                        if (ToolbarShortcut.EXIT in shownShortcuts) row("Exit", Glyphs.External, showDivider = false) {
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

/**
 * The appearance slider: a glass pill whose thumb slides between Light (sun),
 * System (sun over moon) and AMOLED dark (moon). No caption — the pictures say it.
 */
@Composable
private fun ThemeSlider(selected: ThemeId, onSelect: (ThemeId) -> Unit) {
    val order = listOf(ThemeId.LIGHT, ThemeId.SYSTEM, ThemeId.OBSIDIAN)
    val descriptions = mapOf(
        ThemeId.LIGHT to "Light mode",
        ThemeId.SYSTEM to "System",
        ThemeId.OBSIDIAN to "Dark mode",
    )
    val index = order.indexOf(selected).coerceAtLeast(0)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        val segW = maxWidth / 3
        val thumbX by animateDpAsState(segW * index, spring(dampingRatio = 0.55f, stiffness = 300f), label = "themeThumb")
        // The glass track.
        Box(
            Modifier.fillMaxWidth().height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Evo.colors.surfaceRaised.copy(alpha = 0.45f))
                .border(1.dp, Evo.colors.separator.copy(alpha = 0.45f), RoundedCornerShape(24.dp)),
        )
        // The sliding thumb: plain frosted glass.
        Box(
            Modifier.offset { IntOffset((thumbX + 3.dp).roundToPx(), 4.dp.roundToPx()) }
                .width(segW - 6.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.25f))))
                .border(1.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(20.dp)),
        )
        Row(Modifier.fillMaxWidth().height(48.dp).selectableGroup()) {
            order.forEach { theme ->
                val chosen = theme == selected
                val tint = if (chosen) Evo.colors.accent else Evo.colors.textMuted
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .selectable(chosen, role = Role.RadioButton) { onSelect(theme) }
                        .semantics { contentDescription = descriptions.getValue(theme) },
                    contentAlignment = Alignment.Center,
                ) {
                    when (theme) {
                        ThemeId.LIGHT -> EvoIcon(Glyphs.Sun, null, tint = tint, size = 21.dp)
                        ThemeId.OBSIDIAN -> EvoIcon(Glyphs.Moon, null, tint = tint, size = 21.dp)
                        ThemeId.SYSTEM -> Box(Modifier.size(26.dp)) {
                            EvoIcon(Glyphs.Moon, null, tint = tint, size = 19.dp, modifier = Modifier.align(Alignment.BottomStart))
                            EvoIcon(Glyphs.Sun, null, tint = tint, size = 13.dp, modifier = Modifier.align(Alignment.TopEnd))
                        }
                    }
                }
            }
        }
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

private val PROFILE_AVATAR_COLORS: List<Color> = listOf(
    Color(0xFF7C6CF0), Color(0xFF30D158), Color(0xFFFF9F0A), Color(0xFF64D2FF),
    Color(0xFFFF375F), Color(0xFFBF5AF2), Color(0xFF40C8E0), Color(0xFFFFD60A),
)

/** A profile's avatar tint, stable for its id+name so the switcher and Settings agree. */
private fun profileColor(profile: ProfileInfo): Color {
    val seed = (profile.id.ifEmpty { "personal" } + profile.name).hashCode()
    return PROFILE_AVATAR_COLORS[(seed and 0x7fffffff) % PROFILE_AVATAR_COLORS.size]
}
