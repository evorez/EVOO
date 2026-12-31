package `in`.evorez.browser.ui.browser

import `in`.evorez.browser.design.EvoIconButton
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.model.AnimationIntensity
import android.text.format.DateFormat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import android.net.Uri
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.EmptyState
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoPalette
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupedList
import `in`.evorez.browser.design.IconTile
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.LocalCardColor
import `in`.evorez.browser.design.SectionFooter
import `in`.evorez.browser.design.SegmentedControl
import `in`.evorez.browser.design.backdropSource
import `in`.evorez.browser.design.cell
import `in`.evorez.browser.design.rememberBackdrop
import `in`.evorez.browser.model.HomeBackdrop
import `in`.evorez.browser.model.HomeSection
import `in`.evorez.browser.model.QuickLink
import `in`.evorez.browser.navigation.Omnibox
import `in`.evorez.browser.navigation.OmniboxResult
import `in`.evorez.browser.navigation.SearchEngines
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settingsState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The lists behind the four symbols at the top of the start page. */
private enum class StartTab(val title: String, val glyph: Glyph) {
    START("Favourites", Glyphs.Star), BOOKMARKS("Bookmarks", Glyphs.Bookmark), READING("Reading list", Glyphs.Reader), HISTORY("History", Glyphs.Clock)
}

/** [topInset] and [bottomInset] are room for the status bar and a addressBar floating over the page. */
@Composable
fun NewTabPage(topInset: Dp = 0.dp, bottomInset: Dp = 0.dp) {
    val scope = app
    val tabs by scope.vm.tabs.collectAsStateWithLifecycle()
    if (tabs.privateMode) {
        PrivateHome(topInset, bottomInset)
        return
    }
    val settings = settingsState()
    var showing by rememberSaveable { mutableStateOf(StartTab.START) }
    var editing by remember { mutableStateOf<QuickLink?>(null) }
    var adding by remember { mutableStateOf(false) }
    val colors = Evo.colors

    // The background is the only thing behind this page's glass, so it is what gets blurred.
    val background = rememberBackdrop()
    val plain = settings.wallpaperFile == null && settings.homeBackdrop == HomeBackdrop.PLAIN
    val backdrop = background.takeIf { !plain }
    val card = when {
        plain -> colors.surface
        colors.isDark -> Color.White.copy(alpha = 0.1f)
        else -> Color.White.copy(alpha = 0.62f)
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().backdropSource(background).homeBackdrop(settings.homeBackdrop, colors)) { Wallpaper(settings.wallpaperFile) }
        CompositionLocalProvider(LocalCardColor provides card) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = topInset),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                    GlassSurface(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        cornerRadius = Evo.glass.corner(28.dp), backdrop = backdrop, shadow = 0.4f,
                    ) {
                        SegmentedControl(
                            StartTab.entries.map { it to it.title }, showing, { showing = it },
                            Modifier.padding(4.dp), glyphs = StartTab.entries.map { it.glyph }, height = 38.dp, track = Color.Transparent,
                        )
                    }
                    when (showing) {
                        StartTab.START -> StartSections(backdrop, onAdd = { adding = true }, onEdit = { editing = it })
                        StartTab.BOOKMARKS -> StartBookmarks()
                        StartTab.READING -> StartReadingList()
                        StartTab.HISTORY -> StartHistory()
                    }
                    Spacer(Modifier.height(32.dp + bottomInset))
                }
            }
        }
    }

    if (adding) {
        ShortcutDialog(null, onDismiss = { adding = false }) { link ->
            scope.container.updateSettings { it.copy(shortcuts = it.shortcuts + link) }
            adding = false
        }
    }
    editing?.let { current ->
        ShortcutDialog(
            current,
            onDismiss = { editing = null },
            onRemove = {
                scope.container.updateSettings { it.copy(shortcuts = it.shortcuts - current) }
                editing = null
            },
        ) { link ->
            scope.container.updateSettings { s -> s.copy(shortcuts = s.shortcuts.map { if (it == current) link else it }) }
            editing = null
        }
    }
}

