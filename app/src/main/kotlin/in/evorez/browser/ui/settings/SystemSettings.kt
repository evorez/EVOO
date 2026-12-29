package `in`.evorez.browser.ui.settings

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.BuildConfig
import `in`.evorez.browser.backup.BackupCodec
import `in`.evorez.browser.backup.BackupContent
import `in`.evorez.browser.backup.BackupReadResult
import `in`.evorez.browser.backup.BookmarkMerge
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.CARD_MARGIN
import `in`.evorez.browser.design.CheckRow
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoPalette.Tiles
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.R
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.cell
import `in`.evorez.browser.dns.DnsProfiles
import `in`.evorez.browser.dns.DnsTestResult
import `in`.evorez.browser.dns.DnsTester
import `in`.evorez.browser.dns.EncryptedDns
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.FullscreenMode
import `in`.evorez.browser.model.ToolbarShortcut
import `in`.evorez.browser.model.DnsProfile
import `in`.evorez.browser.model.ParsedUrl
import `in`.evorez.browser.model.PerformancePreset
import `in`.evorez.browser.model.RefreshRate
import `in`.evorez.browser.model.UserAgentProfile
import `in`.evorez.browser.tabs.SessionCodec
import `in`.evorez.browser.tabs.SuspensionPolicy
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PrivateDns(val server: String?, val active: Boolean)

private fun privateDns(context: Context): PrivateDns {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val link = manager.activeNetwork?.let { manager.getLinkProperties(it) }
    if (link == null || Build.VERSION.SDK_INT < 28) return PrivateDns(null, false)
    return PrivateDns(link.privateDnsServerName, link.isPrivateDnsActive)
}

@Composable
internal fun DnsSettings(settings: BrowserSettings, update: Update) {
    val context = LocalContext.current
    val vm = app.vm
    val scope = rememberCoroutineScope()
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose {}
    }
    val status = remember(resumed) { privateDns(context) }
    val results = remember { mutableStateMapOf<String, String>() }
    var adding by remember { mutableStateOf(false) }
    var showRoutingInfo by remember { mutableStateOf(false) }

    val dns = app.container.dns
    val routing by dns.state.collectAsStateWithLifecycle()
    val profiles = DnsProfiles.all(settings.customDnsProfiles)
    val chosen = profiles.firstOrNull { it.id == settings.encryptedDnsProfileId }

    SectionHeader("DNS for pages in EVO")
    Note(
        when {
            !dns.supported -> "This version of Android System WebView can't send pages through EVO, so names are looked up by Android. " +
                "Android's Private DNS below still encrypts them."
            routing is EncryptedDns.State.Failed -> "EVO's DNS couldn't start, so Android's DNS is used."
            chosen != null -> "Applied by EVO: pages, downloads and EVO's own requests look names up with ${chosen.name}. Other apps don't."
            else -> "System-managed: Android resolves names, using Private DNS if it is set up."
        },
    )
    CheckRow("Android's DNS", value = "System-managed", selected = chosen == null, onSelect = {
        update { it.copy(encryptedDnsProfileId = null) }
    })
    profiles.forEach { profile ->
        CheckRow(
            profile.name,
            value = results[profile.id] ?: if (profile.dohUrl != null) "DoH" else "DoT",
            selected = chosen?.id == profile.id,
            enabled = dns.supported,
            onSelect = { update { it.copy(encryptedDnsProfileId = profile.id) } },
            actions = {
                profile.dotHost?.let { host ->
                    EvoIconButton(Glyphs.Copy, "Copy ${profile.name} hostname", {
                        context.copyText("Private DNS hostname", host)
                        vm.message = UiMessage("Copied $host")
                    }, iconSize = 17.dp)
                }
                EvoIconButton(Glyphs.Play, "Test ${profile.name}", {
                    results[profile.id] = "Testing…"
                    scope.launch {
                        results[profile.id] = withContext(Dispatchers.IO) { test(profile) }
                    }
                }, iconSize = 15.dp)
                if (!profile.builtIn) {
                    EvoIconButton(Glyphs.Trash, "Delete ${profile.name}", {
                        update {
                            it.copy(
                                customDnsProfiles = it.customDnsProfiles - profile,
                                encryptedDnsProfileId = it.encryptedDnsProfileId.takeUnless { id -> id == profile.id },
                            )
                        }
                    }, iconSize = 17.dp)
                }
            },
        )
    }
    ListRow("Add a resolver", titleColor = Evo.colors.accent, onClick = { adding = true })
    ListRow(
        "How EVO routes names", opensPage = true,
        onClick = { showRoutingInfo = true },
    )
    if (showRoutingInfo) {
        EvoDialog("How EVO routes names", onDismiss = { showRoutingInfo = false }, confirmText = "Done", onConfirm = { showRoutingInfo = false }) {
            Text(
                "While a resolver is chosen, EVO passes pages through a small proxy on this phone that only this app can use. " +
                    "Pages stay encrypted end to end, but HTTP/3 is not used, and names on your local network still go to Android. " +
                    "Tests look up example.com with the resolver directly, so they show whether this network lets you reach it.\n\n" +
                    "Setting Android Private DNS: paste a resolver's hostname under Private DNS in Android's network settings.",
                style = Evo.type.body, color = Evo.colors.text,
            )
        }
    }

    SectionHeader("Android Private DNS (all apps)")
    ListRow(
        "Private DNS on this network",
        value = when {
            Build.VERSION.SDK_INT < 28 -> "Needs Android 9+"
            status.server != null -> {
                val known = DnsProfiles.forDotHost(status.server, settings.customDnsProfiles)?.name
                status.server + (known?.let { " ($it)" } ?: "")
            }
            status.active -> "Encrypted"
            else -> "Not encrypted"
        },
        glyph = if (status.active) Glyphs.ShieldCheck else Glyphs.Shield,
        tile = if (status.active) Tiles.Green else Tiles.Grey,
    )
    ListRow("Open Android network settings", opensPage = true, onClick = {
        runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
            .onFailure { vm.message = UiMessage("Open Settings, then Network & internet") }
    })

    if (adding) AddResolver(onDismiss = { adding = false }) { profile ->
        update { it.copy(customDnsProfiles = it.customDnsProfiles + profile) }
        adding = false
    }
}

