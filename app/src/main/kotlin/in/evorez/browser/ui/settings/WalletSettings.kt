package `in`.evorez.browser.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.CARD_MARGIN
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.cell
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText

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
    var dapp by remember { mutableStateOf("") }
    var importText by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }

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
                if (!wallet.unlock()) vm.message = UiMessage("Could not unlock the wallet")
            },
        )
    } else {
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