@Composable
private fun Wallpaper(fileName: String?) {
    if (fileName == null) return
    val context = LocalContext.current
    val image by produceState<android.graphics.Bitmap?>(null, fileName) {
        value = withContext(Dispatchers.IO) {
            val file = File(context.filesDir, fileName)
            if (file.isFile) BitmapFactory.decodeFile(file.path) else null
        }
    }
    image?.let { bitmap ->
        Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Evo.colors.background.copy(alpha = 0.4f)))
    }
}

/** The titles of the start page are larger than those in lists: they stand on their own. */
@Composable
private fun StartHeader(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text, style = Evo.type.title.copy(fontWeight = FontWeight.Bold), color = Evo.colors.text,
            modifier = Modifier.weight(1f).padding(vertical = 6.dp).semantics { heading() },
        )
        if (action != null) {
            Text(
                action, style = Evo.type.label, color = Evo.colors.accent,
                modifier = Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onAction).padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun StartSections(backdrop: Backdrop?, onAdd: () -> Unit, onEdit: (QuickLink) -> Unit) {
    val scope = app
    val settings = settingsState()
    val tabs by scope.vm.tabs.collectAsStateWithLifecycle()
    val bookmarks by scope.container.bookmarks.all.collectAsStateWithLifecycle(emptyList())
    val frequent by remember { scope.container.history.frequent(8) }.collectAsStateWithLifecycle(emptyList())
    val stats by scope.container.stats.daily.collectAsStateWithLifecycle(emptyList())
    val sections = (settings.homeSections + HomeSection.entries).distinct().filter { it !in settings.hiddenHomeSections }
    for (section in sections) {
        when (section) {
            HomeSection.GREETING -> Greeting(settings.greeting)
            HomeSection.SEARCH -> SearchPill(backdrop)
            HomeSection.YOUTUBE_SEARCH -> YoutubePill(backdrop)
            HomeSection.SHORTCUTS -> {
                StartHeader("Shortcuts")
                TileGrid(
                    settings.shortcuts.map { link ->
                        Tile(link.title, link.url, onClick = { scope.vm.load(link.url) }, onLongClick = { onEdit(link) })
                    } + Tile("Add", "", glyph = Glyphs.Plus, onClick = onAdd),
                )
            }
            HomeSection.FAVORITES -> {
                val favorites = bookmarks.filter { it.favorite && !it.isFolder && it.url != null }.take(8)
                if (favorites.isNotEmpty()) {
                    StartHeader("Favourites")
                    TileGrid(favorites.map { Tile(it.title, it.url.orEmpty(), onClick = { scope.vm.load(it.url.orEmpty()) }) })
                }
            }
            HomeSection.FREQUENT -> if (frequent.isNotEmpty()) {
                StartHeader("Frequently visited")
                TileGrid(
                    frequent.map { site ->
                        Tile(UrlDisplay.titleOr(site.title, site.url), site.url, onClick = { scope.vm.load(site.url) })
                    },
                )
            }
            HomeSection.RECENTLY_CLOSED -> {
                val closed = tabs.recentlyClosed.filter { !it.tab.isPrivate && !UrlDisplay.isNewTab(it.tab.url) }.take(3)
                if (closed.isNotEmpty()) {
                    StartHeader("Resume browsing")
                    GroupedList {
                        closed.forEach { item -> SiteRow(item.tab.title, item.tab.url) { scope.vm.reopenClosed(item.tab.id) } }
                    }
                }
            }
            HomeSection.PRIVACY_STATS -> PrivacySummary(
                blocked = stats.sumOf { it.adsBlocked + it.trackersBlocked },
                upgrades = stats.sumOf { it.httpsUpgrades },
                onClick = { scope.nav.open(Screen.Privacy) },
            )
        }
    }
    Box(Modifier.fillMaxWidth().padding(top = 26.dp), contentAlignment = Alignment.Center) {
        Text(
            "Edit", style = Evo.type.label, color = Evo.colors.text,
            modifier = Modifier.clip(CircleShape).background(LocalCardColor.current ?: Evo.colors.surface)
                .clickable(role = Role.Button, onClickLabel = "Edit this page") { scope.nav.open(Screen.Settings("home")) }
                .padding(horizontal = 24.dp, vertical = 12.dp),
        )
    }
}

/** A page in a card: its icon, title and address. */
@Composable
private fun SiteRow(title: String, url: String, detail: String = UrlDisplay.hostLabel(url), onClick: () -> Unit) {
    Row(
        Modifier.cell(66.dp).fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SiteBadge(url, title, size = 40.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(UrlDisplay.titleOr(title, url), style = Evo.type.body, color = Evo.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private const val LISTED = 25

@Composable
private fun StartBookmarks() {
    val scope = app
    val all by scope.container.bookmarks.all.collectAsStateWithLifecycle(emptyList())
    val links = all.filter { !it.isFolder && it.url != null }.sortedByDescending { it.createdAt }
    StartHeader("Bookmarks", "Show all") { scope.nav.open(Screen.Bookmarks) }
    if (links.isEmpty()) {
        EmptyState(Glyphs.Bookmark, "No bookmarks yet", "Open a page and tap the star next to its address.")
        return
    }
    GroupedList {
        links.take(LISTED).forEach { link -> SiteRow(link.title, link.url.orEmpty()) { scope.vm.load(link.url.orEmpty()) } }
    }
}

@Composable
private fun StartReadingList() {
    val scope = app
    val articles by scope.container.articles.all.collectAsStateWithLifecycle(emptyList())
    StartHeader("Reading list", "Show all") { scope.nav.open(Screen.ReadingList) }
    if (articles.isEmpty()) {
        EmptyState(Glyphs.Reader, "Nothing saved", "Save an article from reader view to read it offline.")
        return
    }
    GroupedList {
        articles.take(LISTED).forEach { article ->
            SiteRow(article.title, article.url, if (article.read) "Read · ${UrlDisplay.hostLabel(article.url)}" else UrlDisplay.hostLabel(article.url)) {
                scope.nav.open(Screen.Reader(article.id))
            }
        }
    }
}

@Composable
private fun StartHistory() {
    val scope = app
    val entries by remember { scope.container.history.observe("", 120) }.collectAsStateWithLifecycle(emptyList())
    StartHeader("History", "Show all") { scope.nav.open(Screen.History) }
    if (entries.isEmpty()) {
        EmptyState(Glyphs.Clock, "No history", "Pages you visit appear here. Private tabs never do.")
        return
    }
    GroupedList {
        entries.distinctBy { it.url }.take(LISTED).forEach { entry -> SiteRow(entry.title, entry.url) { scope.vm.load(entry.url) } }
    }
}

@Composable
private fun Greeting(custom: String) {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    // Re-reads the time every minute while Home is open, so the greeting,
    // date and clock never go stale (previously `now` was remembered once
    // at first composition and could be hours wrong).
    var now by remember { mutableStateOf(Calendar.getInstance()) }
    LaunchedEffect(Unit) {
        while (true) {
            val cal = Calendar.getInstance()
            now = cal
            val millisLeft = (60 - cal.get(Calendar.SECOND)) * 1000L - cal.get(Calendar.MILLISECOND)
            delay(millisLeft.coerceAtLeast(1_000L))
        }
    }
    val greeting = custom.ifBlank {
        when (now.get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Good night"
        }
    }
    val date = remember(locale, now.get(Calendar.YEAR), now.get(Calendar.DAY_OF_YEAR)) {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale).format(now.time)
    }
    // EVO2-03: the pill shows a live HH|MM|SS rolling clock (24-hour, seconds
    // instead of AM/PM) driven by RollingClock's own per-second ticker.
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(date, style = Evo.type.label, color = Evo.colors.textMuted)
            Spacer(Modifier.weight(1f))
            GlassSurface(cornerRadius = 20.dp, shadow = 0.4f) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EvoIcon(Glyphs.Clock, null, tint = Evo.colors.textMuted, size = 14.dp)
                    Spacer(Modifier.width(6.dp))
                    RollingClock()
                }
            }
        }
        Text(greeting, style = Evo.type.display, color = Evo.colors.text, modifier = Modifier.semantics { heading() })
    }
}

