package `in`.evorez.browser.ui.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.backup.BookmarkMerge
import `in`.evorez.browser.backup.LibraryJson
import `in`.evorez.browser.backup.NetscapeBookmarks
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.CARD_MARGIN
import `in`.evorez.browser.design.Chip
import `in`.evorez.browser.design.EmptyState
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoPalette
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.GroupedItem
import `in`.evorez.browser.design.IconTile
import `in`.evorez.browser.design.LEADING_INSET
import `in`.evorez.browser.design.LEADING_SIZE
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.ScreenScaffold
import `in`.evorez.browser.design.listPadding
import `in`.evorez.browser.model.BOOKMARK_ROOT
import `in`.evorez.browser.model.Bookmark
import `in`.evorez.browser.model.Tags
import `in`.evorez.browser.model.matches
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.readText
import `in`.evorez.browser.ui.shareText
import `in`.evorez.browser.ui.writeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_IMPORT = 10 * 1024 * 1024

@Composable
fun BookmarksScreen() {
    val scope = app
    val vm = scope.vm
    val repository = scope.container.bookmarks
    val context = LocalContext.current
    val all by repository.all.collectAsStateWithLifecycle(emptyList())
    var folderId by rememberSaveable { mutableStateOf(BOOKMARK_ROOT) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<Bookmark?>(null) }
    var editing by remember { mutableStateOf<Bookmark?>(null) }
    var moving by remember { mutableStateOf<Bookmark?>(null) }
    var creating by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }

    val folder = all.firstOrNull { it.id == folderId && it.isFolder }
    val items = if (query.isBlank()) {
        all.filter { it.parentId == folderId }.sortedBy { it.position }
    } else {
        all.filter { !it.isFolder && it.matches(query) }
    }
    val tags = remember(all) { Tags.inUse(all) }

    fun up() {
        folderId = folder?.parentId ?: BOOKMARK_ROOT
    }

    fun open(bookmark: Bookmark) {
        vm.load(bookmark.url ?: return)
        scope.nav.home()
    }

    fun save(uri: Uri?, content: () -> String) {
        if (uri == null) return
        scope.container.scope.launch {
            val saved = withContext(Dispatchers.IO) { context.writeText(uri, content()) }
            vm.message = UiMessage(if (saved) "Bookmarks exported" else "Could not write the file")
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        save(uri) { NetscapeBookmarks.export(all) }
    }
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        save(uri) { LibraryJson.export(bookmarks = all) }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.container.scope.launch {
            val read = withContext(Dispatchers.IO) {
                val text = context.readText(uri, MAX_IMPORT) ?: return@withContext null
                if (LibraryJson.looksLikeJson(text)) LibraryJson.parse(text)?.let { it.bookmarks to it.skipped }
                else NetscapeBookmarks.parse(text).let { it.bookmarks to it.skipped }
            }
            if (read == null) {
                vm.message = UiMessage("Could not read that file")
                return@launch
            }
            val (bookmarks, skipped) = read
            val additions = BookmarkMerge.additions(repository.snapshot(), bookmarks)
            repository.insertAll(additions)
            val added = additions.count { !it.isFolder }
            vm.message = UiMessage("Imported $added bookmarks" + if (skipped > 0) ", skipped $skipped non-web links" else "")
        }
    }

    BackHandler(folderId != BOOKMARK_ROOT) { up() }

    ScreenScaffold(
        title = folder?.title ?: "Bookmarks",
        onBack = { if (folderId != BOOKMARK_ROOT) up() else scope.nav.back() },
        actions = {
            EvoIconButton(Glyphs.Search, "Search bookmarks", {
                searching = !searching
                if (!searching) query = ""
            })
            EvoIconButton(Glyphs.Folder, "New folder", { creating = true })
            EvoIconButton(Glyphs.More, "Import and export", { options = true })
        },
    ) {
        if (searching) {
            EvoTextField(query, { query = it }, "Search names, addresses and #tags", Modifier.padding(horizontal = CARD_MARGIN), glyph = Glyphs.Search)
            Spacer(Modifier.height(10.dp))
        }
        if (tags.isNotEmpty() && (searching || folderId == BOOKMARK_ROOT)) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tags.forEach { tag ->
                    val on = query.trim().equals("#$tag", ignoreCase = true)
                    Chip("#$tag", on, {
                        query = if (on) "" else "#$tag"
                        searching = !on
                    })
                }
            }
        }
        if (items.isEmpty()) {
            EmptyState(
                Glyphs.Bookmark,
                if (query.isBlank()) "Nothing saved here" else "No matches",
                if (query.isBlank()) "Bookmark pages from the menu." else "Try another search.",
            )
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }, contentPadding = listPadding()) {
            items(items.size, key = { items[it].id }) { index ->
                val item = items[index]
                GroupedItem(index, items.size, separatorInset = LEADING_INSET) {
                    ListRow(
                        title = item.title.ifBlank { item.url.orEmpty() },
                        subtitle = if (item.isFolder) "${all.count { it.parentId == item.id }} items" else (listOf(UrlDisplay.hostLabel(item.url.orEmpty())) + item.tags.map { "#$it" }).joinToString("  "),
                        leading = {
                            if (item.isFolder) IconTile(Glyphs.Folder, EvoPalette.Tiles.Blue, size = LEADING_SIZE)
                            else SiteBadge(item.url.orEmpty(), item.title, size = LEADING_SIZE)
                        },
                        onClick = { if (item.isFolder) folderId = item.id else open(item) },
                        onLongClick = { actionsFor = item },
                        trailing = {
                            EvoIconButton(Glyphs.More, "Actions for ${item.title}", { actionsFor = item }, iconSize = 20.dp, tint = Evo.colors.textMuted)
                        },
                    )
                }
            }
        }
    }

    actionsFor?.let { item ->
        EvoSheet(item.title, onDismiss = { actionsFor = null }) { dismiss ->
            fun run(action: () -> Unit) {
                action()
                dismiss()
            }
            val url = item.url
            if (url != null) {
                ListRow("Open in new tab", glyph = Glyphs.Plus, onClick = {
                    run {
                        vm.newTab(url, private = false)
                        scope.nav.home()
                    }
                })
                ListRow("Open in private tab", glyph = Glyphs.Private, onClick = {
                    run {
                        vm.newTab(url, private = true)
                        scope.nav.home()
                    }
                })
                GroupBreak(12.dp)
                ListRow("Share", glyph = Glyphs.Share, onClick = { run { context.shareText(url, item.title) } })
                ListRow("Copy address", glyph = Glyphs.Copy, onClick = { run { context.copyText("Link", url) } })
                ListRow(
                    if (item.favorite) "Remove from favourites" else "Add to favourites",
                    glyph = if (item.favorite) Glyphs.StarFilled else Glyphs.Star,
                    subtitle = "Favourites appear on the home page",
                    onClick = { run { scope.container.scope.launch { repository.save(item.copy(favorite = !item.favorite)) } } },
                )
            }
            GroupBreak(12.dp)
            ListRow("Edit", glyph = Glyphs.Edit, onClick = {
                run { editing = item }
            })
            ListRow("Move to folder", glyph = Glyphs.Folder, onClick = { run { moving = item } })
            if (query.isBlank()) {
                ListRow("Move up", glyph = Glyphs.Up, onClick = { run { scope.container.scope.launch { repository.shift(item.id, -1) } } })
                ListRow("Move down", glyph = Glyphs.Down, onClick = { run { scope.container.scope.launch { repository.shift(item.id, 1) } } })
            }
            GroupBreak(12.dp)
            ListRow(
                "Delete", glyph = Glyphs.Trash, glyphTint = Evo.colors.danger, titleColor = Evo.colors.danger,
                subtitle = if (item.isFolder) "Also deletes everything inside" else null,
                onClick = {
                    run {
                        val subtree = descendants(all, item.id)
                        scope.container.scope.launch {
                            repository.delete(item.id)
                            vm.message = UiMessage("Deleted ${item.title}", "Undo") {
                                scope.container.scope.launch { repository.insertAll(listOf(item) + subtree) }
                            }
                        }
                    }
                },
            )
        }
    }

    editing?.let { item ->
        BookmarkDialog(item, onDismiss = { editing = null }) { updated ->
            scope.container.scope.launch { repository.save(updated) }
            editing = null
        }
    }

    moving?.let { item ->
        val excluded = descendants(all, item.id).mapTo(HashSet()) { it.id }.apply { add(item.id) }
        EvoSheet("Move to folder", onDismiss = { moving = null }) { dismiss ->
            fun move(target: String) {
                scope.container.scope.launch { repository.moveTo(item.id, target) }
                dismiss()
            }
            ListRow("Bookmarks", glyph = Glyphs.Bookmark, onClick = { move(BOOKMARK_ROOT) })
            folderTree(all, BOOKMARK_ROOT, 1).filter { (f, _) -> f.id !in excluded }.forEach { (target, depth) ->
                ListRow("\u2003".repeat(depth - 1) + target.title, glyph = Glyphs.Folder, onClick = { move(target.id) })
            }
        }
    }

    if (creating) {
        var name by remember { mutableStateOf("") }
        EvoDialog(
            "New folder", onDismiss = { creating = false }, confirmText = "Create",
            onConfirm = {
                if (name.isNotBlank()) scope.container.scope.launch { repository.addFolder(name.trim(), folderId) }
                creating = false
            },
        ) {
            EvoTextField(name, { name = it }, "Folder name")
        }
    }

    if (options) {
        EvoSheet("Import and export", onDismiss = { options = false }) { dismiss ->
            ListRow("Import from a file", glyph = Glyphs.Upload, subtitle = "HTML from any browser, or JSON from EVO", onClick = {
                import.launch(arrayOf("text/html", "application/json", "text/plain", "application/octet-stream"))
                dismiss()
            })
            ListRow("Export to HTML file", glyph = Glyphs.Download, enabled = all.isNotEmpty(), onClick = {
                export.launch("evo-bookmarks.html")
                dismiss()
            })
            ListRow("Export to JSON file", glyph = Glyphs.Code, enabled = all.isNotEmpty(), onClick = {
                exportJson.launch("evo-bookmarks.json")
                dismiss()
            })
        }
    }
}

@Composable
private fun BookmarkDialog(item: Bookmark, onDismiss: () -> Unit, onSave: (Bookmark) -> Unit) {
    var title by remember(item.id) { mutableStateOf(item.title) }
    var url by remember(item.id) { mutableStateOf(item.url.orEmpty()) }
    var tags by remember(item.id) { mutableStateOf(Tags.format(item.tags)) }
    val valid = item.isFolder || url.startsWith("http://") || url.startsWith("https://")
    EvoDialog(
        if (item.isFolder) "Edit folder" else "Edit bookmark",
        onDismiss = onDismiss,
        confirmText = "Save",
        onConfirm = {
            if (valid) {
                val address = if (item.isFolder) null else url.trim()
                onSave(item.copy(title = title.trim().ifEmpty { item.title }, url = address, tags = Tags.parse(tags)))
            }
        },
    ) {
        EvoTextField(title, { title = it }, "Name")
        if (!item.isFolder) {
            Spacer(Modifier.height(8.dp))
            EvoTextField(url, { url = it }, "Web address", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            Spacer(Modifier.height(8.dp))
            EvoTextField(tags, { tags = it }, "Tags, separated by commas")
        }
    }
}

private fun descendants(all: List<Bookmark>, id: String): List<Bookmark> {
    val children = all.filter { it.parentId == id }
    return children + children.flatMap { if (it.isFolder) descendants(all, it.id) else emptyList() }
}

private fun folderTree(all: List<Bookmark>, parent: String, depth: Int): List<Pair<Bookmark, Int>> =
    all.filter { it.isFolder && it.parentId == parent }.sortedBy { it.position }
        .flatMap { listOf(it to depth) + if (depth < 8) folderTree(all, it.id, depth + 1) else emptyList() }
