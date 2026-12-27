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
import `in`.evorez.browser.design.CARD_MARGIN
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.cell
import `in`.evorez.browser.ui.app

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

/** EVO holds no keys: wallets live in their own apps, and this page only opens them. */
@Composable
internal fun WalletSettings() {
    val context = LocalContext.current
    val vm = app.vm
    val nav = app.nav
    var dapp by remember { mutableStateOf("") }

    fun openUrl(url: String, fail: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
            .onFailure { vm.message = UiMessage(fail) }
    }

    /**
     * The documented way into MetaMask's own browser (link.metamask.io/dapp/{url}), where
     * dApps actually find window.ethereum. EVO stays keyless: no provider is injected here.
     */
    fun openInMetaMask(raw: String) {
        val target = raw.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        if (target.isNotEmpty()) {
            openUrl("https://link.metamask.io/dapp/" + Uri.encode(target, "/"), "Could not open MetaMask")
        }
    }

    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val currentPage = tabs.selected?.url?.takeIf { it.startsWith("http") }

    fun openWallet(wallet: WalletApp) {
        val launch = context.packageManager.getLaunchIntentForPackage(wallet.packageName)
        if (launch != null) {
            runCatching { context.startActivity(launch) }
                .onFailure { vm.message = UiMessage("Could not open ${wallet.name}") }
        } else {
            openUrl(wallet.site, "Could not open ${wallet.name}'s download page")
        }
    }

    SectionHeader("Crypto wallets")
    WALLETS.forEach { wallet ->
        val installed = remember(wallet.packageName) {
            context.packageManager.getLaunchIntentForPackage(wallet.packageName) != null
        }
        ListRow(
            wallet.name,
            subtitle = if (installed) "Installed on this device" else "Not installed",
            glyph = Glyphs.Wallet,
            value = if (installed) "Open" else "Get",
            onClick = { openWallet(wallet) },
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
    Note("Opens the site inside MetaMask's browser, where wallet connect and signing actually work. EVO holds no keys and cannot sign — \u201cConnect Wallet\u201d buttons inside EVO will not find a wallet.")

    SectionHeader("Web3 shortcuts")
    DAPP_SHORTCUTS.forEach { (name, url) ->
        ListRow(name, subtitle = url, glyph = Glyphs.Globe, onClick = {
            vm.load(url)
            nav.home()
        })
    }
}