/**
 * The live homepage clock (EVO2-03): HH|MM|SS rolling wheels, 24-hour with
 * seconds instead of AM/PM. Each digit animates only when it changes, so
 * 09\u219210, 59\u219200 and 23:59:59\u219200:00:00 roll directly. Ticks stop with
 * composition (the homepage is not composed while browsing), follow the
 * system clock and timezone, and snap without rolling in reduced motion.
 */
@Composable
private fun RollingClock() {
    val settings = settingsState()
    var now by remember { mutableStateOf(Calendar.getInstance()) }
    LaunchedEffect(Unit) {
        while (true) {
            val cal = Calendar.getInstance()
            now = cal
            val millisLeft = 1000L - cal.get(Calendar.MILLISECOND)
            delay(millisLeft.coerceAtLeast(30L))
        }
    }
    val reduced = settings.animationIntensity == AnimationIntensity.NONE || settings.liteMode || settings.highContrast
    val hour = now.get(Calendar.HOUR_OF_DAY)
    val minute = now.get(Calendar.MINUTE)
    val second = now.get(Calendar.SECOND)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics {
            contentDescription = "%02d:%02d:%02d".format(hour, minute, second)
        },
    ) {
        ClockDigit(hour / 10, reduced)
        ClockDigit(hour % 10, reduced)
        ClockColon()
        ClockDigit(minute / 10, reduced)
        ClockDigit(minute % 10, reduced)
        ClockColon()
        ClockDigit(second / 10, reduced)
        ClockDigit(second % 10, reduced)
    }
}

