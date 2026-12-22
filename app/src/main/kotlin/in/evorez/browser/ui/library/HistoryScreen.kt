package `in`.evorez.browser.ui.library

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.EmptyState
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.ScreenScaffold
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.model.ClearableData
import `in`.evorez.browser.model.HistoryEntry
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.formatDay
import `in`.evorez.browser.ui.shareText
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen() {
    val scope = app
    val vm = scope.vm
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var actionsFor by remember { mutableStateOf<HistoryEntry?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val entries by remember(query) { scope.container.history.observe(query.trim(), 1_000) }.collectAsStateWithLifecycle(emptyList())
    val days = remember(entries) { entries.groupBy { formatDay(it.visitedAt) } }
    val time = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }

    ScreenScaffold(
        "History",
        onBack = { scope.nav.back() },
        actions = { EvoIconButton(Glyphs.Trash, "Clear history", { clearing = true }) },
    ) {
        EvoTextField(query, { query = it }, "Search history", Modifier.padding(horizontal = 16.dp), glyph = Glyphs.Search)
        Spacer(Modifier.height(4.dp))
        if (entries.isEmpty()) {
            EmptyState(
                Glyphs.History,
                if (query.isBlank()) "No history" else "No matches",
                if (query.isBlank()) "Pages you visit in normal tabs appear here." else "Try another search.",
            )
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            days.forEach { (day, list) ->
                item(key = "day:$day") { SectionHeader(day) }
                items(list.size, key = { list[it].id }) { index ->
                    val entry = list[index]
                    ListRow(
                        title = UrlDisplay.titleOr(entry.title, entry.url),
                        subtitle = "${time.format(Date(entry.visitedAt))}  ·  ${UrlDisplay.hostLabel(entry.url)}",
                        onClick = {
                            vm.load(entry.url)
                            scope.nav.home()
                        },
                        onLongClick = { actionsFor = entry },
                        trailing = {
                            SiteBadge(entry.url, entry.title, size = 28.dp)
                            EvoIconButton(Glyphs.Close, "Remove from history", {
                                scope.container.scope.launch { scope.container.history.delete(entry.id) }
                            }, iconSize = 14.dp)
                        },
                    )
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
            ListRow("Delete", glyph = Glyphs.Trash, titleColor = Evo.colors.danger, onClick = {
                run { scope.container.scope.launch { scope.container.history.delete(entry.id) } }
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
