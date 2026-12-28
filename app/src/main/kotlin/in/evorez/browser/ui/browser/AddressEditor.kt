package `in`.evorez.browser.ui.browser

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.BarButton
import `in`.evorez.browser.design.Chip
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupedItem
import `in`.evorez.browser.model.AddressBarStyle
import `in`.evorez.browser.navigation.Omnibox
import `in`.evorez.browser.navigation.OmniboxResult
import `in`.evorez.browser.navigation.SearchEngines
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.shareText
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class Suggestion(
    val key: String,
    val glyph: Glyph,
    val title: String,
    val subtitle: String?,
    /** Text placed in the field by the arrow button, for refining a search. */
    val fill: String?,
    val run: () -> Unit,
)

/** Full-screen address and search entry with local and, if enabled, remote suggestions. */
@Composable
fun AddressEditor(initial: String, onClose: () -> Unit) {
    val scope = app
    val vm = scope.vm
    val settings = settingsState()
    val context = LocalContext.current
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val private = tabs.privateMode
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    val focus = remember { FocusRequester() }
    val engine = SearchEngines.selected(settings)
    val query = field.text.trim().takeIf { it != initial.trim() }.orEmpty()

    fun submit(text: String) {
        if (text.isBlank()) return
        vm.submit(text)
        onClose()
    }

    val local by produceState(emptyList<Suggestion>(), query, private, settings.localSuggestions) {
        if (query.isEmpty() || !settings.localSuggestions) {
            value = emptyList()
            return@produceState
        }
        val result = mutableListOf<Suggestion>()
        tabs.visibleTabs.filter { it.id != tabs.selectedId && !UrlDisplay.isNewTab(it.url) }
            .filter { it.title.contains(query, true) || it.url.contains(query, true) }
            .take(2)
            .forEach { tab ->
                result += Suggestion("tab:${tab.id}", Glyphs.TabSquare, UrlDisplay.titleOr(tab.title, tab.url), "Switch to tab", null) {
                    vm.select(tab.id)
                    onClose()
                }
            }
        scope.container.bookmarks.search(query, 4).filter { it.url != null }.forEach { bookmark ->
            result += Suggestion("bookmark:${bookmark.id}", Glyphs.Bookmark, bookmark.title, bookmark.url, null) {
                vm.load(bookmark.url.orEmpty())
                onClose()
            }
        }
        if (!private) {
            scope.container.history.suggest(query, 5).filter { site -> result.none { it.subtitle == site.url } }.forEach { site ->
                result += Suggestion("history:${site.url}", Glyphs.History, UrlDisplay.titleOr(site.title, site.url), site.url, null) {
                    vm.load(site.url)
                    onClose()
                }
            }
        }
        value = result
    }

    val remote by produceState(emptyList<String>(), query, private, settings.remoteSuggestions, engine.id) {
        value = emptyList()
        // Never send what is typed in a private tab, and only send it at all when the user opted in.
        if (private || !settings.remoteSuggestions || query.length < 2 || query.startsWith("http")) return@produceState
        val url = SearchEngines.suggestionUrl(engine, query) ?: return@produceState
        delay(220)
        value = withContext(Dispatchers.IO) { fetchSuggestions(url, scope.container.dns::open) }
    }

    val typed = remember(field.text, engine.id) {
        Omnibox().classify(field.text, SearchEngines.all(settings), engine)
    }
    val suggestions = buildList {
        if (query.isNotEmpty()) {
            when (typed) {
                is OmniboxResult.Navigate -> add(Suggestion("go", Glyphs.Globe, typed.url, "Open address", null) { submit(field.text) })
                is OmniboxResult.Search -> add(
                    Suggestion("search", Glyphs.Search, typed.query, "Search with ${typed.engine.name}", null) { submit(field.text) },
                )
                is OmniboxResult.External -> add(Suggestion("external", Glyphs.External, typed.url, "Open in an app", null) { submit(field.text) })
                else -> Unit
            }
        }
        remote.filter { it != query }.take(5).forEach { text ->
            add(Suggestion("remote:$text", Glyphs.Search, text, null, text) { submit(text) })
        }
        addAll(local)
    }

    // Speech is turned into text by the phone's own recogniser, in its own window.
    val listen = remember { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH) }
    val canListen = remember { listen.resolveActivity(context.packageManager) != null }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(::submit)
    }
    val onVoice: (() -> Unit)? = if (!canListen) null else ({
        try {
            voice.launch(listen)
        } catch (_: ActivityNotFoundException) {
            vm.message = UiMessage("Voice search isn't available")
        }
    })

    val addressBar = settings.addressBar
    val atBottom = addressBar.style != AddressBarStyle.SPLIT && !addressBar.nearTop()
    BackHandler { onClose() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(
        Modifier.fillMaxSize().background(Evo.colors.background)
            .statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        if (!atBottom) InputBar(field, { field = it }, focus, private, ::submit, onClose, onVoice)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = atBottom) {
            items(suggestions.size, key = { suggestions[it].key }) { index ->
                // Upside down along the bottom, so the best match is always beside the field.
                val row = if (atBottom) suggestions.lastIndex - index else index
                GroupedItem(row, suggestions.size, separatorInset = 57.dp) {
                    SuggestionRow(suggestions[index]) { fill -> field = TextFieldValue("$fill ", TextRange(fill.length + 1)) }
                }
            }
        }
        if (query.isEmpty()) {
            QuickActions {
                if (initial.isNotEmpty()) {
                    Chip("Copy", false, {
                        context.copyText("Link", initial, sensitive = private && settings.markPrivateClipboardSensitive)
                        onClose()
                    }, glyph = Glyphs.Copy)
                    Chip("Share", false, {
                        context.shareText(initial)
                        onClose()
                    }, glyph = Glyphs.Share)
                }
                Chip("Paste and go", false, {
                    context.clipboardText()?.let(::submit)
                })
            }
        }
        if (atBottom) InputBar(field, { field = it }, focus, private, ::submit, onClose, onVoice)
    }
}

