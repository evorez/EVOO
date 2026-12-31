package `in`.evorez.browser.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.backup.LibraryJson
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.CARD_MARGIN
import `in`.evorez.browser.design.EmptyState
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.GroupedItem
import `in`.evorez.browser.design.LEADING_INSET
import `in`.evorez.browser.design.LEADING_SIZE
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.ScreenScaffold
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.SegmentedControl
import `in`.evorez.browser.design.listPadding
import `in`.evorez.browser.model.ClearableData
import `in`.evorez.browser.model.HistoryEntry
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.formatDay
import `in`.evorez.browser.ui.readText
import `in`.evorez.browser.ui.shareText
import `in`.evorez.browser.ui.writeText
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_IMPORT = 20 * 1024 * 1024

@Composable
fun HistoryScreen() {
    val scope = app
    val vm = scope.vm
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var actionsFor by remember { mutableStateOf<HistoryEntry?>(null) }
    var mostVisited by rememberSaveable { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    val entries by remember(query) { scope.container.history.observe(query.trim(), 1_000) }.collectAsStateWithLifecycle(emptyList())
    val days = remember(entries) { entries.groupBy { formatDay(it.visitedAt) } }
    val frequent by remember { scope.container.history.frequent(100) }.collectAsStateWithLifecycle(emptyList())
    val time = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.container.scope.launch {
            val saved = withContext(Dispatchers.IO) { context.writeText(uri, LibraryJson.export(history = scope.container.history.snapshot())) }
            vm.message = UiMessage(if (saved) "History exported" else "Could not write the file")
        }
    }
    // Back — system gesture or the scaffold arrow — closes any open sheet
    // first; it never pops the screen out from under one (the arrow used to
    // pop unconditionally while a sheet was still animating).
    fun closeTopLayer(): Boolean {
        if (actionsFor == null && !options && !clearing) return false
        actionsFor = null
        options = false
        clearing = false
        return true
    }
    BackHandler(enabled = actionsFor != null || options || clearing) { closeTopLayer() }

    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.container.scope.launch {
            val read = withContext(Dispatchers.IO) { context.readText(uri, MAX_IMPORT)?.let(LibraryJson::parse) }
            vm.message = UiMessage(if (read == null) "Could not read that file" else "Imported ${scope.container.history.merge(read.history)} visits")
        }
    }

    ScreenScaffold(
        "History",
        onBack = { if (!closeTopLayer()) scope.nav.back() },
        actions = {
            EvoIconButton(Glyphs.Trash, "Clear history", { clearing = true })
            EvoIconButton(Glyphs.More, "Import and export", { options = true })
        },
    ) {
        EvoTextField(query, { query = it }, "Search history", Modifier.padding(horizontal = CARD_MARGIN), glyph = Glyphs.Search)
        SegmentedControl(
            listOf(false to "By date", true to "Most visited"), mostVisited, { mostVisited = it },
            Modifier.padding(start = CARD_MARGIN, end = CARD_MARGIN, top = 12.dp, bottom = 8.dp),
        )
        if (mostVisited) {
            val sites = frequent.filter { query.isBlank() || it.title.contains(query.trim(), true) || it.url.contains(query.trim(), true) }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), state = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }, contentPadding = listPadding()) {
                items(sites.size, key = { sites[it].url }) { index ->
                    val site = sites[index]
                    GroupedItem(index, sites.size, separatorInset = LEADING_INSET) {
                        ListRow(
                            title = UrlDisplay.titleOr(site.title, site.url),
                            subtitle = (if (site.visits == 1) "1 visit" else "${site.visits} visits") + "  ·  " + UrlDisplay.hostLabel(site.url),
                            onClick = {
                                vm.load(site.url)
                                scope.nav.home()
                            },
                            leading = { SiteBadge(site.url, site.title, size = LEADING_SIZE) },
                        )
                    }
                }
            }
            return@ScreenScaffold
        }
        if (entries.isEmpty()) {
            EmptyState(
                Glyphs.History,
                if (query.isBlank()) "No history" else "No matches",
                if (query.isBlank()) "Pages you visit in normal tabs appear here." else "Try another search.",
            )
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }, contentPadding = listPadding(0.dp)) {
            days.forEach { (day, list) ->
                item(key = "day:$day") { SectionHeader(day) }
                items(list.size, key = { list[it].id }) { index ->
                    val entry = list[index]
                    GroupedItem(index, list.size, separatorInset = LEADING_INSET) {
                        ListRow(
                            title = UrlDisplay.titleOr(entry.title, entry.url),
                            subtitle = "${time.format(Date(entry.visitedAt))}  ·  ${UrlDisplay.hostLabel(entry.url)}",
                            onClick = {
                                vm.load(entry.url)
                                scope.nav.home()
                            },
                            onLongClick = { actionsFor = entry },
                            leading = { SiteBadge(entry.url, entry.title, size = LEADING_SIZE) },
                            trailing = {
                                EvoIconButton(Glyphs.Close, "Remove from history", {
                                    scope.container.scope.launch { scope.container.history.delete(entry.id) }
                                }, iconSize = 14.dp, tint = Evo.colors.textMuted)
                            },
                        )
                    }
                }
            }
        }
    }

    actionsFor?.let { entry ->
        EvoSheet(UrlDisplay.titleOr(entry.title, entry.url), onDismiss = { actionsFor = null }) { dismiss ->
            fun run(action: () -> Unit) {
                action()
                dismiss()
            }
            ListRow("Open in new tab", glyph = Glyphs.Plus, onClick = {
                run {
                    vm.newTab(entry.url, private = false)
                    scope.nav.home()
                }
            })
            ListRow("Open in private tab", glyph = Glyphs.Private, onClick = {
                run {
                    vm.newTab(entry.url, private = true)
                    scope.nav.home()
                }
            })
            GroupBreak(12.dp)
            ListRow("Bookmark", glyph = Glyphs.Bookmark, onClick = {
                run {
                    scope.container.scope.launch {
                        if (scope.container.bookmarks.find(entry.url) == null) {
                            scope.container.bookmarks.add(UrlDisplay.titleOr(entry.title, entry.url), entry.url)
                        }
                        vm.message = UiMessage("Bookmarked")
                    }
                }
            })
            ListRow("Copy address", glyph = Glyphs.Copy, onClick = { run { context.copyText("Link", entry.url) } })
            ListRow("Share", glyph = Glyphs.Share, onClick = { run { context.shareText(entry.url, entry.title) } })
            GroupBreak(12.dp)
            ListRow("Delete", glyph = Glyphs.Trash, glyphTint = Evo.colors.danger, titleColor = Evo.colors.danger, onClick = {
                run { scope.container.scope.launch { scope.container.history.delete(entry.id) } }
            })
        }
    }

    if (options) {
        EvoSheet("Import and export", onDismiss = { options = false }) { dismiss ->
            ListRow("Import from JSON file", glyph = Glyphs.Upload, subtitle = "History exported from EVO", onClick = {
                import.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                dismiss()
            })
            ListRow("Export to JSON file", glyph = Glyphs.Download, enabled = entries.isNotEmpty(), subtitle = "Not encrypted: anyone with the file can read it", onClick = {
                export.launch("evo-history.json")
                dismiss()
            })
        }
    }

    if (clearing) {
        EvoSheet("Clear history", onDismiss = { clearing = false }) { dismiss ->
            fun clear(since: Long) {
                scope.container.scope.launch {
                    vm.clearData(setOf(ClearableData.HISTORY), since)
                    vm.message = UiMessage("History cleared")
                }
                dismiss()
            }
            SectionHeader("Clear history from")
            ListRow("The last hour", onClick = { clear(System.currentTimeMillis() - 3_600_000) })
            ListRow("Today", onClick = { clear(startOfToday()) })
            ListRow("All time", titleColor = Evo.colors.danger, onClick = { clear(0) })
        }
    }
}

private fun startOfToday(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis
