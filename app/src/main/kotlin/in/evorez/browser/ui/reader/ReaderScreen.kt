package `in`.evorez.browser.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.blocking.PageContext
import `in`.evorez.browser.blocking.RequestFilter
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.backdropSource
import `in`.evorez.browser.design.Chip
import `in`.evorez.browser.design.EmptyState
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoSlider
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.glassSamples
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.rememberBackdrop
import `in`.evorez.browser.engine.InterceptDecision
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.model.ReaderPreferences
import `in`.evorez.browser.model.ReaderTheme
import `in`.evorez.browser.model.SavedArticle
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.reader.Article
import `in`.evorez.browser.reader.ArticleExtractor
import `in`.evorez.browser.reader.ReadAloud
import `in`.evorez.browser.reader.ReaderColors
import `in`.evorez.browser.reader.ReaderPage
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.applySystemBars
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.shareText
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private val Swatches = listOf(
    0xFFFFFFFF, 0xFFF4F1EA, 0xFFE8F0E6, 0xFFE6ECF5, 0xFFF6E7E7, 0xFF1E2126, 0xFF101418, 0xFF000000,
)
private val Inks = listOf(
    0xFF000000, 0xFF222222, 0xFF2E3B32, 0xFF26344A, 0xFF5A3A28, 0xFFB9BCC2, 0xFFE6E2D8, 0xFFFFFFFF,
)

