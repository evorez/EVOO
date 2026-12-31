package `in`.evorez.browser.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.EmptyState
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoPalette
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.GroupedItem
import `in`.evorez.browser.design.LEADING_INSET
import `in`.evorez.browser.design.LEADING_SIZE
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.ScreenScaffold
import `in`.evorez.browser.design.listPadding
import `in`.evorez.browser.downloads.DangerousFiles
import `in`.evorez.browser.downloads.Transfer
import `in`.evorez.browser.model.DownloadRecord
import `in`.evorez.browser.model.DownloadStatus
import `in`.evorez.browser.model.hostOf
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.formatBytes
import `in`.evorez.browser.ui.rememberCachedFavicon
import `in`.evorez.browser.ui.formatRelative
import `in`.evorez.browser.ui.settingsState

@Composable
fun DownloadsScreen() {
    val scope = app
    val vm = scope.vm
    val controller = scope.container.downloads
    val context = LocalContext.current
    val allRecords by controller.records.collectAsStateWithLifecycle(emptyList())
    // What private tabs downloaded stays behind their lock.
    val privateLocked = settingsState().privateTabLock && !scope.activity.privateUnlocked
    val records = if (privateLocked) allRecords.filterNot(controller::isPrivate) else allRecords
    val progress by controller.progress.collectAsStateWithLifecycle()
    var actionsFor by remember { mutableStateOf<DownloadRecord?>(null) }
    var confirmOpen by remember { mutableStateOf<DownloadRecord?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val shownSelected = records.filter { it.id in selectedIds }

    fun exitSelection() {
        selecting = false
        selectedIds = emptySet()
    }

    fun toggle(record: DownloadRecord) {
        selectedIds = if (record.id in selectedIds) selectedIds - record.id else selectedIds + record.id
    }

    // Back — system gesture or the scaffold arrow — closes the topmost layer
    // first (sheet/dialogs, then selection mode) and only pops the screen when
    // nothing is open. The arrow used to pop unconditionally, disposing the
    // screen under an open sheet mid-animation; that is the Downloads crash.
    fun closeTopLayer(): Boolean = when {
        actionsFor != null || confirmOpen != null || confirmClear || confirmDelete -> {
            actionsFor = null
            confirmOpen = null
            confirmClear = false
            confirmDelete = false
            true
        }
        selecting -> {
            exitSelection()
            true
        }
        else -> false
    }
    BackHandler(
        enabled = actionsFor != null || confirmOpen != null || confirmClear || confirmDelete || selecting,
    ) { closeTopLayer() }

    fun launch(record: DownloadRecord) {
        val intent = controller.openIntent(record)
        if (intent == null || !scope.activity.launch(intent)) vm.message = UiMessage("No app can open this file")
    }

    fun open(record: DownloadRecord) {
        if (record.status != DownloadStatus.COMPLETED) return
        if (DangerousFiles.isDangerous(record.fileName, record.mimeType)) confirmOpen = record else launch(record)
    }

    ScreenScaffold(
        if (selecting) "${shownSelected.size} selected" else "Downloads",
        onBack = { if (!closeTopLayer()) scope.nav.back() },
        actions = {
            if (selecting) {
                EvoIconButton(
                    Glyphs.Check, "Select all",
                    {
                        selectedIds = if (shownSelected.size == records.size) emptySet()
                        else records.map { it.id }.toSet()
                    },
                )
                EvoIconButton(
                    Glyphs.Trash, "Delete selected", { confirmDelete = true },
                    enabled = shownSelected.isNotEmpty(),
                )
                EvoIconButton(Glyphs.Close, "Done", { exitSelection() })
            } else if (records.isNotEmpty()) {
                EvoIconButton(Glyphs.Trash, "Clear downloads", { confirmClear = true })
            }
        },
    ) {
        if (records.isEmpty()) EmptyState(Glyphs.Download, "No downloads", "Files you download appear here.")
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }, contentPadding = listPadding()) {
            itemsIndexed(records, key = { _, record -> record.id }) { index, record ->
                val transfer = progress[record.id]
                val checked = record.id in selectedIds
                GroupedItem(index, records.size, separatorInset = LEADING_INSET) {
                    Column {
                        ListRow(
                            title = record.fileName,
                            subtitle = describe(record, transfer),
                            leading = {
                                if (selecting) SelectionCheck(checked)
                                else DownloadFrame(record, isPrivate = controller.isPrivate(record))
                            },
                            onClick = {
                                if (selecting) toggle(record)
                                else if (record.status == DownloadStatus.COMPLETED) open(record) else actionsFor = record
                            },
                            onLongClick = {
                                if (selecting) toggle(record) else {
                                    selecting = true
                                    selectedIds = selectedIds + record.id
                                }
                            },
                            trailing = {
                                if (!selecting) when (record.status) {
                                    DownloadStatus.RUNNING, DownloadStatus.QUEUED -> {
                                        EvoIconButton(Glyphs.Pause, "Pause ${record.fileName}", { controller.pause(record.id) }, iconSize = 16.dp)
                                        EvoIconButton(Glyphs.Close, "Cancel ${record.fileName}", { controller.cancel(record) }, iconSize = 16.dp)
                                    }
                                    DownloadStatus.PAUSED -> {
                                        EvoIconButton(Glyphs.Play, "Resume ${record.fileName}", { controller.resume(record) }, iconSize = 16.dp)
                                        EvoIconButton(Glyphs.Close, "Cancel ${record.fileName}", { controller.cancel(record) }, iconSize = 16.dp)
                                    }
                                    DownloadStatus.FAILED, DownloadStatus.CANCELLED -> EvoIconButton(
                                        Glyphs.Reload, "Retry ${record.fileName}",
                                        { if (record.status == DownloadStatus.FAILED) controller.resume(record) else controller.restart(record) },
                                        enabled = record.url.startsWith("http"), iconSize = 16.dp,
                                    )
                                    DownloadStatus.COMPLETED ->
                                        EvoIconButton(Glyphs.More, "Actions for ${record.fileName}", { actionsFor = record }, iconSize = 18.dp)
                                }
                            },
                        )
                        if (record.status == DownloadStatus.RUNNING) {
                            val total = transfer?.total ?: record.totalBytes
                            val bytes = transfer?.bytes ?: record.receivedBytes
                            val modifier = Modifier.fillMaxWidth().padding(start = LEADING_INSET, end = 16.dp, bottom = 12.dp)
                            if (total > 0) {
                                LinearProgressIndicator(
                                    progress = { (bytes.toFloat() / total).coerceIn(0f, 1f) },
                                    modifier = modifier, color = Evo.colors.accent, trackColor = Evo.colors.fill, drawStopIndicator = {},
                                )
                            } else {
                                LinearProgressIndicator(modifier = modifier, color = Evo.colors.accent, trackColor = Evo.colors.fill)
                            }
                        }
                    }
                }
            }
        }
    }

    actionsFor?.let { record ->
        EvoSheet(record.fileName, onDismiss = { actionsFor = null }) { dismiss ->
            fun run(action: () -> Unit) {
                action()
                dismiss()
            }
            Text(
                record.url.take(300), style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 3,
                modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 2.dp, bottom = 12.dp),
            )
            if (record.status == DownloadStatus.COMPLETED) {
                ListRow("Open", glyph = Glyphs.External, onClick = { run { open(record) } })
                ListRow("Share", glyph = Glyphs.Share, onClick = {
                    run { controller.shareIntent(record)?.let { scope.activity.launch(it) } }
                })
            }
            if (record.url.startsWith("http")) {
                ListRow("Copy download link", glyph = Glyphs.Copy, onClick = { run { context.copyText("Link", record.url) } })
                ListRow("Download again", glyph = Glyphs.Reload, onClick = { run { controller.restart(record) } })
            }
            GroupBreak(12.dp)
            ListRow("Remove from list", glyph = Glyphs.Close, subtitle = "The file is kept", onClick = {
                run { controller.remove(record, deleteFile = false) }
            })
            ListRow("Delete file", glyph = Glyphs.Trash, glyphTint = Evo.colors.danger, titleColor = Evo.colors.danger, onClick = {
                run { controller.remove(record, deleteFile = true) }
            })
        }
    }

    confirmOpen?.let { record ->
        EvoDialog(
            "Open this file?",
            onDismiss = { confirmOpen = null },
            confirmText = "Open",
            onConfirm = {
                confirmOpen = null
                launch(record)
            },
            danger = true,
        ) {
            Text(
                "${record.fileName} can install software or run code. Only open it if you trust where it came from.",
                style = Evo.type.body, color = Evo.colors.text,
            )
        }
    }

    if (confirmClear) {
        EvoDialog(
            "Clear all downloads?",
            onDismiss = { confirmClear = false },
            confirmText = "Clear",
            onConfirm = {
                confirmClear = false
                controller.removeAll(records, deleteFile = false)
                exitSelection()
                vm.message = UiMessage("Downloads cleared")
            },
            danger = true,
        ) {
            Text(
                "Every download leaves the list. The files stay in your Download folder.",
                style = Evo.type.body, color = Evo.colors.text,
            )
        }
    }

    if (confirmDelete) {
        EvoDialog(
            "Delete ${shownSelected.size} downloads?",
            onDismiss = { confirmDelete = false },
            confirmText = "Delete",
            onConfirm = {
                val count = shownSelected.size
                confirmDelete = false
                controller.removeAll(shownSelected, deleteFile = true)
                exitSelection()
                vm.message = UiMessage(if (count == 1) "1 download deleted" else "$count downloads deleted")
            },
            danger = true,
        ) {
            Text(
                "These files will be removed from your device too. This can't be undone.",
                style = Evo.type.body, color = Evo.colors.text,
            )
        }
    }
}