private fun test(profile: DnsProfile): String {
    val tester = DnsTester()
    fun describe(label: String, result: DnsTestResult) = when (result) {
        is DnsTestResult.Success -> "$label works: ${result.millis} ms"
        is DnsTestResult.Failure -> "$label failed: ${result.reason}"
    }
    return listOfNotNull(
        profile.dohUrl?.let { describe("DNS-over-HTTPS", tester.testDoh(it)) },
        profile.dotHost?.let { describe("DNS-over-TLS", tester.testDot(it)) },
    ).joinToString("\n")
}

@Composable
private fun AddResolver(onDismiss: () -> Unit, onAdd: (DnsProfile) -> Unit) {
    var name by remember { mutableStateOf("") }
    var doh by remember { mutableStateOf("") }
    var dot by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    EvoDialog("Add resolver", onDismiss, confirmText = "Add", onConfirm = {
        error = when {
            name.isBlank() -> "Give it a name"
            doh.isBlank() && dot.isBlank() -> "Enter a DoH address or a DoT hostname"
            doh.isNotBlank() -> DnsProfiles.validateDohUrl(doh.trim()) ?: dot.takeIf { it.isNotBlank() }?.let { DnsProfiles.validateDotHost(it) }
            else -> DnsProfiles.validateDotHost(dot)
        }
        if (error == null) {
            onAdd(
                DnsProfile(
                    "custom-" + UUID.randomUUID(), name.trim(),
                    doh.trim().ifEmpty { null }, dot.trim().trimEnd('.').ifEmpty { null },
                ),
            )
        }
    }) {
        val uri = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false)
        EvoTextField(name, { name = it }, "Name")
        Spacer(Modifier.height(8.dp))
        EvoTextField(doh, { doh = it }, "https://dns.example/dns-query", keyboardOptions = uri)
        Spacer(Modifier.height(8.dp))
        EvoTextField(dot, { dot = it }, "DoT hostname, e.g. dns.example", keyboardOptions = uri)
        error?.let { Text(it, style = Evo.type.caption, color = Evo.colors.danger) }
    }
}