/**
 * EVO4-03: one clock voice, sized against the 32sp greeting (display at
 * ~0.72x) instead of the 15sp label, which read as a footnote under the
 * greeting and could clip inside its tiny box at large font scales.
 */
@Composable
private fun clockStyle() = Evo.type.display.copy(
    fontSize = (Evo.type.display.fontSize.value * 0.72f).sp,
    lineHeight = (Evo.type.display.fontSize.value * 0.84f).sp,
)

@Composable
private fun ClockColon() {
    Text(":", style = clockStyle(), color = Evo.colors.textMuted, maxLines = 1)
}

@Composable
private fun ClockDigit(digit: Int, reduced: Boolean) {
    val style = clockStyle()
    Box(
        Modifier.width((style.fontSize.value * 0.74f).dp).height(style.lineHeight.value.dp).clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        if (reduced) {
            Text("$digit", style = style, color = Evo.colors.text, maxLines = 1)
        } else {
            AnimatedContent(
                targetState = digit,
                transitionSpec = {
                    (slideInVertically(spring(dampingRatio = 0.85f, stiffness = 520f)) { it } +
                        fadeIn(spring(stiffness = 520f))) togetherWith
                        (slideOutVertically(spring(dampingRatio = 0.85f, stiffness = 520f)) { -it } +
                            fadeOut(spring(stiffness = 520f)))
                },
                label = "clockDigit",
            ) { value ->
                Text("$value", style = style, color = Evo.colors.text, maxLines = 1)
            }
        }
    }
}

private data class HomeSuggestion(val glyph: Glyph, val title: String, val subtitle: String, val action: () -> Unit)

/**
 * The homepage search bar (EVO2-02): tapping expands this same bar in place
 * into a field (keyboard up, engine named), with local suggestions —
 * bookmarks, history, the typed query as search/address, and Paste —
 * listed beneath it. No second field and no separate screen.
 */