/** Reader view for the current page, or for [savedId] from the reading list. */
@Composable
fun ReaderScreen(savedId: String?) {
    val scope = app
    val vm = scope.vm
    val container = scope.container
    val context = LocalContext.current
    val settings = settingsState()
    val prefs = settings.reader
    val colors = ReaderColors.of(prefs)
    val background = Color(colors.background)
    val ink = Color(colors.text)
    val muted = Color(colors.secondary)

    var article by remember(savedId) { mutableStateOf<Article?>(null) }
    var saved by remember(savedId) { mutableStateOf<SavedArticle?>(null) }
    var failed by remember(savedId) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var appearance by remember { mutableStateOf(false) }
    val coroutines = rememberCoroutineScope()

    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val privateMode = remember { tabs.privateMode }
    val profile = if (privateMode && container.engine.capabilities.privateProfiles) ProfileKind.PRIVATE else ProfileKind.NORMAL

    LaunchedEffect(savedId) {
        if (savedId != null) {
            val entry = container.articles.byId(savedId)
            saved = entry
            article = entry?.let { container.offlineArticles.load(it) }
        } else {
            val session = vm.session.value
            val url = session?.state?.value?.url
            if (session != null && url != null) {
                val result = suspendCancellableCoroutine { continuation ->
                    session.evaluate(ArticleExtractor.extractScript) { if (continuation.isActive) continuation.resume(it) }
                }
                article = withContext(Dispatchers.Default) { ArticleExtractor.parse(result, url) }
                saved = container.articles.byUrl(url)
            }
        }
        failed = article == null
    }

    val document = remember {
        val filter = RequestFilter({ container.blocker.engine.value })
        var page: PageContext? = null
        container.engine.createDocumentView(
            context,
            profile,
            intercept = { request ->
                // Images in articles are still subject to content blocking.
                val url = article?.url
                if (url != null && page?.committed != url) page = PageContext(vm.policyFor(url)).apply { committed = url }
                val current = page
                if (current != null && filter.decide(current, request) != null) InterceptDecision.Block else InterceptDecision.Allow
            },
            onLink = { link ->
                vm.load(link)
                scope.nav.home()
            },
        )
    }
    val readAloud = remember { ReadAloud(context) }
    DisposableEffect(Unit) {
        document.onScroll = { progress = it }
        document.onGone = {
            vm.message = UiMessage("The reader stopped working. Open it again.")
            scope.nav.back()
        }
        onDispose {
            document.destroy()
            readAloud.shutdown()
        }
    }
    readAloud.problem?.let { LaunchedEffect(it) { vm.message = UiMessage(it) } }

    // The reader has its own theme, so the system bars must follow it.
    val appDark = Evo.colors.isDark
    DisposableEffect(background, appDark) {
        scope.activity.applySystemBars(background.luminance() <= 0.5f)
        onDispose { scope.activity.applySystemBars(appDark) }
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().value.roundToInt() + 60
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().value.roundToInt() + 84
    val current = article
    LaunchedEffect(current, prefs, topInset, bottomInset) {
        if (current != null) document.load(ReaderPage.render(current, prefs, topInset, bottomInset), current.url)
    }
    LaunchedEffect(progress > 0.9f, saved) {
        val entry = saved
        if (progress > 0.9f && entry != null && !entry.read) {
            val updated = entry.copy(read = true)
            container.articles.save(updated)
            saved = updated
        }
    }

    fun toggleSaved() {
        val entry = saved
        val value = article ?: return
        saving = true
        coroutines.launch {
            if (entry != null) {
                container.offlineArticles.delete(entry)
                saved = null
                vm.message = UiMessage("Removed from reading list")
            } else {
                runCatching { container.offlineArticles.save(value, prefs.showImages) }
                    .onSuccess { saved = it; vm.message = UiMessage("Saved for offline reading") }
                    .onFailure { vm.message = UiMessage("Could not save this article") }
            }
            saving = false
        }
    }

    // The article is only recorded when the controls will blur it.
    val backdrop = rememberBackdrop()
    val blurred = backdrop.takeIf { glassSamples() }

    Box(Modifier.fillMaxSize().background(background)) {
        AndroidView(
            factory = { document.view },
            modifier = Modifier.fillMaxSize().then(if (blurred != null) Modifier.backdropSource(blurred) else Modifier),
        )
        if (failed) {
            EmptyState(
                Glyphs.Reader,
                "No readable article",
                if (savedId != null) "The saved copy could not be opened." else "This page doesn't have an article to show.",
                Modifier.align(Alignment.Center),
            )
        }
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(background)) {
            Row(Modifier.statusBarsPadding().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                EvoIconButton(Glyphs.Back, "Close reader", { scope.nav.back() }, tint = ink)
                Spacer(Modifier.width(6.dp))
                Text(
                    current?.let { UrlDisplay.hostLabel(it.url) }.orEmpty(),
                    style = Evo.type.caption, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (current != null) Text("${(progress * 100).roundToInt()}%", style = Evo.type.caption, color = muted, modifier = Modifier.padding(end = 12.dp))
            }
            Box(Modifier.fillMaxWidth().height(2.dp)) {
                Box(Modifier.fillMaxWidth(progress).height(2.dp).background(Color(colors.link)))
            }
        }

        if (current != null) {
            GlassSurface(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp),
                // A shade apart from the page so its edge shows without a shadow (before Android 9).
                base = lerp(background, ink, 0.06f),
                backdrop = blurred,
                // It floats over article text: opaque enough to read on even without blur.
                minFill = if (blurred != null) 0.7f else 1f,
            ) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (readAloud.count > 0) {
                        EvoIconButton(Glyphs.Back, "Previous paragraph", { readAloud.skip(-1) }, tint = ink)
                        EvoIconButton(
                            if (readAloud.playing) Glyphs.Pause else Glyphs.Play,
                            if (readAloud.playing) "Pause reading" else "Resume reading",
                            { if (readAloud.playing) readAloud.pause() else readAloud.play() },
                            tint = ink,
                        )
                        EvoIconButton(Glyphs.Forward, "Next paragraph", { readAloud.skip(1) }, tint = ink)
                        Text("${readAloud.position + 1}/${readAloud.count}", style = Evo.type.caption, color = muted)
                        Box(
                            Modifier.clip(CircleShape).clickable(role = Role.Button) {
                                readAloud.changeRate(if (readAloud.rate >= 2f) 0.75f else readAloud.rate + 0.25f)
                            }.padding(10.dp).semantics { contentDescription = "Reading speed ${readAloud.rate}" },
                        ) {
                            Text("${readAloud.rate}×", style = Evo.type.label, color = ink)
                        }
                        EvoIconButton(Glyphs.Stop, "Stop reading", { readAloud.stop() }, tint = ink)
                    } else {
                        EvoIconButton(Glyphs.TextSize, "Reader appearance", { appearance = true }, tint = ink)
                        EvoIconButton(Glyphs.Volume, "Read aloud", { readAloud.start(current) }, tint = ink)
                        EvoIconButton(
                            if (saved != null) Glyphs.BookmarkFilled else Glyphs.Bookmark,
                            if (saved != null) "Remove from reading list" else "Save to reading list",
                            ::toggleSaved,
                            enabled = !saving,
                            tint = if (saved != null) Color(colors.link) else ink,
                        )
                        EvoIconButton(Glyphs.Share, "Share", { context.shareText(current.url, current.title) }, tint = ink)
                        EvoIconButton(Glyphs.Globe, "Open original page", {
                            if (savedId != null) {
                                vm.load(current.url)
                                scope.nav.home()
                            } else {
                                scope.nav.back()
                            }
                        }, tint = ink)
                    }
                }
            }
        }
    }

    if (appearance) {
        EvoSheet("Reader appearance", onDismiss = { appearance = false }) { _ ->
            AppearanceControls(prefs) { transform -> container.updateSettings { it.copy(reader = transform(it.reader)) } }
        }
    }
}