@Composable
private fun SelectionCheck(checked: Boolean) {
    Box(
        Modifier
            .size(LEADING_SIZE)
            .clip(RoundedCornerShape(8.dp))
            .background(if (checked) Evo.colors.accent else Color.Transparent)
            .border(1.5.dp, if (checked) Evo.colors.accent else Evo.colors.separator, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) EvoIcon(Glyphs.Check, null, tint = Evo.colors.onAccent, size = LEADING_SIZE * 0.55f)
    }
}

/**
 * FIX-11 download frame: the file-type tile is the frame; inside it sits the
 * source site's cached favicon when one is already known, otherwise the
 * file-type glyph. Fixed [LEADING_SIZE] from the first composition (queued
 * records included) so rows never jump; the favicon decision is taken once
 * per record (cache-only — no network, no swap-in later). Private downloads
 * never show a source mark. Deliberately NOT a media thumbnail.
 */
internal enum class DownloadFrameContent { Favicon, Glyph }

/** FIX-11 decision: source mark only for non-private downloads with a cached favicon. */
internal fun downloadFrameContent(isPrivate: Boolean, hasCachedFavicon: Boolean): DownloadFrameContent =
    if (!isPrivate && hasCachedFavicon) DownloadFrameContent.Favicon else DownloadFrameContent.Glyph