private fun folderName(tree: String): String = runCatching {
    DocumentsContract.getTreeDocumentId(tree.toUri()).substringAfter(':').ifEmpty { "Storage root" }
}.getOrDefault("Chosen folder")

/** The system's direct "allow" dialog excusing EVO from battery limits, so 2X transfers are not throttled in the background. */
    // Sideloaded builds have no Play review; this fires only from the user's own settings toggle.
@SuppressLint("BatteryLife")
private fun requestIgnoreBatteryOptimizations(context: Context) {
    val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
    if (power.isIgnoringBatteryOptimizations(context.packageName)) return
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        .setData("package:${context.packageName}".toUri())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/** Which shortcuts the Toolbar (the 3-dots menu) shows; turn off anything not wanted. */
@Composable
internal fun ToolbarMenuSettings(settings: BrowserSettings, update: Update) {
    GroupBreak(8.dp)
    ToolbarShortcut.entries.forEach { shortcut ->
        SwitchRow(
            shortcut.title, shortcut in settings.toolbarShortcuts,
            { on ->
                update { s ->
                    s.copy(
                        toolbarShortcuts = if (on) s.toolbarShortcuts + shortcut else s.toolbarShortcuts - shortcut,
                    )
                }
            },
        )
    }
    InfoRow("Hidden toolbar items", "Hidden items disappear from the Toolbar menu until turned back on here.")
}

@Composable
internal fun DownloadSettings(settings: BrowserSettings, update: Update) {
    val context = LocalContext.current
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    fun release(tree: String?) {
        if (tree != null) runCatching { context.contentResolver.releasePersistableUriPermission(tree.toUri(), flags) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.takePersistableUriPermission(uri, flags)
        release(settings.downloadTreeUri?.takeIf { it != uri.toString() })
        update { it.copy(downloadTreeUri = uri.toString()) }
    }

    GroupBreak(8.dp)
    SwitchRow(
        "Ask before downloading", settings.confirmDownloads, { on -> update { it.copy(confirmDownloads = on) } },
        subtitle = "Files that can install software or run code always ask",
    )
    SwitchRow(
        "2X download speed", settings.fastDownloads,
        { on ->
            update { it.copy(fastDownloads = on) }
            if (on) requestIgnoreBatteryOptimizations(context)
        },
        subtitle = "Split large downloads into parallel connections when the server allows ranges",
    )
    if (settings.fastDownloads) {
        ListRow(
            "Connections",
            value = when (settings.downloadConnections) {
                0 -> "Auto"
                1 -> "1 (single stream)"
                else -> settings.downloadConnections.toString()
            },
            opensPage = true,
            onClick = {
                val options = listOf(0, 1, 4, 8, 16, 32)
                val next = options[(options.indexOf(settings.downloadConnections).coerceAtLeast(0) + 1) % options.size]
                update { it.copy(downloadConnections = next) }
            },
        )
        InfoRow("Auto", "4 connections on Wi-Fi, 2 on mobile data. Servers that ignore ranges always fall back to one safe stream.")
    }
    ListRow(
        "Simultaneous downloads",
        value = if (settings.maxSimultaneousDownloads <= 0) "Unlimited" else settings.maxSimultaneousDownloads.toString(),
        opensPage = true,
        onClick = {
            val options = listOf(1, 2, 3, 5, 0)
            val next = options[(options.indexOf(settings.maxSimultaneousDownloads).coerceAtLeast(0) + 1) % options.size]
            update { it.copy(maxSimultaneousDownloads = next) }
        },
    )
    SwitchRow(
        "Wi-Fi only", settings.wifiOnlyDownloads,
        { on -> update { it.copy(wifiOnlyDownloads = on) } },
        subtitle = "Wait for Wi-Fi before starting downloads",
    )
    ListRow(
        "Speed limit",
        value = if (settings.downloadSpeedLimitKBps <= 0) "No limit" else "${settings.downloadSpeedLimitKBps} KB/s",
        opensPage = true,
        onClick = {
            val options = listOf(0, 256, 512, 1024, 2048)
            val next = options[(options.indexOf(settings.downloadSpeedLimitKBps).coerceAtLeast(0) + 1) % options.size]
            update { it.copy(downloadSpeedLimitKBps = next) }
        },
    )
    ListRow(
        "Pause below battery",
        value = if (settings.downloadMinBatteryPercent <= 0) "Off" else "${settings.downloadMinBatteryPercent}%",
        opensPage = true,
        onClick = {
            val options = listOf(0, 15, 25, 50)
            val next = options[(options.indexOf(settings.downloadMinBatteryPercent).coerceAtLeast(0) + 1) % options.size]
            update { it.copy(downloadMinBatteryPercent = next) }
        },
    )
    ListRow(
        "Save to",
        value = settings.downloadTreeUri?.let(::folderName) ?: "Downloads folder",
        opensPage = true,
        onClick = { picker.launch(null) },
    )
    if (settings.downloadTreeUri != null) {
        ListRow("Use the Downloads folder", titleColor = Evo.colors.accent, onClick = {
            release(settings.downloadTreeUri)
            update { it.copy(downloadTreeUri = null) }
        })
    }
    InfoRow("Private tab downloads", "Downloads from private tabs are saved as files but never listed after the private session ends.")
}

@Composable
internal fun MediaSettings(settings: BrowserSettings, update: Update) {
    val capabilities = app.container.engine.capabilities
    GroupBreak(8.dp)
    SwitchRow(
        "Picture-in-picture when leaving", settings.autoPictureInPicture, { on -> update { it.copy(autoPictureInPicture = on) } },
    )
    SwitchRow(
        "Play in the background", settings.backgroundPlayback, { on -> update { it.copy(backgroundPlayback = on) } },
        value = if (capabilities.mediaBridge) null else "Not supported",
        enabled = capabilities.mediaBridge,
    )
    SwitchRow(
        "Turn wide videos to landscape", settings.landscapeFullscreenVideo,
        { on -> update { it.copy(landscapeFullscreenVideo = on) } },
    )
    // Fullscreen behaviour lives with media (EVO-04), not the address bar.
    ChoiceRow("Fullscreen mode", FullscreenMode.entries, settings.fullscreenMode, { it.label() }) { mode ->
        update { it.copy(fullscreenMode = mode) }
    }
    InfoRow("Background playback", "Some sites stop playback when they are in the background, and EVO doesn't work around their rules.")
}

@Composable
internal fun AdvancedSettings(settings: BrowserSettings, update: Update) {
    val scope = app
    var resetting by remember { mutableStateOf(false) }

    SectionHeader("Performance")
    ChoiceRow(null, PerformancePreset.entries, settings.performance, { it.label() }) { preset -> update { it.copy(performance = preset) } }
    Note("Keeps up to ${SuspensionPolicy.maxLiveSessions(settings.performance)} tabs loaded. Others reload when you return to them.")
    ChoiceRow("Refresh rate", RefreshRate.entries, settings.refreshRate, { it.hertz?.takeIf { hz -> hz < 1000 }?.let { hz -> "$hz Hz" } ?: it.label() }) { rate -> update { it.copy(refreshRate = rate) } }
    Note(
        if (settings.performance == PerformancePreset.BATTERY_SAVER) "Battery saver leaves Highest to the system."
        else "Rates the display doesn't offer fall back to the nearest one it does. Android can still lower it to save power.",
    )

    SectionHeader("Pages")
    SwitchRow(
        "JavaScript", settings.javaScriptEnabled, { on -> update { it.copy(javaScriptEnabled = on) } },
        subtitle = "Turning it off breaks many sites; you can allow it per site",
    )
    ChoiceRow(
        "User agent", UserAgentProfile.entries, settings.userAgentProfile,
        {
            when (it) {
                UserAgentProfile.DESKTOP_LINUX -> "Desktop Linux"
                UserAgentProfile.DESKTOP_MAC -> "Desktop Mac"
                UserAgentProfile.IPHONE -> "iPhone"
                else -> it.label()
            }
        },
    ) { profile -> update { it.copy(userAgentProfile = profile) } }
    if (settings.userAgentProfile == UserAgentProfile.CUSTOM) {
        EvoTextField(
            settings.customUserAgent, { value -> update { it.copy(customUserAgent = value.replace("\n", "").take(400)) } },
            "User agent string", Modifier.cell(), plain = true,
        )
    }
    InfoRow("User agents", "A different user agent only changes what sites are told. Rendering is still done by this device's WebView.")

    SectionHeader("Reset")
    ListRow("Reset all settings", titleColor = Evo.colors.danger, onClick = { resetting = true })
    if (resetting) {
        EvoDialog("Reset settings?", onDismiss = { resetting = false }, confirmText = "Reset", danger = true, onConfirm = {
            update { BrowserSettings() }
            resetting = false
            scope.vm.message = UiMessage("Settings reset")
        }) {
            Text("Bookmarks, history, tabs and site settings are kept.", style = Evo.type.body, color = Evo.colors.text)
        }
    }
}

@Composable
internal fun BackupSettings(settings: BrowserSettings, update: Update) {
    val scope = app
    val context = LocalContext.current
    var includeHistory by remember { mutableStateOf(false) }
    var includeTabs by remember { mutableStateOf(true) }
    var password by remember { mutableStateOf("") }
    var locked by remember { mutableStateOf<ByteArray?>(null) }
    var pending by remember { mutableStateOf<BackupContent?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun message(text: String) {
        scope.vm.message = UiMessage(text)
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val withHistory = includeHistory
        val withTabs = includeTabs
        val secret = password.toCharArray()
        busy = true
        scope.container.scope.launch {
            val content = BackupContent(
                createdAt = System.currentTimeMillis(),
                appVersion = BuildConfig.VERSION_NAME,
                settings = scope.container.settings,
                bookmarks = scope.container.bookmarks.snapshot(),
                siteSettings = scope.container.siteMap.value.values.toList(),
                history = if (withHistory) scope.container.history.snapshot() else null,
                tabSession = if (withTabs) SessionCodec.encode(scope.vm.tabs.value) else null,
            )
            val saved = withContext(Dispatchers.IO) {
                val bytes = BackupCodec.write(content, secret.takeIf { it.isNotEmpty() })
                secret.fill('\u0000')
                runCatching {
                    val out = context.contentResolver.openOutputStream(uri, "wt") ?: return@runCatching false
                    out.use { it.write(bytes) }
                    true
                }.getOrDefault(false)
            }
            busy = false
            password = ""
            message(if (saved) "Backup saved" else "Could not write the backup")
        }
    }

    fun handle(bytes: ByteArray, secret: CharArray?) {
        busy = true
        scope.container.scope.launch {
            val result = withContext(Dispatchers.Default) { BackupCodec.read(bytes, secret) }
            busy = false
            when (result) {
                is BackupReadResult.Success -> {
                    locked = null
                    pending = result.content
                }
                BackupReadResult.PasswordRequired -> locked = bytes
                BackupReadResult.WrongPassword -> {
                    locked = bytes
                    message("Wrong password")
                }
                is BackupReadResult.Invalid -> {
                    locked = null
                    message(result.reason)
                }
            }
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.container.scope.launch {
            val bytes = withContext(Dispatchers.IO) { readLimited(context, uri, BackupCodec.MAX_SIZE) }
            if (bytes == null) message("Could not read that file") else handle(bytes, null)
        }
    }

    SectionHeader("Export")
    SwitchRow("Include history", includeHistory, { includeHistory = it })
    SwitchRow("Include open tabs", includeTabs, { includeTabs = it })
    EvoTextField(
        password, { password = it }, "Password (optional, encrypts the file)",
        Modifier.cell(), visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), plain = true,
    )
    Note("Settings, bookmarks and site settings, plus what you choose here. Cookies, site data and private tabs are never included.")
    Note(if (password.isEmpty()) "Without a password, anyone with the file can read it." else "Encrypted with AES-256. A lost password can't be recovered.")
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 10.dp)) {
        EvoButton("Export backup", {
            val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            exporter.launch("evo-backup-$date.evobackup")
        }, Modifier.weight(1f), emphasis = ButtonEmphasis.PRIMARY, enabled = !busy)
    }

    SectionHeader("Restore")
    ListRow("Import a backup", titleColor = Evo.colors.accent, enabled = !busy, onClick = { importer.launch(arrayOf("*/*")) })

    locked?.let { bytes ->
        var secret by remember { mutableStateOf("") }
        EvoDialog("Encrypted backup", onDismiss = { locked = null }, confirmText = "Unlock", onConfirm = {
            if (secret.isNotEmpty()) {
                locked = null
                handle(bytes, secret.toCharArray())
            }
        }) {
            EvoTextField(
                secret, { secret = it }, "Password", visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
        }
    }

    pending?.let { content ->
        var restoreSettings by remember { mutableStateOf(content.settings != null) }
        EvoDialog("Restore this backup?", onDismiss = { pending = null }, confirmText = "Restore", onConfirm = {
            pending = null
            scope.container.scope.launch {
                restore(scope.container, scope.vm, content, restoreSettings)
                message("Backup restored")
            }
        }) {
            val date = SimpleDateFormat("d MMM yyyy, HH:mm", LocalLocale.current.platformLocale).format(Date(content.createdAt))
            Text(
                "Made on $date with EVO ${content.appVersion}.\n" +
                    "${content.bookmarks.count { !it.isFolder }} bookmarks, ${content.siteSettings.size} site settings" +
                    (content.history?.let { ", ${it.size} history entries" } ?: "") + ".\n" +
                    "Bookmarks and history are added to what you have.",
                style = Evo.type.body, color = Evo.colors.text,
            )
            if (content.settings != null) {
                SwitchRow("Replace my settings", restoreSettings, { restoreSettings = it })
            }
        }
    }
}

private fun readLimited(context: Context, uri: Uri, limit: Int): ByteArray? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
            if (output.size() > limit) return null
        }
        output.toByteArray()
    }
}.getOrNull()

