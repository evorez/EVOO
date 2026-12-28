package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.model.hostOf
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.wallet.Hex
import `in`.evorez.browser.wallet.PendingWalletRequest
import `in`.evorez.browser.wallet.WalletAction
import `in`.evorez.browser.wallet.formatEther
import java.math.BigInteger

/** The wallet's "are you sure?" sheet: nothing is signed or sent without this approval. */
@Composable
fun WalletRequestSheet(
    request: PendingWalletRequest,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val wallet = app.vm.wallet
    val address by wallet.address.collectAsStateWithLifecycle()
    val currentChain by wallet.chain.collectAsStateWithLifecycle()
    val action = request.action
    val title = when (action) {
        is WalletAction.Connect -> "Connect wallet"
        is WalletAction.SignMessage -> "Sign message"
        is WalletAction.SignTypedData -> "Sign typed data"
        is WalletAction.SendTransaction -> "Confirm transaction"
        is WalletAction.WatchAsset -> "Add token"
        is WalletAction.SwitchChain -> "Switch network"
        is WalletAction.AddChain -> "Add network"
    }
    EvoSheet(title, onReject) { dismiss ->
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(request.host, style = Evo.type.title, color = Evo.colors.text)
            Spacer(Modifier.height(4.dp))
            Text(
                "From EVO Wallet${address?.let { " · ${shortAddress(it)}" } ?: ""}",
                style = Evo.type.caption, color = Evo.colors.textMuted,
            )
            Spacer(Modifier.height(14.dp))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            when (action) {
                is WalletAction.Connect -> Detail(
                    "This site may see your address and ask you to sign messages or " +
                        "send transactions. You approve every one of those separately."
                )
                is WalletAction.SignMessage -> {
                    if (action.rawHash) {
                        Warning(
                            "This signs a raw 32-byte hash (eth_sign) with no message " +
                                "prefix. Only approve if you fully trust this site — " +
                                "a signature like this can be reused to impersonate you elsewhere.",
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    DetailLabel("Message")
                    Detail(action.messageText)
                }
                is WalletAction.SignTypedData -> {
                    DetailLabel("Domain")
                    Detail(action.domainName ?: "Unknown domain")
                    Spacer(Modifier.height(8.dp))
                    DetailLabel("Type: ${action.primaryType}")
                    Detail(action.messageJson.take(600))
                }
                is WalletAction.SendTransaction -> {
                    val tx = action.tx
                    RowLine("To", tx.to?.let(::shortAddress) ?: "New contract")
                    RowLine("Amount", "${formatEther(tx.valueWei)} ${action.chain.symbol}")
                    RowLine("Network", action.chain.name)
                    RowLine("Gas limit", tx.gasLimit.toString())
                    RowLine("Gas price", "${formatGwei(tx.gasPriceWei)} gwei")
                    if (tx.data.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        DetailLabel("Data (contract call)")
                        Detail(Hex.encode(tx.data).take(140))
                    }
                }
                is WalletAction.WatchAsset -> {
                    val token = action.token
                    val chainName = wallet.allChains()
                        .firstOrNull { it.chainId == token.chainId }?.name ?: "this network"
                    Detail(
                        "Add ${token.symbol} to your wallet on $chainName? " +
                            "Adding a token doesn't buy it — it only makes it visible and sendable.",
                    )
                    Spacer(Modifier.height(6.dp))
                    RowLine("Token address", shortAddress(token.address))
                    RowLine("Decimals", token.decimals.toString())
                    Spacer(Modifier.height(6.dp))
                    Warning(
                        "Only add tokens you trust. Anyone can create a token with " +
                            "any name or symbol — EVO Wallet does not verify this token.",
                    )
                }
                is WalletAction.SwitchChain -> Detail(
                    "Switch this site to ${action.chain.name} (chain ${action.chain.chainId})? " +
                        "EVO Wallet is currently on ${currentChain.name}."
                )
                is WalletAction.AddChain -> {
                    Detail(
                        "Add ${action.chain.name} (chain ${action.chain.chainId}, " +
                            "${action.chain.symbol}) and switch to it?"
                    )
                    Spacer(Modifier.height(6.dp))
                    RowLine("RPC", hostOf(action.chain.rpcUrl) ?: action.chain.rpcUrl)
                    Detail("Only add networks and RPC servers you trust — transactions are signed for this chain.")
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth()) {
                EvoButton(
                    "Reject",
                    {
                        onReject()
                        dismiss()
                    },
                    Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                EvoButton(
                    "Approve",
                    {
                        onApprove()
                        dismiss()
                    },
                    Modifier.weight(1f),
                    emphasis = ButtonEmphasis.PRIMARY,
                    glyph = Glyphs.Check,
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun Warning(text: String) {
    Text(text, style = Evo.type.body, color = Evo.colors.warning)
}

@Composable
private fun DetailLabel(text: String) {
    Text(text, style = Evo.type.caption, color = Evo.colors.textMuted)
}

@Composable
private fun Detail(text: String) {
    Text(text, style = Evo.type.body, color = Evo.colors.text)
}

@Composable
private fun RowLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = Evo.type.body, color = Evo.colors.textMuted, modifier = Modifier.weight(1f))
        Text(value, style = Evo.type.body, color = Evo.colors.text)
    }
}

private fun shortAddress(address: String): String =
    if (address.length > 14) address.take(8) + "…" + address.takeLast(6) else address

private fun formatGwei(wei: BigInteger): String {
    val gwei = BigInteger.TEN.pow(9)
    val whole = wei.divide(gwei)
    val fraction = wei.remainder(gwei).toString().padStart(9, '0').trimEnd('0')
    return if (fraction.isEmpty()) whole.toString() else "$whole.$fraction"
}
