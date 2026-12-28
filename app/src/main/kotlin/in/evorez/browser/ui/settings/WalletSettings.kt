package `in`.evorez.browser.ui.settings

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.biometrics.BiometricPrompt
import javax.crypto.Cipher
import android.os.Build
import android.os.CancellationSignal
import android.view.WindowManager
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.material3.Text
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.core.graphics.set
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.CARD_MARGIN
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.cell
import `in`.evorez.browser.model.hostOf
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.launch
import `in`.evorez.browser.wallet.Evm
import `in`.evorez.browser.wallet.EvmChain
import `in`.evorez.browser.wallet.FeeQuote
import `in`.evorez.browser.wallet.NftContract
import `in`.evorez.browser.wallet.Hex
import `in`.evorez.browser.wallet.TokenAsset
import `in`.evorez.browser.wallet.TokenPrice
import `in`.evorez.browser.wallet.WalletAccount
import `in`.evorez.browser.wallet.explorerAddressUrl
import `in`.evorez.browser.wallet.explorerTxUrl
import `in`.evorez.browser.wallet.erc20TransferData
import `in`.evorez.browser.wallet.formatUnits

private data class WalletApp(val name: String, val packageName: String, val site: String)

private val WALLETS = listOf(
    WalletApp("MetaMask", "io.metamask", "https://metamask.io/download/"),
    WalletApp("Trust Wallet", "com.wallet.crypto.trustapp", "https://trustwallet.com/download"),
    WalletApp("Coinbase Wallet", "com.coinbase.wallet", "https://www.coinbase.com/wallet"),
    WalletApp("Rainbow", "me.rainbow", "https://rainbow.me"),
    WalletApp("Phantom", "app.phantom", "https://phantom.app"),
)

private val DAPP_SHORTCUTS = listOf(
    "OpenSea" to "https://opensea.io",
    "Uniswap" to "https://app.uniswap.org",
    "Aave" to "https://app.aave.com",
)

/** Blocks screenshots/recording while [active] (secret entry/display screens). */
@Composable
internal fun SecureScreenEffect(active: Boolean) {
    val context = LocalContext.current
    DisposableEffect(active) {
        val window = (context as? Activity)?.window
        if (active) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (active) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

/**
 * Two ways to use web3 in EVO:
 *  - the built-in EVO Wallet (below), which works inside EVO's own pages the way
 *    Brave Wallet and the MetaMask extension do — the key is encrypted on this
 *    device and every signature needs the user's approval in a sheet;
 *  - external wallet apps such as MetaMask, opened through their own browser.
 */
@Composable
internal fun WalletSettings() {
    val context = LocalContext.current
    val vm = app.vm
    val nav = app.nav
    val wallet = vm.wallet
    if (wallet == null) {
        // Fail closed: this profile has no wallet (private tab, or a named
        // profile on an engine without profile stores). Never show — or
        // operate — another profile's wallet here.
        Note(vm.walletUnavailableMessage() ?: "No wallet is available for this profile.")
        return
    }
    var dapp by remember { mutableStateOf("") }
    var importText by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    var walletSubPage by remember { mutableStateOf<String?>(null) }
    var secretOnScreen by remember { mutableStateOf(false) }

    fun openUrl(url: String, fail: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
            .onFailure { vm.message = UiMessage(fail) }
    }

    /** The documented way into MetaMask's own browser (link.metamask.io/dapp/{url}). */
    fun openInMetaMask(raw: String) {
        val target = raw.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        if (target.isNotEmpty()) {
            openUrl("https://link.metamask.io/dapp/" + Uri.encode(target, "/"), "Could not open MetaMask")
        }
    }

    val created by wallet.created.collectAsStateWithLifecycle()
    val unlocked by wallet.unlocked.collectAsStateWithLifecycle()
    val address by wallet.address.collectAsStateWithLifecycle()
    val chain by wallet.chain.collectAsStateWithLifecycle()
    val hosts by wallet.approvedHosts.collectAsStateWithLifecycle()
    val biometricGate by wallet.biometricGate.collectAsStateWithLifecycle()
    val autoLockMinutes by wallet.autoLockMinutes.collectAsStateWithLifecycle()
    val devMode by wallet.devMode.collectAsStateWithLifecycle()
    val allowRawSign by wallet.allowRawSign.collectAsStateWithLifecycle()
    val authBound by wallet.authBound.collectAsStateWithLifecycle()
    val vaultBroken by wallet.vaultBroken.collectAsStateWithLifecycle()
    val chainHealth by wallet.chainHealth.collectAsStateWithLifecycle()
    var biometricFailed by remember { mutableStateOf(false) }
    var confirmBrokenRemove by remember { mutableStateOf(false) }
    var recoveryText by remember { mutableStateOf("") }
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val currentPage = tabs.selected?.url?.takeIf { it.startsWith("http") }

    fun openWallet(walletApp: WalletApp) {
        val launch = context.packageManager.getLaunchIntentForPackage(walletApp.packageName)
        if (launch != null) {
            runCatching { context.startActivity(launch) }
                .onFailure { vm.message = UiMessage("Could not open ${walletApp.name}") }
        } else {
            openUrl(walletApp.site, "Could not open ${walletApp.name}'s download page")
        }
    }

    when (walletSubPage) {
        "networks" -> {
            NetworkManagerSection(onBack = { walletSubPage = null })
            return
        }
        "receive" -> {
            ReceiveSection(onBack = { walletSubPage = null })
            return
        }
        "activity" -> {
            ActivitySection(onBack = { walletSubPage = null })
            return
        }
        "send" -> {
            SendSection(onBack = { walletSubPage = null })
            return
        }
        "tokens" -> {
            TokensSection(onBack = { walletSubPage = null })
            return
        }
    }

    // Recovery phrases and typed private keys must never reach screenshots,
    // screen recordings or the recents thumbnail.
    SecureScreenEffect(recovery != null || importText.isNotBlank() || recoveryText.isNotBlank() || secretOnScreen)

    SectionHeader("EVO Wallet")
    if (!created) {
        Note(
            "Built-in web3 wallet, like Brave's. The key is encrypted on this device and " +
                "never leaves it; sites can only ask, and you approve every signature and transaction.",
        )
        val phrase = recovery
        if (phrase != null) {
            EvoTextField(phrase, {}, "Recovery phrase", Modifier.cell(), singleLine = false, plain = true)
            Note(
                "Write these 12 words down in order, somewhere offline. Anyone who has them " +
                    "has your wallet and its funds — EVO cannot recover them for you.",
            )
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                EvoButton(
                    "I've saved it — create wallet",
                    {
                        wallet.createFromMnemonic(phrase).fold(
                            onSuccess = {
                                recovery = null
                                vm.message = UiMessage("EVO Wallet created")
                            },
                            onFailure = { vm.message = UiMessage(it.message ?: "Could not create the wallet") },
                        )
                    },
                    Modifier.weight(1f),
                    emphasis = ButtonEmphasis.PRIMARY,
                )
            }
        } else {
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                EvoButton(
                    "Create new wallet",
                    { recovery = wallet.newMnemonic() },
                    Modifier.weight(1f),
                    emphasis = ButtonEmphasis.PRIMARY,
                )
            }
        }
        EvoTextField(
            importText, { importText = it },
            "Recovery phrase (12/24 words) or private key (0x\u2026)",
            Modifier.cell(), singleLine = false, plain = true,
        )
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton(
                "Import wallet",
                {
                    wallet.importSecret(importText).fold(
                        onSuccess = {
                            importText = ""
                            vm.message = UiMessage("Wallet imported")
                        },
                        onFailure = { vm.message = UiMessage(it.message ?: "Could not import that wallet") },
                    )
                },
                Modifier.weight(1f),
                enabled = importText.isNotBlank(),
            )
        }
        Note("After creating or importing, reload any web3 page — sites find the wallet when they load.")
    } else if (!unlocked) {
        ListRow(
            "EVO Wallet is locked",
            subtitle = address ?: "",
            glyph = Glyphs.Lock,
            value = "Unlock",
            onClick = {
                when {
                    authBound -> {
                        // Per-use key: only a prompt-authorized cipher can decrypt.
                        val cipher = wallet.newVaultDecryptCipher()
                        if (cipher == null) {
                            vm.message = UiMessage("Could not prepare unlock")
                        } else {
                            promptBiometricCrypto(
                                context,
                                cipher,
                                onSuccess = {
                                    if (!wallet.unlockWithCipher(cipher)) {
                                        vm.message = UiMessage("Could not unlock the wallet")
                                    }
                                },
                                onError = { message -> vm.message = UiMessage(message) },
                            )
                        }
                    }
                    biometricGate && !biometricFailed &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                        promptBiometricUnlock(
                            context,
                            onSuccess = {
                                if (!wallet.unlock()) {
                                    vm.message = UiMessage("Could not unlock the wallet")
                                }
                            },
                            onError = { message ->
                                biometricFailed = true
                                vm.message = UiMessage(message)
                            },
                        )
                    }
                    !wallet.unlock() -> vm.message = UiMessage("Could not unlock the wallet")
                }
            },
        )
        if (biometricGate && biometricFailed && !authBound) {
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                EvoButton(
                    "Unlock without biometrics",
                    {
                        if (!wallet.unlock()) {
                            vm.message = UiMessage("Could not unlock the wallet")
                        }
                    },
                    Modifier.weight(1f),
                )
            }
        }
        if (vaultBroken) {
            Note(
                "This wallet's protection was reset (for example, your biometrics " +
                    "changed) and its encrypted data can't be read yet. Nothing has " +
                    "been deleted. Enter your recovery phrase: EVO verifies it " +
                    "derives this wallet's address BEFORE replacing anything, and " +
                    "keeps a backup copy until the restore unlocks successfully.",
            )
            EvoTextField(
                recoveryText, { recoveryText = it },
                "Recovery phrase (12/24 words)",
                Modifier.cell(), singleLine = false, plain = true,
            )
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                EvoButton(
                    "Verify & restore wallet",
                    {
                        wallet.recoverBrokenVault(recoveryText).fold(
                            onSuccess = {
                                recoveryText = ""
                                vm.message = UiMessage("Wallet restored")
                            },
                            onFailure = {
                                vm.message = UiMessage(
                                    it.message ?: "Could not restore the wallet",
                                )
                            },
                        )
                    },
                    Modifier.weight(1f),
                    enabled = recoveryText.isNotBlank(),
                )
            }
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                EvoButton(
                    if (confirmBrokenRemove) {
                        "Tap again to remove encrypted wallet"
                    } else {
                        "Remove encrypted wallet"
                    },
                    {
                        if (confirmBrokenRemove) {
                            wallet.removeWallet()
                            confirmBrokenRemove = false
                            vm.message = UiMessage(
                                "Encrypted wallet removed \u2014 import your recovery phrase to restore it",
                            )
                        } else {
                            confirmBrokenRemove = true
                        }
                    },
                    Modifier.weight(1f),
                    emphasis = ButtonEmphasis.DANGER,
                    glyph = Glyphs.Trash,
                )
            }
        }
    } else {
        BalanceSection(
            onReceive = { walletSubPage = "receive" },
            onActivity = { walletSubPage = "activity" },
            onSend = { walletSubPage = "send" },
            onTokens = { walletSubPage = "tokens" },
        )
        ListRow(
            "Wallet address",
            subtitle = address ?: "",
            glyph = Glyphs.Wallet,
            value = "Copy",
            onClick = {
                address?.let { context.copyText("EVO Wallet address", it, sensitive = true) }
                vm.message = UiMessage("Address copied")
            },
        )
        ListRow(
            chain.name,
            subtitle = "Network · chain ${chain.chainId}",
            glyph = Glyphs.Globe,
            value = chain.symbol,
            opensPage = true,
            onClick = { walletSubPage = "networks" },
        )
        if (devMode) {
            val health = chainHealth[chain.chainId]
            SectionHeader("Developer")
            Note(
                "Release blocker: the signing cryptography is unaudited custom " +
                    "code. Production release is blocked pending independent " +
                    "security review \u2014 development builds only.",
            )
            ListRow(
                "Chain ID",
                subtitle = "${chain.name} \u00B7 ${chain.hexChainId()}",
                glyph = Glyphs.Server,
                value = chain.chainId.toString(),
            )
            ListRow(
                "Active RPC",
                subtitle = hostOf(chain.rpcUrl) ?: chain.rpcUrl,
                glyph = Glyphs.Gauge,
                value = "+${chain.rpcUrls.size} fallback",
            )
            ListRow(
                "RPC health",
                subtitle = when {
                    health == null -> "Not checked yet"
                    health.ok -> "Block ${health.block} \u00B7 ${health.latencyMs} ms"
                    else -> "Unreachable"
                },
                glyph = Glyphs.Gauge,
                value = "Probe",
                onClick = { wallet.probeChain(chain.chainId) },
            )
            ListRow(
                "Sepolia faucet",
                subtitle = if (chain.chainId == 11155111L) {
                    "Get free test ETH for Sepolia"
                } else {
                    "Switch to Sepolia to use the faucet"
                },
                glyph = Glyphs.Download,
                value = if (chain.chainId == 11155111L) "Open" else null,
                enabled = chain.chainId == 11155111L,
                onClick = {
                    vm.load("https://cloud.google.com/application/web3/faucet/ethereum/sepolia")
                    nav.home()
                },
            )
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                EvoButton(
                    "Copy diagnostics",
                    {
                        context.copyText(
                            "EVO Wallet diagnostics",
                            wallet.diagnosticsJson(),
                            sensitive = true,
                        )
                        vm.message = UiMessage("Diagnostics copied — no keys or signatures included")
                    },
                    Modifier.weight(1f),
                    glyph = Glyphs.Copy,
                )
            }
        }
        AccountsSection(onSecretVisible = { secretOnScreen = it })
        fun strongProtectionResult(result: Result<Unit>, enabled: Boolean) {
            result.fold(
                onSuccess = {
                    vm.message = UiMessage(
                        if (enabled) "Strong protection on" else "Strong protection off",
                    )
                },
                onFailure = {
                    vm.message = UiMessage(it.message ?: "Could not change strong protection")
                },
            )
        }

        fun setStrongProtection(enabled: Boolean) {
            // Per-use auth-bound keys need a prompt-authorized Cipher: the
            // system prompt with a CryptoObject authorizes exactly the one
            // vault operation that follows it.
            if (enabled) {
                if (!wallet.strongBiometricAvailable()) {
                    vm.message = UiMessage(
                        "Strong protection needs an enrolled strong biometric " +
                            "(fingerprint or face) on this device",
                    )
                    return
                }
                val prepared = wallet.prepareStrongProtectionCipher()
                if (prepared == null) {
                    vm.message = UiMessage(
                        "Could not prepare strong protection \u2014 set a device lock screen first",
                    )
                    return
                }
                promptBiometricCrypto(
                    context,
                    prepared.first,
                    onSuccess = {
                        strongProtectionResult(
                            wallet.enableAuthBoundProtection(prepared.first, prepared.second),
                            enabled = true,
                        )
                    },
                    onError = { message -> vm.message = UiMessage(message) },
                )
            } else {
                val cipher = wallet.newVaultDecryptCipher()
                if (cipher == null) {
                    vm.message = UiMessage("Could not prepare strong protection change")
                    return
                }
                promptBiometricCrypto(
                    context,
                    cipher,
                    onSuccess = {
                        strongProtectionResult(
                            wallet.disableAuthBoundProtection(cipher),
                            enabled = false,
                        )
                    },
                    onError = { message -> vm.message = UiMessage(message) },
                )
            }
        }

        SectionHeader("Security")
        ListRow(
            "Auto-lock wallet",
            subtitle = when (autoLockMinutes) {
                0 -> "Never \u2014 lock manually with the button below"
                1 -> "Lock after 1 minute without wallet activity"
                else -> "Lock after $autoLockMinutes minutes without wallet activity"
            },
            glyph = Glyphs.Clock,
            value = "Change",
            onClick = {
                val options = listOf(0, 1, 5, 15)
                val next = options[(options.indexOf(autoLockMinutes) + 1) % options.size]
                wallet.setAutoLockMinutes(next)
                vm.message = UiMessage(
                    if (next == 0) "Auto-lock off" else "Auto-lock after $next minute(s)",
                )
            },
        )
        ListRow(
            "Biometric unlock",
            subtitle = "Fingerprint or face before the wallet unlocks",
            glyph = Glyphs.Fingerprint,
            trailing = {
                EvoSwitch(
                    biometricGate,
                    { wallet.setBiometricGate(it) },
                    label = "Biometric unlock",
                )
            },
            onClick = { wallet.setBiometricGate(!biometricGate) },
        )
        ListRow(
            "Strong key protection",
            subtitle = if (authBound) {
                "On \u2014 unlock needs your strong biometric every time; changing biometric enrollment destroys the protection key"
            } else {
                "Require your strong biometric for every unlock (Android 11+)"
            },
            glyph = Glyphs.ShieldCheck,
            trailing = {
                EvoSwitch(
                    authBound,
                    { enabled -> setStrongProtection(enabled) },
                    label = "Strong key protection",
                )
            },
            onClick = { setStrongProtection(!authBound) },
        )
        ListRow(
            "Raw hash signing (eth_sign)",
            subtitle = "Off by default. A raw signature can be reused to impersonate you — enable only for sites you fully trust.",
            glyph = Glyphs.Warning,
            trailing = {
                EvoSwitch(
                    allowRawSign,
                    { wallet.setAllowRawSign(it) },
                    label = "Raw hash signing",
                )
            },
            onClick = { wallet.setAllowRawSign(!allowRawSign) },
        )
        ListRow(
            "Developer mode",
            subtitle = "Chain ID, RPC health, faucets and copyable diagnostics",
            glyph = Glyphs.Gauge,
            trailing = {
                EvoSwitch(
                    devMode,
                    { wallet.setDevMode(it) },
                    label = "Developer mode",
                )
            },
            onClick = { wallet.setDevMode(!devMode) },
        )
        Note(
            "Auto-lock and biometric unlock guard the wallet UI. The key " +
                "itself stays encrypted by Android Keystore at all times, and " +
                "no secret is ever sent off this device.",
        )
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton(
                "Lock wallet",
                { wallet.lock() },
                Modifier.weight(1f),
                glyph = Glyphs.Lock,
            )
        }
        if (hosts.isNotEmpty()) {
            SectionHeader("Connected sites")
            hosts.sorted().forEach { host ->
                ListRow(
                    host,
                    subtitle = "Can see your address; each action still needs approval",
                    glyph = Glyphs.ShieldCheck,
                    value = "Disconnect",
                    onClick = { wallet.disconnect(host) },
                )
            }
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                EvoButton(
                    "Disconnect all sites",
                    { wallet.disconnectAll() },
                    Modifier.weight(1f),
                )
            }
        }
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton(
                if (confirmRemove) "Tap again to remove wallet forever" else "Remove wallet",
                {
                    if (confirmRemove) {
                        wallet.removeWallet()
                        confirmRemove = false
                        vm.message = UiMessage("Wallet removed from this device")
                    } else {
                        confirmRemove = true
                    }
                },
                Modifier.weight(1f),
                emphasis = if (confirmRemove) ButtonEmphasis.DANGER else ButtonEmphasis.TONAL,
                glyph = Glyphs.Trash,
            )
        }
        Note("Removing the wallet deletes the key from this device. Without your recovery phrase or private key, the funds are gone.")
    }

    SectionHeader("External wallets")
    WALLETS.forEach { walletApp ->
        val installed = remember(walletApp.packageName) {
            context.packageManager.getLaunchIntentForPackage(walletApp.packageName) != null
        }
        ListRow(
            walletApp.name,
            subtitle = if (installed) "Installed on this device" else "Not installed",
            glyph = Glyphs.Wallet,
            value = if (installed) "Open" else "Get",
            onClick = { openWallet(walletApp) },
        )
    }

    SectionHeader("MetaMask dApp browser")
    ListRow(
        "Open this page in MetaMask",
        subtitle = currentPage ?: "No web page is open",
        glyph = Glyphs.Wallet,
        value = if (currentPage != null) "Open" else null,
        enabled = currentPage != null,
        onClick = { currentPage?.let(::openInMetaMask) },
    )
    EvoTextField(dapp, { dapp = it }, "Site address, e.g. app.uniswap.org", Modifier.cell())
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton("Open in MetaMask", { openInMetaMask(dapp) }, Modifier.weight(1f), enabled = dapp.isNotBlank())
    }
    Note("Prefer MetaMask itself? This opens the site inside MetaMask's browser. EVO Wallet above works inside EVO's pages instead, and is what \u201cConnect Wallet\u201d buttons here will find.")

    SectionHeader("Web3 shortcuts")
    DAPP_SHORTCUTS.forEach { (name, url) ->
        ListRow(name, subtitle = url, glyph = Glyphs.Globe, onClick = {
            vm.load(url)
            nav.home()
        })
    }
}

/**
 * The Network Manager: every built-in and custom chain, searchable, with
 * favourites, a testnet toggle, live RPC health (block height + latency) and
 * add/edit/remove for custom networks. Switching is refused while a wallet
 * request awaits approval (see WalletManager.switchChainFromSettings).
 */
@Composable
private fun NetworkManagerSection(onBack: () -> Unit) {
    val vm = app.vm
    val wallet = vm.wallet ?: return
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<EvmChain?>(null) }
    var adding by remember { mutableStateOf(false) }
    var confirmRemoveId by remember { mutableStateOf<Long?>(null) }
    var refreshTick by remember { mutableStateOf(0) }

    val current by wallet.chain.collectAsStateWithLifecycle()
    val favorites by wallet.favoriteChains.collectAsStateWithLifecycle()
    val showTestnets by wallet.showTestnets.collectAsStateWithLifecycle()
    val health by wallet.chainHealth.collectAsStateWithLifecycle()

    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton("Back to wallet", onBack, Modifier.weight(1f))
    }
    SectionHeader("Networks")
    Note(
        "Tap a network to switch. While a site is waiting for your approval in " +
            "a wallet request, switching is refused so the network under that " +
            "request can never change silently.",
    )
    EvoTextField(query, { query = it }, "Search networks", Modifier.cell())
    ListRow(
        "Show testnets",
        subtitle = "Sepolia and other test networks for development",
        trailing = { EvoSwitch(showTestnets, { wallet.setShowTestnets(it) }, label = "Show testnets") },
        onClick = { wallet.setShowTestnets(!showTestnets) },
    )
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton(
            "Check RPC status",
            {
                wallet.probeAllChains()
                vm.message = UiMessage("Checking every network's RPC…")
            },
            Modifier.weight(1f),
        )
    }

    @Suppress("UNUSED_EXPRESSION")
    refreshTick
    val visible = wallet.allChains().filter { candidate ->
        (showTestnets || !candidate.testnet ||
            candidate.chainId == current.chainId || candidate.chainId in favorites) &&
            (query.isBlank() ||
                candidate.name.contains(query, ignoreCase = true) ||
                candidate.chainId.toString().contains(query) ||
                candidate.symbol.contains(query, ignoreCase = true))
    }.sortedWith(compareBy({ it.chainId !in favorites }, { it.chainId }))

    if (visible.isEmpty()) {
        Note("No networks match your search.")
    }
    visible.forEach { candidate ->
        val status = health[candidate.chainId]
        val statusText = when {
            status == null -> "RPC not checked"
            status.ok -> "Block ${status.block?.toString() ?: "?"} · ${status.latencyMs} ms"
            else -> "RPC unreachable"
        }
        ListRow(
            candidate.name + if (candidate.testnet) " (testnet)" else "",
            subtitle = "Chain ${candidate.chainId} · ${candidate.symbol} · " +
                "${hostOf(candidate.rpcUrl) ?: candidate.rpcUrl} · $statusText",
            glyph = Glyphs.Globe,
            value = if (candidate.chainId == current.chainId) "Current" else null,
            onClick = {
                if (candidate.chainId == current.chainId) {
                    vm.message = UiMessage("Already on ${candidate.name}")
                } else {
                    wallet.switchChainFromSettings(candidate.chainId).fold(
                        onSuccess = { vm.message = UiMessage("Switched to ${candidate.name}") },
                        onFailure = { vm.message = UiMessage(it.message ?: "Could not switch network") },
                    )
                }
            },
            trailing = {
                EvoIconButton(
                    if (candidate.chainId in favorites) Glyphs.StarFilled else Glyphs.Star,
                    if (candidate.chainId in favorites) {
                        "Remove ${candidate.name} from favourites"
                    } else {
                        "Add ${candidate.name} to favourites"
                    },
                    onClick = { wallet.toggleFavorite(candidate.chainId) },
                )
            },
        )
        if (wallet.isCustomChain(candidate.chainId)) {
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                EvoButton(
                    "Edit",
                    {
                        editing = candidate
                        adding = false
                    },
                    Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                EvoButton(
                    if (confirmRemoveId == candidate.chainId) "Tap again to remove" else "Remove",
                    {
                        if (confirmRemoveId == candidate.chainId) {
                            wallet.removeCustomChain(candidate.chainId).fold(
                                onSuccess = {
                                    confirmRemoveId = null
                                    refreshTick++
                                    vm.message = UiMessage("${candidate.name} removed")
                                },
                                onFailure = {
                                    vm.message = UiMessage(it.message ?: "Could not remove network")
                                },
                            )
                        } else {
                            confirmRemoveId = candidate.chainId
                        }
                    },
                    Modifier.weight(1f),
                    emphasis = if (confirmRemoveId == candidate.chainId) {
                        ButtonEmphasis.DANGER
                    } else {
                        ButtonEmphasis.TONAL
                    },
                    glyph = Glyphs.Trash,
                )
            }
        }
    }

    val formChain = editing
    if (adding || formChain != null) {
        NetworkForm(
            chain = formChain,
            onCancel = {
                adding = false
                editing = null
            },
            onSave = { chain ->
                wallet.upsertCustomChain(chain).fold(
                    onSuccess = {
                        adding = false
                        editing = null
                        refreshTick++
                        vm.message = UiMessage("Network saved")
                    },
                    onFailure = { vm.message = UiMessage(it.message ?: "Could not save network") },
                )
            },
        )
    } else {
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton(
                "Add custom network",
                {
                    adding = true
                    editing = null
                },
                Modifier.weight(1f),
                emphasis = ButtonEmphasis.PRIMARY,
            )
        }
    }
}

/** Add/edit form for a custom network. Chain ID is fixed while editing. */
@Composable
private fun NetworkForm(
    chain: EvmChain?,
    onCancel: () -> Unit,
    onSave: (EvmChain) -> Unit,
) {
    var name by remember(chain) { mutableStateOf(chain?.name ?: "") }
    var chainIdText by remember(chain) { mutableStateOf(chain?.chainId?.toString() ?: "") }
    var rpc by remember(chain) { mutableStateOf(chain?.rpcUrl ?: "") }
    var symbol by remember(chain) { mutableStateOf(chain?.symbol ?: "") }
    var explorer by remember(chain) { mutableStateOf(chain?.explorerUrl ?: "") }

    SectionHeader(if (chain == null) "New network" else "Edit network")
    EvoTextField(name, { name = it }, "Network name", Modifier.cell())
    EvoTextField(chainIdText, { chainIdText = it }, "Chain ID (decimal)", Modifier.cell())
    EvoTextField(rpc, { rpc = it }, "RPC URL (https://…)", Modifier.cell(), singleLine = false)
    EvoTextField(symbol, { symbol = it }, "Currency symbol (e.g. ETH)", Modifier.cell())
    EvoTextField(
        explorer, { explorer = it }, "Block explorer URL (optional)",
        Modifier.cell(), singleLine = false,
    )
    if (chain != null) {
        Note("The chain ID can't change while editing — add a new network instead.")
    }
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton("Cancel", onCancel, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        EvoButton(
            "Save network",
            {
                val chainId = chain?.chainId ?: chainIdText.trim().toLongOrNull() ?: -1L
                onSave(
                    EvmChain(
                        chainId = chainId,
                        name = name.trim(),
                        rpcUrl = rpc.trim(),
                        symbol = symbol.trim(),
                        explorerUrl = explorer.trim().takeIf { it.isNotEmpty() },
                        testnet = chain?.testnet ?: false,
                    ),
                )
            },
            Modifier.weight(1f),
            emphasis = ButtonEmphasis.PRIMARY,
            glyph = Glyphs.Check,
        )
    }
}

/**
 * Dashboard balance card: real native balance for the active chain + account,
 * an optional fiat estimate (free CoinGecko quote, cached), honest
 * loading/error states, and a persisted hide-balance toggle. Refresh,
 * Receive and Activity are the only actions — Send arrives with Phase 4,
 * Tokens with Phase 8; nothing here is a placeholder.
 */
@Composable
private fun BalanceSection(
    onReceive: () -> Unit,
    onActivity: () -> Unit,
    onSend: () -> Unit,
    onTokens: () -> Unit,
) {
    val vm = app.vm
    val wallet = vm.wallet ?: return
    val chain by wallet.chain.collectAsStateWithLifecycle()
    val address by wallet.address.collectAsStateWithLifecycle()
    val hide by wallet.hideBalance.collectAsStateWithLifecycle()
    var balanceWei by remember { mutableStateOf<BigInteger?>(null) }
    var price by remember { mutableStateOf<TokenPrice?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshTick by remember { mutableStateOf(0) }
    val currentAddress = address

    LaunchedEffect(chain.chainId, currentAddress, refreshTick) {
        if (currentAddress == null) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        balanceWei = wallet.nativeBalanceWei(chain.chainId, currentAddress)
        price = wallet.nativePrice(chain.chainId)
        loading = false
    }

    SectionHeader("Balance")
    val wei = balanceWei
    val quote = price
    val title = when {
        hide -> "Balance hidden"
        loading -> "Loading\u2026"
        wei == null -> "Couldn't load balance"
        else -> "${formatUnits(wei, 18)} ${chain.symbol}"
    }
    val subtitle = when {
        hide -> "Tap the lock to show your balance"
        loading -> "${chain.name} \u00B7 chain ${chain.chainId}"
        wei == null -> "Check your connection, then tap Refresh"
        quote == null -> "${chain.name} \u00B7 chain ${chain.chainId} \u00B7 price unavailable"
        else -> "\u2248 $${formatFiat(wei, quote.usd)} \u00B7 \u20B9${formatFiat(wei, quote.inr)} \u00B7 ${chain.name}"
    }
    GlassSurface(
        Modifier.padding(horizontal = CARD_MARGIN, vertical = 4.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = Evo.type.title,
                    color = Evo.colors.text,
                    modifier = Modifier.weight(1f),
                )
                EvoIconButton(
                    if (hide) Glyphs.LockOpen else Glyphs.Lock,
                    if (hide) "Show balance" else "Hide balance",
                    onClick = { wallet.setHideBalance(!hide) },
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = Evo.type.caption, color = Evo.colors.textMuted)
        }
    }
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton("Refresh", { refreshTick++ }, Modifier.weight(1f), glyph = Glyphs.Reload)
        Spacer(Modifier.width(12.dp))
        EvoButton("Receive", onReceive, Modifier.weight(1f), glyph = Glyphs.QrCode)
    }
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton(
            "Send", onSend, Modifier.weight(1f),
            emphasis = ButtonEmphasis.PRIMARY, glyph = Glyphs.Send,
        )
        Spacer(Modifier.width(12.dp))
        EvoButton("Activity", onActivity, Modifier.weight(1f), glyph = Glyphs.History)
    }
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton("Tokens & NFTs", onTokens, Modifier.weight(1f), glyph = Glyphs.Key)
    }
}

/** Fiat estimate for [wei] at [pricePerCoin]; display-only precision. */
private fun formatFiat(wei: BigInteger?, pricePerCoin: Double): String {
    if (wei == null) return "0.00"
    val amount = formatUnits(wei, 18, maxFraction = 18).toDoubleOrNull() ?: 0.0
    return String.format(Locale.US, "%,.2f", amount * pricePerCoin)
}

/** Receive screen: EIP-681 QR + full address + copy, with a wrong-network warning. */
@Composable
private fun ReceiveSection(onBack: () -> Unit) {
    val vm = app.vm
    val wallet = vm.wallet ?: return
    val context = LocalContext.current
    val chain by wallet.chain.collectAsStateWithLifecycle()
    val address by wallet.address.collectAsStateWithLifecycle()
    val currentAddress = address

    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton("Back to wallet", onBack, Modifier.weight(1f))
    }
    SectionHeader("Receive")
    if (currentAddress == null) {
        Note("No wallet address yet.")
        return
    }
    Note(
        "Send only ${chain.symbol} on ${chain.name} (chain ${chain.chainId}) to this address. " +
            "Sending other assets, or using a different network, can lose funds.",
    )
    Box(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        QrCodeImage("ethereum:$currentAddress")
    }
    EvoTextField(
        currentAddress, {}, "Wallet address", Modifier.cell(),
        singleLine = false, plain = true,
    )
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton(
            "Copy address",
            {
                context.copyText("EVO Wallet address", currentAddress, sensitive = true)
                vm.message = UiMessage("Address copied")
            },
            Modifier.weight(1f),
            glyph = Glyphs.Copy,
        )
    }
}

/** ZXing-encoded QR bitmap; falls back to text when encoding fails. */
@Composable
private fun QrCodeImage(data: String) {
    val bitmap = remember(data) { runCatching { qrBitmap(data, 640) }.getOrNull() }
    if (bitmap != null) {
        Image(
            bitmap.asImageBitmap(),
            contentDescription = "QR code for your wallet address",
            modifier = Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)),
        )
    } else {
        Note("QR code unavailable here — copy the address below instead.")
    }
}

private fun qrBitmap(data: String, size: Int): Bitmap {
    val matrix = QRCodeWriter().encode(data, BarcodeFormat.QR_CODE, size, size)
    val bitmap = createBitmap(size, size)
    for (x in 0 until size) {
        for (y in 0 until size) {
            bitmap.set(
                x, y,
                if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE,
            )
        }
    }
    return bitmap
}

/** Locally recorded broadcasts; tap opens the chain's block explorer. */
@Composable
private fun ActivitySection(onBack: () -> Unit) {
    val vm = app.vm
    val wallet = vm.wallet ?: return
    val nav = app.nav
    val history by wallet.txHistory.collectAsStateWithLifecycle()
    val chainById = remember { wallet.allChains().associateBy { it.chainId } }

    // Refresh pending broadcasts against their chain receipts (best effort).
    LaunchedEffect(history) {
        history.filter { it.status == "pending" }.forEach { record ->
            val status = wallet.txStatus(record.chainId, record.hash)
            if (status != "pending") {
                wallet.updateTxStatus(record.chainId, record.hash, status)
            }
        }
    }

    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton("Back to wallet", onBack, Modifier.weight(1f))
    }
    SectionHeader("Activity")
    Note(
        "Transactions recorded on this device. The block explorer is the source " +
            "of truth — tap a transaction to open it there.",
    )
    if (history.isEmpty()) {
        Note("No transactions yet. Anything EVO Wallet broadcasts will appear here.")
    }
    history.forEach { record ->
        val chain = chainById[record.chainId]
        val value = record.valueWei.toBigIntegerOrNull() ?: BigInteger.ZERO
        val whenText = remember(record.timestamp) {
            SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(record.timestamp))
        }
        ListRow(
            if (record.hash.length > 18) {
                record.hash.take(10) + "\u2026" + record.hash.takeLast(6)
            } else {
                record.hash
            },
            subtitle = if (record.tokenSymbol != null) {
                "${formatUnits(value, record.tokenDecimals)} ${record.tokenSymbol} \u00B7 " +
                    "$whenText \u00B7 ${record.status}"
            } else {
                "${formatUnits(value, 18)} ${chain?.symbol.orEmpty()} \u00B7 " +
                    "$whenText \u00B7 ${record.status}"
            },
            glyph = Glyphs.History,
            value = chain?.name,
            onClick = {
                val url = chain?.let { explorerTxUrl(it, record.hash) }
                if (url != null) {
                    vm.load(url)
                    nav.home()
                } else {
                    vm.message = UiMessage("No block explorer for this network")
                }
            },
        )
    }
}

private fun accountDisplayName(account: WalletAccount): String =
    account.label.ifBlank {
        if (account.watchOnly) "Watch account" else "Account ${account.index + 1}"
    }

private fun shortAddressText(address: String): String =
    if (address.length > 14) address.take(8) + "\u2026" + address.takeLast(6) else address

@Composable
private fun AccountAvatar(account: WalletAccount) {
    val color = remember(account.address) { avatarColor(account.address) }
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            accountDisplayName(account).first().uppercase(),
            style = Evo.type.body,
            color = Color.White,
        )
    }
}

private fun avatarColor(address: String): Color {
    val palette = listOf(
        Color(0xFF6D4BD8), Color(0xFF0E7C86), Color(0xFFB25B09),
        Color(0xFF1F7A43), Color(0xFFB23A48), Color(0xFF2563EB),
    )
    val seed = address.lowercase().removePrefix("0x").take(8).toIntOrNull(16) ?: 0
    return palette[kotlin.math.abs(seed) % palette.size]
}