@Composable
private fun SearchPill(backdrop: Backdrop?) {
    val scope = app
    val settings = settingsState()
    var active by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val clipboard = LocalClipboardManager.current
    fun submit(text: String) {
        val value = text.trim()
        if (value.isNotEmpty()) {
            active = false
            query = ""
            scope.vm.load(value)
        }
    }
    // The pill expands in place: keyboard focus stays in this field, its
    // own suggestions and animation, never the bottom address island.
    LaunchedEffect(active) {
        if (active) {
            focus.requestFocus()
            withFrameMillis { runCatching { focus.requestFocus() } }
        }
    }
    BackHandler(enabled = active) { active = false }

    val suggestions by produceState(emptyList<HomeSuggestion>(), active, query) {
        if (!active) return@produceState
        val text = query.trim()
        if (text.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        val result = mutableListOf<HomeSuggestion>()
        scope.container.bookmarks.search(text, 4).filter { it.url != null }.forEach { bookmark ->
            result += HomeSuggestion(Glyphs.Bookmark, bookmark.title, bookmark.url.orEmpty()) { submit(bookmark.url.orEmpty()) }
        }
        if (settings.localSuggestions) {
            scope.container.history.suggest(text, 5)
                .filter { site -> result.none { it.subtitle == site.url } }
                .forEach { site ->
                    result += HomeSuggestion(Glyphs.History, UrlDisplay.titleOr(site.title, site.url), site.url) { submit(site.url) }
                }
        }
        value = result
    }

    Column(Modifier.fillMaxWidth()) {
        GlassSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp), backdrop = backdrop, shadow = 0.6f) {
            if (!active) {
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Search", onClick = { active = true })
                        .padding(horizontal = 18.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EvoIcon(Glyphs.Search, null, tint = Evo.colors.text.copy(alpha = 0.72f), size = 20.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Search with ${SearchEngines.selected(settings).name}",
                        style = Evo.type.body, color = Evo.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EvoTextField(
                        query, { query = it }, "Search or address",
                        Modifier.weight(1f),
                        glyph = Glyphs.Search,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit(query) }),
                        focusRequester = focus,
                        plain = true,
                    )
                    if (query.isNotEmpty()) {
                        EvoIconButton(Glyphs.Close, "Clear search", { query = "" }, size = 40.dp, iconSize = 18.dp)
                    }
                }
            }
        }
        AnimatedVisibility(visible = active) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                val paste = clipboard.getText()?.text?.trim().orEmpty()
                if (query.isEmpty() && paste.isNotEmpty()) {
                    HomeSuggestionRow(Glyphs.Copy, "Paste", paste.take(60)) { submit(paste) }
                }
                if (query.isNotEmpty()) {
                    HomeSuggestionRow(Glyphs.Search, query.trim(), "Search with ${SearchEngines.selected(settings).name}") { submit(query) }
                }
                suggestions.take(7).forEach { suggestion ->
                    HomeSuggestionRow(suggestion.glyph, suggestion.title, suggestion.subtitle, suggestion.action)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun HomeSuggestionRow(glyph: Glyph, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EvoIcon(glyph, null, tint = Evo.colors.textMuted, size = 18.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Evo.type.body, color = Evo.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The YouTube pill: tap to type, and the search goes straight to YouTube results. */
@Composable
private fun YoutubePill(backdrop: Backdrop?) {
    val scope = app
    var active by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    fun submit() {
        val q = query.trim()
        if (q.isNotEmpty()) scope.vm.load("https://www.youtube.com/results?search_query=" + Uri.encode(q))
    }
    LaunchedEffect(active) { if (active) runCatching { focus.requestFocus() } }
    GlassSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), backdrop = backdrop, shadow = 0.6f) {
        if (active) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EvoIcon(Glyphs.Play, null, tint = Evo.colors.danger, size = 20.dp)
                EvoTextField(
                    query, { query = it }, "Search YouTube", Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    focusRequester = focus, plain = true,
                )
                Text(
                    "Search", style = Evo.type.label, color = Evo.colors.accent,
                    modifier = Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Search YouTube") { submit() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        } else {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Search YouTube") { active = true }
                    .padding(horizontal = 18.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EvoIcon(Glyphs.Play, null, tint = Evo.colors.danger, size = 20.dp)
                Spacer(Modifier.width(10.dp))
                Text("YouTube", style = Evo.type.body, color = Evo.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private class Tile(
    val title: String,
    val url: String,
    val glyph: Glyph? = null,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)? = null,
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun TileGrid(tiles: List<Tile>) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), maxItemsInEachRow = 4) {
        tiles.forEach { tile ->
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(Evo.glass.corner(20.dp)))
                    .combinedClickable(role = Role.Button, onClick = tile.onClick, onLongClick = tile.onLongClick)
                    .padding(vertical = 12.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (tile.glyph != null) {
                    Box(Modifier.size(TILE).clip(RoundedCornerShape(TILE * 0.32f)).background(LocalCardColor.current ?: Evo.colors.surface).border(1.dp, Evo.colors.outline.copy(alpha = 0.45f), RoundedCornerShape(TILE * 0.32f)), Alignment.Center) {
                        EvoIcon(tile.glyph, null, tint = Evo.colors.accent, size = 26.dp)
                    }
                } else {
                    SiteBadge(tile.url, tile.title, size = TILE)
                }
                Spacer(Modifier.height(9.dp))
                Text(tile.title, style = Evo.type.caption, color = Evo.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        repeat((4 - tiles.size % 4) % 4) { Spacer(Modifier.weight(1f)) }
    }
}

private val TILE = 60.dp

@Composable
private fun PrivacySummary(blocked: Long, upgrades: Long, onClick: () -> Unit) {
    StartHeader("Privacy report")
    GroupedList {
        Row(
            Modifier.cell().fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open privacy dashboard", onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(Glyphs.ShieldCheck, EvoPalette.Tiles.Blue, size = 44.dp)
            Spacer(Modifier.width(16.dp))
            Text(
                buildAnnotatedString {
                    if (blocked == 0L) {
                        append("EVO blocks ads and trackers on the pages you open. What it stops is counted here.")
                    } else {
                        append("EVO has blocked ")
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("%,d".format(blocked)) }
                        append(if (blocked == 1L) " ad or tracker" else " ads and trackers")
                        if (upgrades > 0) append(" and made %,d %s secure".format(upgrades, if (upgrades == 1L) "connection" else "connections"))
                        append(".")
                    }
                },
                style = Evo.type.label.copy(fontWeight = FontWeight.Normal), color = Evo.colors.text, modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ShortcutDialog(current: QuickLink?, onDismiss: () -> Unit, onRemove: (() -> Unit)? = null, onSave: (QuickLink) -> Unit) {
    var title by remember { mutableStateOf(current?.title.orEmpty()) }
    var url by remember { mutableStateOf(current?.url.orEmpty()) }
    val settings = settingsState()
    val parsed = remember(url) {
        Omnibox().classify(url, SearchEngines.all(settings), SearchEngines.selected(settings)) as? OmniboxResult.Navigate
    }
    EvoDialog(
        title = if (current == null) "New shortcut" else "Edit shortcut",
        onDismiss = onDismiss,
        confirmText = "Save",
        onConfirm = {
            if (parsed != null) onSave(QuickLink(title.ifBlank { UrlDisplay.hostLabel(parsed.url) }, parsed.url))
        },
    ) {
        EvoTextField(title, { title = it }, "Name")
        Spacer(Modifier.height(8.dp))
        EvoTextField(url, { url = it }, "Web address", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        if (url.isNotBlank() && parsed == null) {
            Text("Enter a web address, like example.com", style = Evo.type.caption, color = Evo.colors.warning)
        }
        if (onRemove != null) {
            Text(
                "Remove shortcut",
                style = Evo.type.label,
                color = Evo.colors.danger,
                modifier = Modifier.clickable(role = Role.Button, onClick = onRemove).padding(vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun PrivateHome(topInset: Dp, bottomInset: Dp) {
    Box(Modifier.fillMaxSize().homeBackdrop(HomeBackdrop.PLAIN, Evo.colors)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = topInset),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(44.dp))
            IconTile(Glyphs.Private, Evo.colors.privateAccent, size = 72.dp)
            Spacer(Modifier.height(18.dp))
            Text(
                "Private browsing", style = Evo.type.display, color = Evo.colors.text, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(10.dp))
            SearchPill(backdrop = null)
            GroupedList(Modifier.widthIn(max = 560.dp)) {
                ListRow("Nothing is kept", subtitle = "No history, search suggestions or saved session for private tabs.", glyph = Glyphs.Clock, glyphTint = Evo.colors.privateAccent)
                ListRow(
                    "Separate cookies", glyph = Glyphs.Cookie, glyphTint = Evo.colors.privateAccent,
                    subtitle = "Private tabs use their own WebView profile. Its cookies and site data are deleted when the last private tab closes.",
                )
                ListRow("What you save stays", subtitle = "Downloads and bookmarks you save stay on your device.", glyph = Glyphs.Download, glyphTint = Evo.colors.privateAccent)
                SectionFooter("This doesn't make you anonymous: websites, your network and your internet provider can still see your activity.")
            }
            Spacer(Modifier.height(24.dp + bottomInset))
        }
    }
}