@Composable
private fun AppearanceControls(prefs: ReaderPreferences, update: ((ReaderPreferences) -> ReaderPreferences) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReaderTheme.entries.forEach { theme ->
                Chip(
                    theme.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() },
                    prefs.theme == theme,
                    { update { it.copy(theme = theme) } },
                )
            }
        }
        if (prefs.theme == ReaderTheme.CUSTOM) {
            SwatchRow("Background", Swatches, prefs.customBackground) { value -> update { it.copy(customBackground = value) } }
            SwatchRow("Text", Inks, prefs.customText) { value -> update { it.copy(customText = value) } }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Serif", prefs.serif, { update { it.copy(serif = true) } })
            Chip("Sans serif", !prefs.serif, { update { it.copy(serif = false) } })
        }
        Setting("Text size", "${prefs.fontSizeSp}", prefs.fontSizeSp, 14..30, 1) { value -> update { it.copy(fontSizeSp = value) } }
        Setting("Line height", "${prefs.lineHeightPercent}%", prefs.lineHeightPercent, 120..220, 10) { value -> update { it.copy(lineHeightPercent = value) } }
        Setting("Paragraph spacing", "${prefs.paragraphSpacingPercent}%", prefs.paragraphSpacingPercent, 50..200, 10) { value ->
            update { it.copy(paragraphSpacingPercent = value) }
        }
        Setting("Line width", "${prefs.widthChars} characters", prefs.widthChars, 40..100, 4) { value -> update { it.copy(widthChars = value) } }
    }
    ListRow(
        "Show images", glyph = Glyphs.Grid, onClick = { update { it.copy(showImages = !it.showImages) } },
        trailing = { EvoSwitch(prefs.showImages, null, label = "Show images") },
    )
}

@Composable
private fun Setting(title: String, value: String, current: Int, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    var dragging by remember(current) { mutableFloatStateOf(current.toFloat()) }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth()) {
        Text(title, style = Evo.type.body, color = Evo.colors.text, modifier = Modifier.weight(1f))
        Text(value, style = Evo.type.caption, color = Evo.colors.textMuted)
    }
    EvoSlider(
        dragging, { dragging = it }, range.first.toFloat()..range.last.toFloat(), title,
        onFinished = { onChange(range.first + ((dragging - range.first) / step).roundToInt() * step) },
    )
}

@Composable
private fun SwatchRow(title: String, colors: List<Long>, selected: Long, onPick: (Long) -> Unit) {
    Spacer(Modifier.height(10.dp))
    Text(title, style = Evo.type.caption, color = Evo.colors.textMuted)
    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        colors.forEach { value ->
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(Color(value))
                    .border(if (value == selected) 3.dp else 1.dp, if (value == selected) Evo.colors.accent else Evo.colors.outline, CircleShape)
                    .clickable(role = Role.RadioButton) { onPick(value) }
                    .semantics {
                        contentDescription = "$title colour ${colors.indexOf(value) + 1}"
                        this.selected = value == selected
                    },
            )
        }
    }
}