/**
 * Accounts: switch (tap), rename, remove (non-primary), add derived or
 * watch-only, and the recovery-phrase backup with a word-check quiz.
 * Reporting secret screens via [onSecretVisible] so FLAG_SECURE covers them.
 */
@Composable
private fun AccountsSection(onSecretVisible: (Boolean) -> Unit) {
    val vm = app.vm
    val wallet = vm.wallet ?: return
    val accounts by wallet.accounts.collectAsStateWithLifecycle()
    val active by wallet.activeAccount.collectAsStateWithLifecycle()
    val canDerive by wallet.canDerive.collectAsStateWithLifecycle()
    var renameAddress by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var confirmRemoveAddress by remember { mutableStateOf<String?>(null) }
    var showWatchForm by remember { mutableStateOf(false) }
    var watchAddress by remember { mutableStateOf("") }
    var watchLabel by remember { mutableStateOf("") }
    var upgradeText by remember { mutableStateOf("") }
    var backupWords by remember { mutableStateOf<List<String>?>(null) }
    var quizWords by remember { mutableStateOf<List<String>?>(null) }
    var quizPositions by remember { mutableStateOf<List<Int>>(emptyList()) }
    var guesses by remember { mutableStateOf(List(3) { "" }) }
    var quizDone by remember { mutableStateOf(false) }

    DisposableEffect(upgradeText.isNotBlank(), backupWords != null, quizWords != null) {
        onSecretVisible(upgradeText.isNotBlank() || backupWords != null || quizWords != null)
        onDispose { onSecretVisible(false) }
    }

    SectionHeader("Accounts")
    if (accounts.isEmpty()) {
        Note("No accounts yet.")
    }
    accounts.forEach { account ->
        val isActive = active?.address.equals(account.address, ignoreCase = true)
        ListRow(
            accountDisplayName(account),
            subtitle = shortAddressText(account.address) +
                if (account.watchOnly) " \u00B7 watch-only (can't sign)" else "",
            leading = { AccountAvatar(account) },
            value = if (isActive) "Current" else null,
            onClick = {
                if (isActive) {
                    vm.message = UiMessage("Already viewing this account")
                } else {
                    wallet.switchAccount(account.address).fold(
                        onSuccess = {
                            vm.message = UiMessage("Switched to ${accountDisplayName(account)}")
                        },
                        onFailure = {
                            vm.message = UiMessage(it.message ?: "Could not switch account")
                        },
                    )
                }
            },
        )
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton(
                "Rename",
                {
                    renameAddress = account.address
                    renameText = account.label
                },
                Modifier.weight(1f),
                glyph = Glyphs.Edit,
            )
            if (account.watchOnly || account.index > 0) {
                Spacer(Modifier.width(12.dp))
                EvoButton(
                    if (confirmRemoveAddress == account.address) {
                        "Tap again to remove"
                    } else {
                        "Remove"
                    },
                    {
                        if (confirmRemoveAddress == account.address) {
                            wallet.removeAccount(account.address).fold(
                                onSuccess = {
                                    confirmRemoveAddress = null
                                    vm.message = UiMessage("Account removed")
                                },
                                onFailure = {
                                    vm.message = UiMessage(
                                        it.message ?: "Could not remove account",
                                    )
                                },
                            )
                        } else {
                            confirmRemoveAddress = account.address
                        }
                    },
                    Modifier.weight(1f),
                    emphasis = if (confirmRemoveAddress == account.address) {
                        ButtonEmphasis.DANGER
                    } else {
                        ButtonEmphasis.TONAL
                    },
                    glyph = Glyphs.Trash,
                )
            }
        }
        if (renameAddress == account.address) {
            EvoTextField(renameText, { renameText = it }, "Account name", Modifier.cell())
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                EvoButton(
                    "Save name",
                    {
                        wallet.renameAccount(account.address, renameText)
                        renameAddress = null
                        vm.message = UiMessage("Account renamed")
                    },
                    Modifier.weight(1f),
                    emphasis = ButtonEmphasis.PRIMARY,
                )
            }
        }
    }

    if (canDerive) {
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton(
                "Add account",
                {
                    wallet.addDerivedAccount().fold(
                        onSuccess = { vm.message = UiMessage("Account added") },
                        onFailure = {
                            vm.message = UiMessage(it.message ?: "Could not add account")
                        },
                    )
                },
                Modifier.weight(1f),
                emphasis = ButtonEmphasis.PRIMARY,
                glyph = Glyphs.Plus,
            )
        }
    } else {
        Note(
            "This wallet predates multiple accounts. Enter your recovery phrase " +
                "to enable extra accounts — it is verified on this device and " +
                "never leaves it.",
        )
        EvoTextField(
            upgradeText, { upgradeText = it }, "Recovery phrase (12/24 words)",
            Modifier.cell(), singleLine = false, plain = true,
        )
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton(
                "Enable multiple accounts",
                {
                    wallet.upgradeWithMnemonic(upgradeText).fold(
                        onSuccess = {
                            upgradeText = ""
                            vm.message = UiMessage("Multiple accounts enabled")
                        },
                        onFailure = {
                            vm.message = UiMessage(
                                it.message ?: "Could not enable multiple accounts",
                            )
                        },
                    )
                },
                Modifier.weight(1f),
                enabled = upgradeText.isNotBlank(),
            )
        }
    }

    if (showWatchForm) {
        EvoTextField(
            watchAddress, { watchAddress = it }, "Ethereum address to watch",
            Modifier.cell(), singleLine = false,
        )
        EvoTextField(watchLabel, { watchLabel = it }, "Label (optional)", Modifier.cell())
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton("Cancel", { showWatchForm = false }, Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            EvoButton(
                "Add watch-only",
                {
                    wallet.addWatchAccount(watchAddress, watchLabel).fold(
                        onSuccess = {
                            watchAddress = ""
                            watchLabel = ""
                            showWatchForm = false
                            vm.message = UiMessage("Watch-only account added")
                        },
                        onFailure = {
                            vm.message = UiMessage(
                                it.message ?: "Could not add watch-only account",
                            )
                        },
                    )
                },
                Modifier.weight(1f),
                emphasis = ButtonEmphasis.PRIMARY,
            )
        }
    } else {
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton(
                "Add watch-only account",
                { showWatchForm = true },
                Modifier.weight(1f),
            )
        }
    }

    if (canDerive) {
        val shownWords = backupWords
        val activeQuiz = quizWords
        if (shownWords != null) {
            EvoTextField(
                shownWords.joinToString(" "), {}, "Recovery phrase",
                Modifier.cell(), singleLine = false, plain = true,
            )
            Note(
                "Write these words in order, somewhere offline. Anyone who has " +
                    "them has this wallet — EVO cannot recover them for you.",
            )
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                EvoButton(
                    "I've saved it \u2014 verify",
                    {
                        quizWords = shownWords
                        quizPositions = shownWords.indices.shuffled().take(3).sorted()
                        guesses = List(3) { "" }
                        quizDone = false
                        backupWords = null
                    },
                    Modifier.weight(1f),
                    emphasis = ButtonEmphasis.PRIMARY,
                )
            }
        } else if (activeQuiz != null) {
            if (quizDone) {
                Note("Verified \u2014 that matches your recovery phrase. Keep it offline and secret.")
                Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                    EvoButton(
                        "Done",
                        {
                            quizWords = null
                            quizDone = false
                        },
                        Modifier.weight(1f),
                    )
                }
            } else {
                Note("Confirm your backup: type the requested words.")
                quizPositions.forEachIndexed { guessIndex, position ->
                    EvoTextField(
                        guesses[guessIndex],
                        { value ->
                            guesses = guesses.toMutableList().also { it[guessIndex] = value }
                        },
                        "Word #${position + 1}",
                        Modifier.cell(),
                    )
                }
                Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                    EvoButton(
                        "Verify words",
                        {
                            val ok = quizPositions.indices.all { i ->
                                guesses[i].trim().lowercase() == activeQuiz[quizPositions[i]]
                            }
                            if (ok) {
                                quizDone = true
                                vm.message = UiMessage("Backup verified")
                            } else {
                                vm.message = UiMessage(
                                    "That doesn't match your phrase \u2014 check the words and try again",
                                )
                            }
                        },
                        Modifier.weight(1f),
                        emphasis = ButtonEmphasis.PRIMARY,
                    )
                }
            }
        } else {
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                EvoButton(
                    "Back up recovery phrase",
                    {
                        val phrase = wallet.recoveryPhrase()
                        if (phrase == null) {
                            vm.message = UiMessage("Unlock the wallet first")
                        } else {
                            backupWords = phrase.split(" ").filter { it.isNotEmpty() }
                        }
                    },
                    Modifier.weight(1f),
                    glyph = Glyphs.Key,
                )
            }
        }
    }
}