private suspend fun restore(
    container: `in`.evorez.browser.AppContainer,
    vm: `in`.evorez.browser.browser.BrowserViewModel,
    content: BackupContent,
    restoreSettings: Boolean,
) {
    val restored = content.settings
    if (restoreSettings && restored != null) {
        // The wallpaper and download folder refer to files and grants that only exist on the source device.
        container.settingsStore.update { current ->
            restored.copy(
                wallpaperFile = current.wallpaperFile,
                downloadTreeUri = current.downloadTreeUri,
                onboardingDone = current.onboardingDone,
            )
        }
    }
    container.bookmarks.insertAll(BookmarkMerge.additions(container.bookmarks.snapshot(), content.bookmarks))
    content.siteSettings.forEach { container.siteSettings.save(it) }
    content.history?.let { container.history.merge(it) }
    content.tabSession?.let { SessionCodec.decode(it) }?.tabs
        ?.filter { !it.isPrivate && ParsedUrl.parse(it.url)?.isWeb == true }
        ?.forEach { vm.newTab(it.url, private = false, select = false) }
}

private const val EVO_WEBSITE_URL = "https://evorez.in"
private const val EVO_PRIVACY_URL = "https://evorez.in/evo/privacy"
private const val EVO_TERMS_URL = "https://evorez.in/evo/terms"
private const val EVO_TELEGRAM_URL = "https://t.me/evorezlabs"