@Composable
private fun DownloadFrame(record: DownloadRecord, isPrivate: Boolean) {
    val favicon = if (isPrivate) null else rememberCachedFavicon(record.url)
    val tile = tileFor(record)
    Box(
        Modifier
            .size(LEADING_SIZE)
            .clip(RoundedCornerShape(LEADING_SIZE * 0.27f))
            .background(Brush.verticalGradient(listOf(lerp(tile, Color.White, 0.14f), tile))),
        contentAlignment = Alignment.Center,
    ) {
        val cached = favicon
        if (cached != null && downloadFrameContent(isPrivate, hasCachedFavicon = true) == DownloadFrameContent.Favicon) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(LEADING_SIZE * 0.17f)
                    .clip(RoundedCornerShape(LEADING_SIZE * 0.16f))
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    cached.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().padding(LEADING_SIZE * 0.05f),
                    contentScale = ContentScale.Fit,
                )
            }
        } else {
            EvoIcon(glyphFor(record), null, tint = Color.White, size = LEADING_SIZE * 0.62f)
        }
    }
}

private fun glyphFor(record: DownloadRecord): Glyph = when {
    DangerousFiles.isDangerous(record.fileName, record.mimeType) -> Glyphs.Warning
    record.mimeType.startsWith("audio/") -> Glyphs.Volume
    record.mimeType.startsWith("video/") -> Glyphs.Play
    record.mimeType.startsWith("image/") -> Glyphs.Grid
    record.mimeType == "multipart/related" || record.mimeType.startsWith("text/html") -> Glyphs.Globe
    else -> Glyphs.Download
}

private fun tileFor(record: DownloadRecord): Color = when {
    record.status == DownloadStatus.FAILED || DangerousFiles.isDangerous(record.fileName, record.mimeType) -> EvoPalette.Tiles.Red
    record.mimeType.startsWith("audio/") -> EvoPalette.Tiles.Pink
    record.mimeType.startsWith("video/") -> EvoPalette.Tiles.Purple
    record.mimeType.startsWith("image/") -> EvoPalette.Tiles.Green
    else -> EvoPalette.Tiles.Blue
}

private fun runningSuffix(transfer: Transfer?, bytes: Long, total: Long): String {
    val speed = transfer?.bytesPerSecond?.takeIf { it > 0 } ?: return ""
    val parts = mutableListOf("${formatBytes(speed)}/s")
    if (total > bytes) {
        val seconds = (total - bytes) / speed
        parts += when {
            seconds < 60 -> "${seconds}s left"
            seconds < 3600 -> "${seconds / 60}m left"
            else -> "${seconds / 3600}h left"
        }
    }
    if ((transfer?.connections ?: 0) > 1) parts += "${transfer!!.connections} connections"
    return parts.joinToString("  ·  ", prefix = "  ·  ")
}

private fun describe(record: DownloadRecord, transfer: Transfer?): String {
    val bytes = transfer?.bytes ?: record.receivedBytes
    val total = transfer?.total ?: record.totalBytes
    val amount = if (total > 0) "${formatBytes(bytes)} of ${formatBytes(total)}" else formatBytes(bytes)
    return when (record.status) {
        DownloadStatus.QUEUED -> "Waiting"
        DownloadStatus.RUNNING -> amount + runningSuffix(transfer, bytes, total)
        DownloadStatus.PAUSED -> "Paused  ·  $amount"
        DownloadStatus.FAILED -> "Failed: ${record.error ?: "unknown error"}"
        DownloadStatus.CANCELLED -> "Cancelled"
        DownloadStatus.COMPLETED -> listOfNotNull(
            formatBytes(record.receivedBytes),
            hostOf(record.url),
            formatRelative(record.createdAt),
        ).joinToString("  ·  ")
    }
}