/** Parses a decimal amount into base units, or null when malformed. */
private fun parseTokenAmount(text: String, decimals: Int): BigInteger? {
    val trimmed = text.trim().replace(",", "")
    if (trimmed.isEmpty()) return null
    val parts = trimmed.split(".")
    if (parts.size > 2) return null
    val whole = parts[0].ifEmpty { "0" }
    val fraction = if (parts.size == 2) parts[1] else ""
    if (!whole.all { it.isDigit() } || !fraction.all { it.isDigit() }) return null
    if (fraction.length > decimals) return null
    val wholePart = whole.toBigIntegerOrNull() ?: return null
    val fractionPart = if (fraction.isEmpty()) {
        BigInteger.ZERO
    } else {
        BigInteger(fraction.padEnd(decimals, '0'))
    }
    return wholePart.multiply(BigInteger.TEN.pow(decimals)).add(fractionPart)
}

/** Null when [address] is usable; otherwise a plain-language problem. */
private fun recipientError(address: String): String? {
    val trimmed = address.trim()
    if (!Evm.isAddress(trimmed)) return "Enter a valid address (0x followed by 40 hex characters)"
    val checksummed = Evm.checksum(Hex.decode(trimmed))
    val mixedCase = trimmed.any { it.isUpperCase() } && trimmed.any { it.isLowerCase() }
    if (mixedCase && checksummed != trimmed) {
        return "Address checksum doesn't match — one character was probably mistyped"
    }
    return null
}

/** Extracts an address from scanned text (plain address or EIP-681 URI). */
private fun parseScannedQr(raw: String): String? {
    val trimmed = raw.trim()
    val candidate = Regex("^ethereum:([^@?\\s]+)", RegexOption.IGNORE_CASE)
        .find(trimmed)?.groupValues?.get(1) ?: trimmed
    return candidate.takeIf { Evm.isAddress(it) }
}

/**
 * Send screen: native coin or ERC-20, QR scan, amount + Max, fee quote with
 * Slow/Standard/Fast levels (EIP-1559) or legacy price, and an explicit
 * Review -> Confirm step. Nothing is signed until Confirm is tapped.
 */
@Composable
private fun SendSection(onBack: () -> Unit) {
    val vm = app.vm
    val wallet = vm.wallet ?: return
    val scope = rememberCoroutineScope()
    val chain by wallet.chain.collectAsStateWithLifecycle()
    val address by wallet.address.collectAsStateWithLifecycle()
    val active by wallet.activeAccount.collectAsStateWithLifecycle()
    val allTokens by wallet.tokens.collectAsStateWithLifecycle()

    var scanning by remember { mutableStateOf(false) }
    var selectedTokenAddress by remember { mutableStateOf<String?>(null) }
    var recipient by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var feeLevel by remember { mutableStateOf(1) }
    var quote by remember { mutableStateOf<FeeQuote?>(null) }
    var quotedFor by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var nativeBalance by remember { mutableStateOf<BigInteger?>(null) }
    var tokenBalances by remember { mutableStateOf<Map<String, BigInteger>>(emptyMap()) }

    val fromAddress = address
    val chainTokens = allTokens.filter {
        it.chainId == chain.chainId && !it.hidden && !it.spam
    }
    val selectedToken = chainTokens.firstOrNull {
        it.address.equals(selectedTokenAddress, ignoreCase = true)
    }
    val decimals = selectedToken?.decimals ?: 18
    val symbol = selectedToken?.symbol ?: chain.symbol

    LaunchedEffect(chain.chainId, fromAddress) {
        if (fromAddress == null) return@LaunchedEffect
        nativeBalance = wallet.nativeBalanceWei(chain.chainId, fromAddress)
        val owner = fromAddress
        val balances = mutableMapOf<String, BigInteger>()
        chainTokens.forEach { token ->
            wallet.tokenBalance(chain.chainId, token.address, owner)
                ?.let { balances[token.address] = it }
        }
        tokenBalances = balances
    }

    if (scanning) {
        QrScannerView(
            onResult = { text ->
                scanning = false
                val parsed = parseScannedQr(text)
                if (parsed != null) {
                    recipient = parsed
                    vm.message = UiMessage("Address scanned — check it before reviewing")
                } else {
                    vm.message = UiMessage("That QR code isn't a wallet address")
                }
            },
            onClose = { scanning = false },
        )
        return
    }

    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton("Back to wallet", onBack, Modifier.weight(1f))
    }
    SectionHeader("Send")
    if (active?.watchOnly == true) {
        Note(
            "The active account is watch-only and can't send. Switch to a " +
                "wallet account in the Accounts section first.",
        )
        return
    }
    if (fromAddress == null) {
        Note("No wallet address yet.")
        return
    }
    Note(
        "Review every amount and fee first — EVO signs and broadcasts only " +
            "after you tap Confirm & send. Always check the network too.",
    )

    ListRow(
        chain.symbol,
        subtitle = "Native coin \u00B7 " + (nativeBalance?.let {
            "${formatUnits(it, 18)} available"
        } ?: "balance unknown"),
        glyph = Glyphs.Wallet,
        value = if (selectedToken == null) "Selected" else null,
        onClick = { selectedTokenAddress = null },
    )
    chainTokens.forEach { token ->
        ListRow(
            token.symbol,
            subtitle = token.name.ifBlank { shortAddressText(token.address) } + " \u00B7 " +
                (tokenBalances[token.address]?.let {
                    "${formatUnits(it, token.decimals)} available"
                } ?: "balance unknown"),
            glyph = Glyphs.Key,
            value = if (selectedTokenAddress.equals(token.address, ignoreCase = true)) {
                "Selected"
            } else {
                null
            },
            onClick = { selectedTokenAddress = token.address },
        )
    }

    EvoTextField(
        recipient, { recipient = it }, "Recipient address (0x\u2026)",
        Modifier.cell(), singleLine = false,
    )
    val recipientNow = recipient.trim()
    val recipientProblem = if (recipientNow.isEmpty()) {
        null
    } else {
        recipientError(recipientNow)
    }
    if (recipientProblem != null) Note(recipientProblem)
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton(
            "Scan QR code", { scanning = true }, Modifier.weight(1f),
            glyph = Glyphs.Camera,
        )
    }
    EvoTextField(amountText, { amountText = it }, "Amount ($symbol)", Modifier.cell())
    val amountBase = parseTokenAmount(amountText, decimals)
    if (amountText.isNotBlank() && amountBase == null) {
        Note("That amount isn't a valid number for $symbol")
    }
    val fingerprint = "${chain.chainId}|$selectedTokenAddress|$recipientNow|$amountText"
    val currentQuote = quote.takeIf { quotedFor == fingerprint }

    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton(
            "Max",
            {
                scope.launch {
                    busy = true
                    val available = if (selectedToken == null) {
                        val reserve = currentQuote?.maxFeeTotal(1) ?: BigInteger.ZERO
                        nativeBalance?.minus(reserve)
                            ?.takeIf { it.signum() > 0 } ?: BigInteger.ZERO
                    } else {
                        tokenBalances[selectedToken.address] ?: BigInteger.ZERO
                    }
                    amountText = formatUnits(available, decimals, maxFraction = decimals)
                    busy = false
                }
            },
            Modifier.weight(1f),
            enabled = !busy,
        )
    }
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton(
            if (busy) "Preparing\u2026" else "Review transaction",
            {
                scope.launch {
                    busy = true
                    val base = amountBase ?: BigInteger.ZERO
                    val valueWei = if (selectedToken == null) base else BigInteger.ZERO
                    val dataHex = if (selectedToken != null) {
                        erc20TransferData(recipientNow, base)
                    } else {
                        "0x"
                    }
                    val fresh = wallet.feeQuote(
                        chainId = chain.chainId,
                        from = fromAddress,
                        to = selectedToken?.address ?: recipientNow,
                        valueWei = valueWei,
                        dataHex = dataHex,
                    )
                    quote = fresh
                    quotedFor = fingerprint
                    busy = false
                    if (fresh == null) {
                        vm.message = UiMessage("Couldn't estimate gas for this transaction")
                    }
                }
            },
            Modifier.weight(1f),
            emphasis = ButtonEmphasis.PRIMARY,
            enabled = !busy && recipientProblem == null && recipientNow.isNotEmpty() &&
                amountBase != null && amountBase.signum() > 0,
        )
    }

    val preview = currentQuote
    val previewAmount = amountBase
    if (preview != null && previewAmount != null) {
        SectionHeader("Review")
        ListRow(
            "To",
            subtitle = recipientNow,
            glyph = Glyphs.Send,
        )
        ListRow(
            "Amount",
            subtitle = "${formatUnits(previewAmount, decimals)} $symbol",
            glyph = Glyphs.Wallet,
        )
        ListRow(
            "Network",
            subtitle = "${chain.name} \u00B7 chain ${chain.chainId}",
            glyph = Glyphs.Globe,
        )
        if (preview.baseFeePerGas != null) {
            Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
                listOf("Slow", "Standard", "Fast").forEachIndexed { level, label ->
                    EvoButton(
                        label,
                        { feeLevel = level },
                        Modifier.weight(1f),
                        emphasis = if (feeLevel == level) {
                            ButtonEmphasis.PRIMARY
                        } else {
                            ButtonEmphasis.TONAL
                        },
                    )
                    if (level < 2) Spacer(Modifier.width(12.dp))
                }
            }
        }
        val feeTotal = preview.maxFeeTotal(feeLevel)
        ListRow(
            "Network fee (max)",
            subtitle = "${formatUnits(feeTotal, 18)} ${chain.symbol} \u00B7 gas ${preview.gasLimit}",
            glyph = Glyphs.Gauge,
        )
        val balanceNow = nativeBalance
        val insufficientNative = selectedToken == null && balanceNow != null &&
            previewAmount.add(feeTotal) > balanceNow
        if (selectedToken == null) {
            ListRow(
                "Total (max)",
                subtitle = "${formatUnits(previewAmount.add(feeTotal), 18)} ${chain.symbol}",
                glyph = Glyphs.Info,
            )
            if (insufficientNative) {
                Note(
                    "This exceeds your ${chain.symbol} balance including the max " +
                        "network fee. Lower the amount or the fee level.",
                )
            }
        }
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton(
                "Cancel",
                {
                    quote = null
                    quotedFor = ""
                },
                Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            EvoButton(
                if (busy) "Sending\u2026" else "Confirm & send",
                {
                    scope.launch {
                        busy = true
                        val token = selectedToken
                        val result = if (token == null) {
                            wallet.sendPrepared(
                                chainId = chain.chainId,
                                to = recipientNow,
                                valueWei = previewAmount,
                                dataHex = "0x",
                                maxFeePerGas = if (preview.baseFeePerGas != null) {
                                    preview.maxFeeFor(feeLevel)
                                } else {
                                    null
                                },
                                maxPriorityFeePerGas = preview.maxPriorityFeePerGas,
                                legacyGasPrice = preview.legacyGasPrice,
                                gasLimit = preview.gasLimit,
                            )
                        } else {
                            wallet.sendToken(
                                chain.chainId, token, recipientNow, previewAmount,
                                preview, feeLevel,
                            )
                        }
                        busy = false
                        result.fold(
                            onSuccess = { hash ->
                                vm.message = UiMessage(
                                    "Transaction sent: ${hash.take(14)}\u2026",
                                )
                                quote = null
                                quotedFor = ""
                                onBack()
                            },
                            onFailure = {
                                vm.message = UiMessage(it.message ?: "Send failed")
                            },
                        )
                    }
                },
                Modifier.weight(1f),
                emphasis = ButtonEmphasis.PRIMARY,
                glyph = Glyphs.Check,
                enabled = !busy && insufficientNative != true,
            )
        }
    }
}

