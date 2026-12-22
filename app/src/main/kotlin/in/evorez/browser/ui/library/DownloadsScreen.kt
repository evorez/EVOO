package `in`.evorez.browser.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.EmptyState
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.ScreenScaffold
import `in`.evorez.browser.downloads.DangerousFiles
import `in`.evorez.browser.downloads.Transfer
import `in`.evorez.browser.model.DownloadRecord
import `in`.evorez.browser.model.DownloadStatus
import `in`.evorez.browser.model.hostOf
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.formatBytes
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

    fun launch(record: DownloadRecord) {
        val intent = controller.openIntent(record)
        if (intent == null || !scope.activity.launch(intent)) vm.message = UiMessage("No app can open this file")
    }

    fun open(record: DownloadRecord) {
        if (record.status != DownloadStatus.COMPLETED) return
        if (DangerousFiles.isDangerous(record.fileName, record.mimeType)) confirmOpen = record else launch(record)
    }

    ScreenScaffold("Downloads", onBack = { scope.nav.back() }) {
        if (records.isEmpty()) EmptyState(Glyphs.Download, "No downloads", "Files you download appear here.")
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(records, key = { it.id }) { record ->
                val transfer = progress[record.id]
                Column {
                    ListRow(
                        title = record.fileName,
                        subtitle = describe(record, transfer),
                        glyph = glyphFor(record),
                        glyphTint = if (record.status == DownloadStatus.FAILED) Evo.colors.danger else Evo.colors.accent,
                        onClick = { if (record.status == DownloadStatus.COMPLETED) open(record) else actionsFor = record },
                        onLongClick = { actionsFor = record },
                        trailing = {
                            when (record.status) {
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
                        val modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = { (bytes.toFloat() / total).coerceIn(0f, 1f) },
                                modifier = modifier, color = Evo.colors.accent, drawStopIndicator = {},
                            )
                        } else {
                            LinearProgressIndicator(modifier = modifier, color = Evo.colors.accent)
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
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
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
            ListRow("Remove from list", glyph = Glyphs.Close, subtitle = "The file is kept", onClick = {
                run { controller.remove(record, deleteFile = false) }
            })
            ListRow("Delete file", glyph = Glyphs.Trash, titleColor = Evo.colors.danger, onClick = {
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
}

private fun glyphFor(record: DownloadRecord): Glyph = when {
    DangerousFiles.isDangerous(record.fileName, record.mimeType) -> Glyphs.Warning
    record.mimeType.startsWith("audio/") -> Glyphs.Volume
    record.mimeType.startsWith("video/") -> Glyphs.Play
    record.mimeType.startsWith("image/") -> Glyphs.Grid
    record.mimeType == "multipart/related" || record.mimeType.startsWith("text/html") -> Glyphs.Globe
    else -> Glyphs.Download
}

private fun describe(record: DownloadRecord, transfer: Transfer?): String {
    val bytes = transfer?.bytes ?: record.receivedBytes
    val total = transfer?.total ?: record.totalBytes
    val amount = if (total > 0) "${formatBytes(bytes)} of ${formatBytes(total)}" else formatBytes(bytes)
    return when (record.status) {
        DownloadStatus.QUEUED -> "Waiting"
        DownloadStatus.RUNNING -> amount + (transfer?.bytesPerSecond?.takeIf { it > 0 }?.let { "  ·  ${formatBytes(it)}/s" } ?: "")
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