@Composable
internal fun AboutSettings(settings: BrowserSettings, update: Update) {
    val context = LocalContext.current
    val scope = app
    // External links (website, Telegram): HTTPS intent with a friendly
    // retry message on failure — About must never crash (EVO-17).
    fun openExternal(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
            .onFailure { scope.vm.message = UiMessage("Couldn't open that link. Check your connection and try again.") }
    }
    // The legal documents live on evorez.in: open them in a browser tab first,
    // with the system browser as fallback; failures degrade to the same message.
    fun openDocument(url: String) {
        val openedInApp = runCatching {
            scope.vm.load(url)
            scope.nav.home()
            true
        }.getOrDefault(false)
        if (!openedInApp) openExternal(url)
    }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)) {
        // Unified profile card (EVO-18 correction): the owner's portrait,
        // name and the app's dynamic version in one centered card. The
        // portrait asset is res/drawable-nodpi/owner_portrait.jpg.
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Evo.colors.surface)
                .border(1.dp, Evo.colors.separator, RoundedCornerShape(24.dp))
                .padding(vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(108.dp).border(1.dp, Evo.colors.accent, CircleShape)
                    .padding(4.dp).clip(CircleShape),
            ) {
                Image(
                    painterResource(R.drawable.owner_portrait),
                    contentDescription = "Portrait of Evorez",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "EVOREZ",
                style = Evo.type.title.copy(fontWeight = FontWeight.Bold),
                color = Evo.colors.text,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                style = Evo.type.caption,
                maxLines = 1,
                softWrap = false,
                color = Evo.colors.textMuted,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Evo.colors.surfaceRaised)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        // Outside the card, centered: Telegram (left) and Website (right).
        Row(
            Modifier.align(Alignment.CenterHorizontally),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AboutRoundButton(Glyphs.Send, "Telegram") { openExternal(EVO_TELEGRAM_URL) }
            AboutRoundButton(Glyphs.Globe, "Website") { openExternal(EVO_WEBSITE_URL) }
        }
        Spacer(Modifier.height(24.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Evo.colors.surface)
                .border(1.dp, Evo.colors.separator, RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EvoIcon(Glyphs.Lightbulb, null, tint = Evo.colors.accent, size = 20.dp)
            Text("Any new ideas?", style = Evo.type.body, color = Evo.colors.text, modifier = Modifier.weight(1f).padding(start = 8.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50))
                    .border(1.dp, Evo.colors.accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = "Message EVOREZ on Telegram") { openExternal(EVO_TELEGRAM_URL) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("DM me", style = Evo.type.label, color = Evo.colors.accent, softWrap = false)
            }
        }
        Spacer(Modifier.height(24.dp))
        // Legal documents (EVO-17): expandable cards with a short summary and a
        // button to the full document on evorez.in. No legal text is invented
        // here beyond these summaries; the documents themselves are canonical.
        LegalCard(
            title = "Privacy policy",
            glyph = Glyphs.ShieldCheck,
            summary = "EVO has no accounts, analytics or advertising SDKs. Your history, bookmarks, tabs and settings stay on this device, and EVOREZ cannot see or recover them. Private tabs keep no history, cookies or site data after they close.",
            onOpenDocument = { openDocument(EVO_PRIVACY_URL) },
        )
        Spacer(Modifier.height(12.dp))
        LegalCard(
            title = "Terms of use",
            glyph = Glyphs.Reader,
            summary = "EVO is provided as-is, without warranty of any kind. Websites and their content belong to their respective owners, and you are responsible for how you use EVO. Evo Wallet keys stay encrypted on this device and every signature needs your approval; EVOREZ is not a party to any transaction and cannot reverse one.",
            onOpenDocument = { openDocument(EVO_TERMS_URL) },
        )
    }
}