/**
 * Camera QR scanner (CameraX preview + analysis, ZXing decode on the
 * luminance plane). Requests the camera permission in-app; denial falls back
 * to the paste field on the Send screen.
 */
@Composable
private fun QrScannerView(onResult: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val owner = context as? ComponentActivity
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted = it }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(Manifest.permission.CAMERA)
    }
    if (owner == null) {
        Note("QR scanning isn't available here.")
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton("Back", onClose, Modifier.weight(1f))
        }
        return
    }
    if (!granted) {
        Note(
            "Camera permission is needed to scan a QR code. You can also " +
                "paste the recipient address instead.",
        )
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton("Back", onClose, Modifier.weight(1f))
        }
        return
    }
    val previewView = remember { PreviewView(context) }
    val delivered = remember { AtomicBoolean(false) }
    DisposableEffect(previewView, owner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(ContextCompat.getMainExecutor(context)) { image ->
                    try {
                        if (!delivered.get()) {
                            decodeQrImage(image)?.let { text ->
                                if (delivered.compareAndSet(false, true)) onResult(text)
                            }
                        }
                    } finally {
                        image.close()
                    }
                }
                provider.unbindAll()
                provider.bindToLifecycle(
                    owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis,
                )
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            runCatching {
                if (providerFuture.isDone) providerFuture.get().unbindAll()
            }
        }
    }
    Note("Point the camera at the recipient's QR code.")
    Box(Modifier.fillMaxWidth().height(420.dp)) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
        )
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = CARD_MARGIN, vertical = 8.dp),
        ) {
            EvoButton("Cancel", onClose, Modifier.weight(1f))
        }
    }
}

/** Decodes the first QR code in an analysis frame's luminance plane. */
private fun decodeQrImage(image: ImageProxy): String? {
    val plane = image.planes.firstOrNull() ?: return null
    val width = image.width
    val height = image.height
    val rowStride = plane.rowStride
    val packed = ByteArray(width * height)
    val copy = plane.buffer.duplicate()
    for (row in 0 until height) {
        copy.position(row * rowStride)
        copy.get(packed, row * width, width)
    }
    val source = PlanarYUVLuminanceSource(packed, width, height, 0, 0, width, height, false)
    val bitmap = BinaryBitmap(HybridBinarizer(source))
    val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))
    return runCatching { MultiFormatReader().decode(bitmap, hints).text }.getOrNull()
}

/** Platform biometric prompt gating the Unlock action (see wallet.biometricGate). */
private fun promptBiometricUnlock(
    context: Context,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        onSuccess()
        return
    }
    val executor = ContextCompat.getMainExecutor(context)
    val prompt = BiometricPrompt.Builder(context)
        .setTitle("Unlock EVO Wallet")
        .setSubtitle("Use your fingerprint or face")
        .setNegativeButton("Cancel", executor) { _, _ -> }
        .build()
    prompt.authenticate(
        CancellationSignal(),
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(
                result: BiometricPrompt.AuthenticationResult?,
            ) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                onError(errString?.toString() ?: "Biometric unlock failed")
            }
        },
    )
}

/**
 * BiometricPrompt with a CryptoObject: success authorizes exactly this Cipher
 * (per-use auth-bound keys). Strong biometric only — the authenticator set
 * must match the key's, or Android refuses to authorize the operation.
 */
private fun promptBiometricCrypto(
    context: Context,
    cipher: Cipher,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        onError("Strong protection needs Android 11 or newer on this device")
        return
    }
    val executor = ContextCompat.getMainExecutor(context)
    val builder = BiometricPrompt.Builder(context)
        .setTitle("Unlock EVO Wallet")
        .setSubtitle("Use your fingerprint or face")
        .setNegativeButton("Cancel", executor) { _, _ -> }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        builder.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG)
    }
    val prompt = builder.build()
    prompt.authenticate(
        BiometricPrompt.CryptoObject(cipher),
        CancellationSignal(),
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(
                result: BiometricPrompt.AuthenticationResult?,
            ) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                onError(errString?.toString() ?: "Biometric unlock failed")
            }
        },
    )
}

/** One ERC-20 row with expandable management actions. */
@Composable
private fun TokenAssetRow(
    token: TokenAsset,
    balance: BigInteger?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCopyAddress: () -> Unit,
    onExplorer: () -> Unit,
    onToggleHidden: () -> Unit,
    onToggleSpam: () -> Unit,
    onRemove: () -> Unit,
) {
    val title = token.name.ifBlank { token.symbol }
    ListRow(
        title,
        subtitle = if (token.symbol == title) {
            shortAddressText(token.address)
        } else {
            "${token.symbol} \u00B7 ${shortAddressText(token.address)}"
        } + " \u00B7 " + (balance?.let {
            "${formatUnits(it, token.decimals)} available"
        } ?: "balance unknown"),
        glyph = Glyphs.Key,
        onClick = onToggle,
    )
    if (expanded) {
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton("Copy address", onCopyAddress, Modifier.weight(1f), glyph = Glyphs.Copy)
            Spacer(Modifier.width(12.dp))
            EvoButton("Explorer", onExplorer, Modifier.weight(1f), glyph = Glyphs.External)
        }
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton(
                if (token.hidden) "Unhide" else "Hide",
                onToggleHidden,
                Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            EvoButton(
                if (token.spam) "Not spam" else "Mark spam",
                onToggleSpam,
                Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            EvoButton(
                "Remove",
                onRemove,
                Modifier.weight(1f),
                emphasis = ButtonEmphasis.TONAL,
                glyph = Glyphs.Trash,
            )
        }
    }
}

/**
 * Tokens & NFTs for the active chain: live balanceOf reads, manual import
 * (with contract metadata read-back), hide/spam management, and watched
 * ERC-721 contracts showing owned token IDs. No auto-discovery — without a
 * paid indexer EVO cannot know what you own beyond contracts you add.
 */