@Composable
private fun QuickActions(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        content()
    }
}

@Composable
private fun InputBar(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    focus: FocusRequester,
    private: Boolean,
    onSubmit: (String) -> Unit,
    onClose: () -> Unit,
    onVoice: (() -> Unit)?,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = Evo.type.body.copy(color = Evo.colors.text),
            cursorBrush = SolidColor(if (private) Evo.colors.privateAccent else Evo.colors.accent),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(onGo = { onSubmit(value.text) }),
            modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Search or enter address" },
            decorationBox = { inner ->
                Row(
                    Modifier.clip(CircleShape).background(Evo.colors.surface)
                        .defaultMinSize(minHeight = 48.dp).padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EvoIcon(Glyphs.Search, null, tint = Evo.colors.textMuted, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (value.text.isEmpty()) {
                            Text(
                                if (private) "Search privately" else "Search or enter address",
                                style = Evo.type.body, color = Evo.colors.textMuted, maxLines = 1,
                            )
                        }
                        inner()
                    }
                    if (value.text.isNotEmpty()) {
                        EvoIconButton(Glyphs.Close, "Clear", { onChange(TextFieldValue("")) }, size = 40.dp, iconSize = 16.dp)
                    }
                    // Beside a page's address, which is there to be replaced, as well as when empty.
                    if (onVoice != null && (value.text.isEmpty() || value.selection.length == value.text.length)) {
                        EvoIconButton(Glyphs.Mic, "Voice search", onVoice, size = 40.dp, iconSize = 18.dp)
                    }
                }
            },
        )
        Spacer(Modifier.width(10.dp))
        BarButton(Glyphs.Close, "Close search", onClose)
    }
}

@Composable
private fun SuggestionRow(item: Suggestion, onFill: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = item.run)
            .defaultMinSize(minHeight = 52.dp).padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EvoIcon(item.glyph, null, tint = Evo.colors.textMuted, size = 21.dp)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = Evo.type.body, color = Evo.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.subtitle != null) {
                Text(item.subtitle, style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (item.fill != null) {
            EvoIconButton(Glyphs.Up, "Edit suggestion", { onFill(item.fill) }, iconSize = 16.dp)
        }
    }
}

private fun fetchSuggestions(url: String, open: (URL) -> HttpURLConnection): List<String> {
    var connection: HttpURLConnection? = null
    return try {
        connection = open(URL(url))
        connection.connectTimeout = 3_000
        connection.readTimeout = 3_000
        connection.instanceFollowRedirects = false
        if (connection.responseCode != 200) return emptyList()
        SearchEngines.parseSuggestions(connection.inputStream.use { it.readBytes() }.decodeToString().take(200_000))
    } catch (e: IOException) {
        emptyList()
    } finally {
        connection?.disconnect()
    }
}
