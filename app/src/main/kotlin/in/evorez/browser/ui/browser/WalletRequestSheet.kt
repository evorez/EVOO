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
    val wallet = app.vm.wallet ?: return
    val address by wallet.address.collectAsStateWithLifecycle()
    val activeAccount by wallet.activeAccount.collectAsStateWithLifecycle()
    val knownTokens by wallet.tokens.collectAsStateWithLifecycle()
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
                "From Evo Wallet${accountLabel(activeAccount)}${address?.let { " · ${shortAddress(it)}" } ?: ""}",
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
                    val networkPrice = tx.networkGasPriceWei
                    if (networkPrice != null && networkPrice.signum() > 0 &&
                        tx.gasPriceWei > networkPrice.multiply(BigInteger.valueOf(2))
                    ) {
                        Spacer(Modifier.height(8.dp))
                        Warning(
                            "This site set a gas price more than twice the current " +
                                "network price (${formatGwei(networkPrice)} gwei). " +
                                "You may be overpaying.",
                        )
                    }
                    ContractCallSummary(tx.data, action.chain.chainId, tx.to, knownTokens)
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
                            "any name or symbol — Evo Wallet does not verify this token.",
                    )
                }
                is WalletAction.SwitchChain -> Detail(
                    "Switch this site to ${action.chain.name} (chain ${action.chain.chainId})? " +
                        "Evo Wallet is currently on ${currentChain.name}."
                )
                is WalletAction.AddChain -> {
                    Detail(
                        "Add ${action.chain.name} (chain ${action.chain.chainId}, " +
                            "${action.chain.symbol}) to Evo Wallet?"
                    )
                    Spacer(Modifier.height(6.dp))
                    Detail("Your current network (${currentChain.name}) stays active. " +
                        "Approve a switch request, or switch in Settings > Wallet > Networks.")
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

private fun accountLabel(account: `in`.evorez.browser.wallet.WalletAccount?): String {
    val label = account?.label?.ifBlank { null } ?: return ""
    return " \u00B7 $label"
}

private fun selectorOf(data: ByteArray): String =
    if (data.size >= 4) Hex.encode(data.copyOfRange(0, 4)) else ""

private fun wordAddress(data: ByteArray, wordIndex: Int): String? {
    val start = 4 + wordIndex * 32
    if (data.size < start + 32) return null
    return "0x" + Hex.encode(data.copyOfRange(start + 12, start + 32), prefix = false)
}

private fun wordUint(data: ByteArray, wordIndex: Int): BigInteger? {
    val start = 4 + wordIndex * 32
    if (data.size < start + 32) return null
    return BigInteger(1, data.copyOfRange(start, start + 32))
}

/**
 * Decodes the common ERC-20 calls (approve / transfer / transferFrom) into
 * plain rows, with an unlimited-allowance warning. Anything else shows the
 * raw call data size instead of pretending to understand it.
 */
@Composable
private fun ContractCallSummary(
    data: ByteArray,
    chainId: Long,
    contractAddress: String?,
    tokens: List<`in`.evorez.browser.wallet.TokenAsset>,
) {
    if (contractAddress == null) {
        // Deployment init code is not a contract call — label it honestly.
        Spacer(Modifier.height(8.dp))
        DetailLabel("Contract creation · ${data.size} bytes")
        Detail(Hex.encode(data).take(140))
        return
    }
    if (data.size < 4) return
    val token = tokens.firstOrNull {
        it.chainId == chainId && it.address.equals(contractAddress, ignoreCase = true)
    }
    fun amountText(raw: BigInteger): String {
        val unlimited = raw == BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE)
        if (unlimited) return "unlimited"
        return token?.let {
            "${`in`.evorez.browser.wallet.formatUnits(raw, it.decimals)} ${it.symbol}"
        } ?: raw.toString()
    }
    when (selectorOf(data)) {
        "0x095ea7b3" -> {
            val spender = wordAddress(data, 0)
            val amount = wordUint(data, 1)
            Spacer(Modifier.height(8.dp))
            DetailLabel("Token approval")
            if (spender != null) RowLine("Spender", shortAddress(spender))
            if (amount != null) {
                RowLine("Allowance", amountText(amount))
                val unlimited = amount ==
                    BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE)
                if (unlimited) {
                    Spacer(Modifier.height(6.dp))
                    Warning(
                        "UNLIMITED approval: this site could spend all of this " +
                            "token from your wallet at any time until you revoke " +
                            "it. Only approve this for contracts you fully trust.",
                    )
                }
            }
        }
        "0xa9059cbb" -> {
            val to = wordAddress(data, 0)
            val amount = wordUint(data, 1)
            Spacer(Modifier.height(8.dp))
            DetailLabel("Token transfer")
            if (to != null) RowLine("To", shortAddress(to))
            if (amount != null) RowLine("Amount", amountText(amount))
        }
        "0x23b872dd" -> {
            val from = wordAddress(data, 0)
            val to = wordAddress(data, 1)
            val amount = wordUint(data, 2)
            Spacer(Modifier.height(8.dp))
            DetailLabel("Token transfer (from)")
            if (from != null) RowLine("From", shortAddress(from))
            if (to != null) RowLine("To", shortAddress(to))
            if (amount != null) RowLine("Amount", amountText(amount))
        }
        else -> {
            Spacer(Modifier.height(8.dp))
            DetailLabel("Data (contract call) \u00B7 ${data.size} bytes")
            Detail(Hex.encode(data).take(140))
        }
    }
}