@Composable
private fun AboutRoundButton(glyph: Glyph, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).clip(CircleShape).background(Evo.colors.surface)
            .border(1.dp, Evo.colors.separator, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        EvoIcon(glyph, null, tint = Evo.colors.text, size = 24.dp)
    }
}

/** A legal document row that unfolds to its summary and the full-document button. */
@Composable
private fun LegalCard(title: String, glyph: Glyph, summary: String, onOpenDocument: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (open) 180f else 0f, spring(stiffness = 300f), label = "legalChevron")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Evo.colors.surface)
            .border(1.dp, Evo.colors.separator, RoundedCornerShape(20.dp))
            .animateContentSize(),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = if (open) "Collapse $title" else "Expand $title") { open = !open }
                .semantics { heading() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EvoIcon(glyph, null, tint = Evo.colors.accent, size = 20.dp)
            Spacer(Modifier.width(10.dp))
            Text(title, style = Evo.type.body, color = Evo.colors.text, modifier = Modifier.weight(1f))
            EvoIcon(
                Glyphs.Down, null, tint = Evo.colors.textMuted.copy(alpha = 0.55f), size = 18.dp,
                modifier = Modifier.graphicsLayer(rotationZ = rotation),
            )
        }
        if (open) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                Text(summary, style = Evo.type.body, color = Evo.colors.textMuted)
                Spacer(Modifier.height(12.dp))
                EvoButton("Open full document", onOpenDocument, Modifier.fillMaxWidth(), glyph = Glyphs.Globe)
            }
        }
    }
}