@Composable
private fun TokensSection(onBack: () -> Unit) {
    val vm = app.vm
    val wallet = vm.wallet ?: return
    val nav = app.nav
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chain by wallet.chain.collectAsStateWithLifecycle()
    val address by wallet.address.collectAsStateWithLifecycle()
    val allTokens by wallet.tokens.collectAsStateWithLifecycle()
    val nftContracts by wallet.nftContracts.collectAsStateWithLifecycle()

    var expandedKey by remember { mutableStateOf<String?>(null) }
    var balances by remember { mutableStateOf<Map<String, BigInteger>>(emptyMap()) }
    var nativeBalance by remember { mutableStateOf<BigInteger?>(null) }
    var nftIds by remember { mutableStateOf<Map<String, List<BigInteger>>>(emptyMap()) }
    var importAddress by remember { mutableStateOf("") }
    var importSymbol by remember { mutableStateOf("") }
    var importDecimals by remember { mutableStateOf("") }
    var importNote by remember { mutableStateOf<String?>(null) }
    var readingInfo by remember { mutableStateOf(false) }
    var nftAddress by remember { mutableStateOf("") }
    var nftLabel by remember { mutableStateOf("") }
    var confirmRemoveNft by remember { mutableStateOf<String?>(null) }

    val owner = address
    val chainTokens = allTokens.filter { it.chainId == chain.chainId }
    val visibleTokens = chainTokens.filter { !it.hidden && !it.spam }
    val hiddenTokens = chainTokens.filter { it.hidden && !it.spam }
    val spamTokens = chainTokens.filter { it.spam }
    val chainNfts = nftContracts.filter { it.chainId == chain.chainId }

    LaunchedEffect(chain.chainId, owner, allTokens, nftContracts) {
        if (owner == null) return@LaunchedEffect
        nativeBalance = wallet.nativeBalanceWei(chain.chainId, owner)
        val fetched = mutableMapOf<String, BigInteger>()
        visibleTokens.forEach { token ->
            wallet.tokenBalance(chain.chainId, token.address, owner)
                ?.let { fetched[token.address] = it }
        }
        balances = fetched
        val ids = mutableMapOf<String, List<BigInteger>>()
        chainNfts.forEach { contract ->
            wallet.nftTokenIds(chain.chainId, contract.address, owner)
                ?.let { ids[contract.address] = it }
        }
        nftIds = ids
    }

    fun openExplorer(url: String?) {
        if (url != null) {
            vm.load(url)
            nav.home()
        } else {
            vm.message = UiMessage("No block explorer for this network")
        }
    }

    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton("Back to wallet", onBack, Modifier.weight(1f))
    }
    SectionHeader("Tokens")
    Note(
        "Balances are read live from ${chain.name} (balanceOf). Importing a " +
            "token only makes it visible — it never moves funds.",
    )
    ListRow(
        chain.symbol,
        subtitle = "Native coin \u00B7 " + (nativeBalance?.let {
            "${formatUnits(it, 18)} available"
        } ?: "balance unknown"),
        glyph = Glyphs.Wallet,
        value = "Native",
    )
    if (visibleTokens.isEmpty()) {
        Note("No tokens yet. Import one below, or add one from a site with \u201cAdd token\u201d.")
    }
    visibleTokens.forEach { token ->
        val key = "token:${token.address}"
        TokenAssetRow(
            token = token,
            balance = balances[token.address],
            expanded = expandedKey == key,
            onToggle = { expandedKey = if (expandedKey == key) null else key },
            onCopyAddress = {
                context.copyText("Token address", token.address, sensitive = true)
                vm.message = UiMessage("Token address copied")
            },
            onExplorer = { openExplorer(explorerAddressUrl(chain, token.address)) },
            onToggleHidden = { wallet.setTokenHidden(chain.chainId, token.address, !token.hidden) },
            onToggleSpam = { wallet.setTokenSpam(chain.chainId, token.address, !token.spam) },
            onRemove = {
                wallet.removeToken(chain.chainId, token.address)
                vm.message = UiMessage("${token.symbol} removed")
            },
        )
    }

    SectionHeader("Import token")
    EvoTextField(
        importAddress, { importAddress = it }, "Token contract address (0x\u2026)",
        Modifier.cell(), singleLine = false,
    )
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton(
            if (readingInfo) "Reading contract\u2026" else "Read token info",
            {
                scope.launch {
                    readingInfo = true
                    val meta = wallet.readTokenMetadata(chain.chainId, importAddress.trim())
                    readingInfo = false
                    if (meta != null) {
                        importSymbol = meta.first
                        importDecimals = meta.second.toString()
                        importNote = "Read from the contract — verify it matches the real token before adding."
                    } else {
                        importNote = "Couldn't read this contract. Enter symbol and decimals manually, and double-check the address."
                    }
                }
            },
            Modifier.weight(1f),
            enabled = !readingInfo && importAddress.isNotBlank(),
        )
    }
    EvoTextField(importSymbol, { importSymbol = it }, "Symbol (e.g. USDC)", Modifier.cell())
    EvoTextField(importDecimals, { importDecimals = it }, "Decimals (e.g. 6)", Modifier.cell())
    importNote?.let { Note(it) }
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton(
            "Add token",
            {
                val decimals = importDecimals.trim().toIntOrNull() ?: -1
                wallet.addToken(
                    TokenAsset(
                        chainId = chain.chainId,
                        address = importAddress.trim(),
                        symbol = importSymbol.trim(),
                        decimals = decimals,
                    ),
                ).fold(
                    onSuccess = {
                        importAddress = ""
                        importSymbol = ""
                        importDecimals = ""
                        importNote = null
                        vm.message = UiMessage("Token added")
                    },
                    onFailure = {
                        vm.message = UiMessage(it.message ?: "Could not add token")
                    },
                )
            },
            Modifier.weight(1f),
            emphasis = ButtonEmphasis.PRIMARY,
            enabled = importAddress.isNotBlank() && importSymbol.isNotBlank(),
        )
    }

    if (hiddenTokens.isNotEmpty()) {
        SectionHeader("Hidden")
        hiddenTokens.forEach { token ->
            val key = "token:${token.address}"
            TokenAssetRow(
                token = token,
                balance = balances[token.address],
                expanded = expandedKey == key,
                onToggle = { expandedKey = if (expandedKey == key) null else key },
                onCopyAddress = {
                    context.copyText("Token address", token.address, sensitive = true)
                    vm.message = UiMessage("Token address copied")
                },
                onExplorer = { openExplorer(explorerAddressUrl(chain, token.address)) },
                onToggleHidden = {
                    wallet.setTokenHidden(chain.chainId, token.address, !token.hidden)
                },
                onToggleSpam = { wallet.setTokenSpam(chain.chainId, token.address, !token.spam) },
                onRemove = {
                    wallet.removeToken(chain.chainId, token.address)
                    vm.message = UiMessage("${token.symbol} removed")
                },
            )
        }
    }
    if (spamTokens.isNotEmpty()) {
        SectionHeader("Spam")
        spamTokens.forEach { token ->
            val key = "token:${token.address}"
            TokenAssetRow(
                token = token,
                balance = balances[token.address],
                expanded = expandedKey == key,
                onToggle = { expandedKey = if (expandedKey == key) null else key },
                onCopyAddress = {
                    context.copyText("Token address", token.address, sensitive = true)
                    vm.message = UiMessage("Token address copied")
                },
                onExplorer = { openExplorer(explorerAddressUrl(chain, token.address)) },
                onToggleHidden = {
                    wallet.setTokenHidden(chain.chainId, token.address, !token.hidden)
                },
                onToggleSpam = { wallet.setTokenSpam(chain.chainId, token.address, !token.spam) },
                onRemove = {
                    wallet.removeToken(chain.chainId, token.address)
                    vm.message = UiMessage("${token.symbol} removed")
                },
            )
        }
    }

    SectionHeader("NFTs")
    Note(
        "Watch an ERC-721 contract to list the token IDs this account owns. " +
            "Images and metadata aren't fetched — open the contract on its " +
            "explorer to view them.",
    )
    if (chainNfts.isEmpty()) {
        Note("No NFT contracts watched on ${chain.name} yet.")
    }
    chainNfts.forEach { contract ->
        val ids = nftIds[contract.address]
        ListRow(
            contract.label.ifBlank { shortAddressText(contract.address) },
            subtitle = if (ids == null) {
                "Could not read this contract \u00B7 ${shortAddressText(contract.address)}"
            } else {
                "${ids.size} owned \u00B7 IDs: " +
                    ids.take(12).joinToString(", ") +
                    if (ids.size > 12) " \u2026" else ""
            },
            glyph = Glyphs.Image,
            value = ids?.size?.toString(),
            onClick = { openExplorer(explorerAddressUrl(chain, contract.address)) },
        )
        Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
            EvoButton(
                if (confirmRemoveNft == contract.address) {
                    "Tap again to stop watching"
                } else {
                    "Stop watching"
                },
                {
                    if (confirmRemoveNft == contract.address) {
                        wallet.removeNftContract(chain.chainId, contract.address)
                        confirmRemoveNft = null
                        vm.message = UiMessage("Stopped watching contract")
                    } else {
                        confirmRemoveNft = contract.address
                    }
                },
                Modifier.weight(1f),
                emphasis = if (confirmRemoveNft == contract.address) {
                    ButtonEmphasis.DANGER
                } else {
                    ButtonEmphasis.TONAL
                },
                glyph = Glyphs.Trash,
            )
        }
    }
    EvoTextField(
        nftAddress, { nftAddress = it }, "NFT contract address (ERC-721)",
        Modifier.cell(), singleLine = false,
    )
    EvoTextField(nftLabel, { nftLabel = it }, "Label (optional)", Modifier.cell())
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton(
            "Watch contract",
            {
                scope.launch {
                    val trimmed = nftAddress.trim()
                    val checksummed = if (Evm.isAddress(trimmed)) {
                        Evm.checksum(Hex.decode(trimmed))
                    } else {
                        null
                    }
                    val ids = if (checksummed != null && owner != null) {
                        wallet.nftTokenIds(chain.chainId, checksummed, owner)
                    } else {
                        null
                    }
                    if (ids == null) {
                        vm.message = UiMessage(
                            "That contract doesn't answer ERC-721 enumerable calls (or is unreachable)",
                        )
                    } else {
                        wallet.addNftContract(
                            NftContract(chain.chainId, trimmed, nftLabel),
                        ).fold(
                            onSuccess = {
                                nftAddress = ""
                                nftLabel = ""
                                vm.message = UiMessage("Now watching this contract")
                            },
                            onFailure = {
                                vm.message = UiMessage(
                                    it.message ?: "Could not watch this contract",
                                )
                            },
                        )
                    }
                }
            },
            Modifier.weight(1f),
            emphasis = ButtonEmphasis.PRIMARY,
            enabled = nftAddress.isNotBlank(),
        )
    }
}
