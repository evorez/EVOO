package `in`.evorez.browser.wallet

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.model.hostOf
import java.io.IOException
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONObject

/** An EVM network the wallet can sign and broadcast for. */
@Serializable
data class EvmChain(
    val chainId: Long,
    val name: String,
    val rpcUrl: String,
    val symbol: String = "ETH",
    val explorerUrl: String? = null,
) {
    fun hexChainId(): String = "0x" + chainId.toString(16)
}

/** A prepared legacy transaction, limits already filled from the network. */
data class PreparedTx(
    val to: String?,
    val valueWei: BigInteger,
    val data: ByteArray,
    val nonce: BigInteger,
    val gasPriceWei: BigInteger,
    val gasLimit: BigInteger,
) {
    fun unsigned(chainId: Long): UnsignedTx = UnsignedTx(
        nonce = nonce,
        gasPrice = gasPriceWei,
        gasLimit = gasLimit,
        to = to?.let { Hex.decode(it) },
        value = valueWei,
        data = data,
        chainId = chainId,
    )
}

/** What the user is being asked to approve in the confirmation sheet. */
sealed interface WalletAction {
    val host: String

    data class Connect(override val host: String) : WalletAction
    data class SignMessage(
        override val host: String,
        val messageText: String,
        val digest: ByteArray,
    ) : WalletAction

    data class SignTypedData(
        override val host: String,
        val domainName: String?,
        val primaryType: String,
        val messageJson: String,
        val digest: ByteArray,
    ) : WalletAction

    data class SendTransaction(
        override val host: String,
        val tx: PreparedTx,
        val chain: EvmChain,
    ) : WalletAction

    data class SwitchChain(override val host: String, val chain: EvmChain) : WalletAction
    data class AddChain(override val host: String, val chain: EvmChain) : WalletAction
}

/** One in-flight provider request waiting on the user. */
class PendingWalletRequest(
    val id: String,
    val session: EngineSession,
    val action: WalletAction,
) {
    val host: String get() = action.host
}

class WalletException(val code: Int, message: String) : Exception(message)

class WalletRpcException(message: String, val code: Int = -32603) : Exception(message)

/** Decimal ether from wei, for display: 0, 0.05, 1.25... */
internal fun formatEther(wei: BigInteger): String {
    val unit = BigInteger.TEN.pow(18)
    val whole = wei.divide(unit)
    val fraction = wei.remainder(unit).toString().padStart(18, '0').trimEnd('0')
    return if (fraction.isEmpty()) whole.toString() else "$whole.$fraction"
}

/**
 * Owns the built-in EVM wallet: key lifecycle, per-site approvals, the network
 * list, JSON-RPC calls and every provider request a page can make. Sensitive
 * methods always pass through [pending] and the confirmation sheet; the key is
 * only ever used after an explicit approval.
 */
class WalletManager(context: Context, private val scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val vault = WalletVault(appContext)
    private val prefs = appContext.getSharedPreferences("evo_wallet", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val mutableCreated = MutableStateFlow(vault.exists())
    val created: StateFlow<Boolean> = mutableCreated.asStateFlow()

    private val mutableUnlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = mutableUnlocked.asStateFlow()

    private val mutableAddress = MutableStateFlow(vault.address)
    val address: StateFlow<String?> = mutableAddress.asStateFlow()

    private val mutableHosts = MutableStateFlow(
        prefs.getStringSet(KEY_HOSTS, emptySet())?.toSet().orEmpty(),
    )
    val approvedHosts: StateFlow<Set<String>> = mutableHosts.asStateFlow()

    private var chains: Map<Long, EvmChain> = BUILT_INS.associateBy { it.chainId } + loadCustomChains().associateBy { it.chainId }

    private val mutableChain = MutableStateFlow(
        chains[prefs.getLong(KEY_CHAIN, 1L)] ?: ETHEREUM,
    )
    val chain: StateFlow<EvmChain> = mutableChain.asStateFlow()

    /** Provider requests waiting for the user, oldest first. */
    val pending = mutableStateListOf<PendingWalletRequest>()

    @Volatile
    private var unlockedKey: ByteArray? = null

    // ---- Key lifecycle ----------------------------------------------------

    fun newMnemonic(): String {
        val entropy = ByteArray(16)
        SecureRandom().nextBytes(entropy)
        return Bip39.mnemonicFromEntropy(entropy)
    }

    fun createFromMnemonic(mnemonic: String): Result<String> = runCatching {
        val normalized = Bip39.normalize(mnemonic)
        require(Bip39.isValid(normalized)) { "That recovery phrase is invalid — check the words and their order" }
        storeKey(HdWallet.mnemonicToPrivateKey(normalized))
    }

    fun importSecret(text: String): Result<String> = runCatching {
        val trimmed = text.trim()
        val looksHex = trimmed.removePrefix("0x").matches(Regex("[0-9a-fA-F]{64}"))
        if (looksHex) {
            val key = Hex.decode(trimmed)
            require(Secp256k1.isValidPrivateKey(key)) { "That private key is out of range" }
            storeKey(key)
        } else {
            createFromMnemonic(trimmed).getOrThrow()
        }
    }

    fun unlock(): Boolean {
        val key = vault.load() ?: return false
        if (Evm.addressOf(key) != vault.address) {
            key.fill(0)
            return false
        }
        unlockedKey = key
        mutableUnlocked.value = true
        return true
    }

    fun lock() {
        unlockedKey?.fill(0)
        unlockedKey = null
        mutableUnlocked.value = false
        drainPending(WalletException(-32000, "Wallet was locked"))
    }

    fun removeWallet() {
        unlockedKey?.fill(0)
        unlockedKey = null
        drainPending(WalletException(-32000, "Wallet was removed"))
        vault.delete()
        prefs.edit().clear().apply()
        chains = BUILT_INS.associateBy { it.chainId }
        mutableCreated.value = false
        mutableUnlocked.value = false
        mutableAddress.value = null
        mutableHosts.value = emptySet()
        mutableChain.value = ETHEREUM
    }

    fun disconnect(host: String) {
        val updated = mutableHosts.value - host
        prefs.edit().putStringSet(KEY_HOSTS, updated).apply()
        mutableHosts.value = updated
    }

    fun disconnectAll() {
        prefs.edit().remove(KEY_HOSTS).apply()
        mutableHosts.value = emptySet()
    }

    private fun storeKey(privateKey: ByteArray): String {
        vault.store(privateKey)
        unlockedKey = privateKey.copyOf()
        privateKey.fill(0)
        mutableCreated.value = true
        mutableUnlocked.value = true
        mutableAddress.value = vault.address
        return vault.address ?: throw IllegalStateException("Wallet was not stored")
    }

    private fun requireUsableKey() {
        if (!mutableCreated.value) {
            throw WalletException(
                -32000,
                "No EVO wallet yet. Create one in Settings > Wallet, then reload this page.",
            )
        }
        if (unlockedKey == null) {
            throw WalletException(
                -32000,
                "EVO Wallet is locked. Unlock it in Settings > Wallet, then try again.",
            )
        }
    }

    private fun currentKey(): ByteArray = unlockedKey ?: throw WalletException(
        -32000,
        "EVO Wallet is locked. Unlock it in Settings > Wallet, then try again.",
    )

    private fun currentAddress(): String = mutableAddress.value
        ?: throw WalletException(-32000, "No EVO wallet yet. Create one in Settings > Wallet.")

    // ---- Provider bridge ----------------------------------------------------

    /**
     * Synchronous entry point from the page (JavaBridge thread). Instant answers
     * come back inline; anything needing the user or the network returns a
     * pending marker and is completed later through the page's __evoWalletResolve.
     */
    fun onBridgeRequest(session: EngineSession, raw: String): String {
        val request = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return syncError("unknown", -32700, "Parse error")
        val id = request["id"]?.jsonPrimitive?.contentOrNull ?: "unknown"
        val method = request["method"]?.jsonPrimitive?.contentOrNull
            ?: return syncError(id, -32602, "Missing method")
        val params: JsonArray = when (val node = request["params"]) {
            is JsonArray -> node
            is JsonObject -> JsonArray(listOf(node))
            else -> JsonArray(emptyList())
        }
        if (session.profile is ProfileKind.Private) {
            return syncError(id, -32000, "The wallet is not available in private tabs")
        }
        val host = hostOf(session.state.value.url).orEmpty()
        return try {
            dispatch(session, id, host, method, params)
        } catch (e: WalletException) {
            syncError(id, e.code, e.message ?: "Wallet error")
        } catch (e: Exception) {
            syncError(id, -32603, e.message ?: "Internal wallet error")
        }
    }

    private fun dispatch(
        session: EngineSession,
        id: String,
        host: String,
        method: String,
        params: JsonArray,
    ): String {
        val chain = mutableChain.value
        return when (method) {
            "eth_chainId" -> syncResult(id, JsonPrimitive(chain.hexChainId()))
            "net_version" -> syncResult(id, JsonPrimitive(chain.chainId.toString()))
            "eth_accounts" -> syncResult(
                id,
                buildJsonArray {
                    val address = mutableAddress.value
                    if (address != null && host in mutableHosts.value) add(JsonPrimitive(address))
                },
            )
            "eth_requestAccounts" -> {
                requireUsableKey()
                val address = currentAddress()
                if (host in mutableHosts.value) {
                    syncResult(id, buildJsonArray { add(JsonPrimitive(address)) })
                } else {
                    enqueue(PendingWalletRequest(id, session, WalletAction.Connect(host)))
                }
            }
            "wallet_getPermissions" -> syncResult(
                id,
                buildJsonArray {
                    if (host in mutableHosts.value) add(permissionsObject())
                },
            )
            "wallet_requestPermissions" -> {
                requireUsableKey()
                if (host in mutableHosts.value) {
                    syncResult(id, buildJsonArray { add(permissionsObject()) })
                } else {
                    enqueue(PendingWalletRequest(id, session, WalletAction.Connect(host)))
                }
            }
            "personal_sign", "eth_sign" -> {
                requireUsableKey()
                val (message, _) = signMessageParams(params)
                val text = messageText(message)
                val digest = if (method == "eth_sign") {
                    Hex.decode(message)
                } else {
                    Evm.personalDigest(messageBytes(message))
                }
                enqueue(PendingWalletRequest(id, session, WalletAction.SignMessage(host, text, digest)))
            }
            "eth_signTypedData_v4" -> {
                requireUsableKey()
                val node = params.getOrNull(1) ?: throw WalletException(-32602, "Missing typed data")
                val raw = if (node is JsonObject) node.toString() else node.jsonPrimitive.contentOrNull
                    ?: throw WalletException(-32602, "Typed data must be a JSON string or object")
                val typed = TypedData(raw)
                enqueue(
                    PendingWalletRequest(
                        id, session,
                        WalletAction.SignTypedData(host, typed.domainName, typed.primaryType, raw, typed.digest()),
                    ),
                )
            }
            "eth_sendTransaction" -> {
                requireUsableKey()
                val txObject = params.firstOrNull()?.jsonObject
                    ?: throw WalletException(-32602, "Missing transaction parameters")
                scope.launch {
                    try {
                        val prepared = prepareTx(txObject)
                        enqueueOnMain(PendingWalletRequest(id, session, WalletAction.SendTransaction(host, prepared, chain)))
                    } catch (e: Exception) {
                        replyError(session, id, e)
                    }
                }
                pendingReply(id)
            }
            "wallet_switchEthereumChain" -> {
                val target = chainIdOf(params) ?: throw WalletException(-32602, "Missing chainId")
                val known = chains[target]
                    ?: throw WalletException(4902, "Unrecognized chain ID. Add the network first.")
                enqueue(PendingWalletRequest(id, session, WalletAction.SwitchChain(host, known)))
            }
            "wallet_addEthereumChain" -> {
                val newChain = parseNewChain(params)
                enqueue(PendingWalletRequest(id, session, WalletAction.AddChain(host, newChain)))
            }
            "eth_subscribe", "eth_unsubscribe" -> syncError(
                id, -32601, "Subscriptions are not supported by EVO Wallet",
            )
            in FORWARDED_METHODS -> {
                scope.launch {
                    try {
                        val result = rpc(chain, method, params)
                        replyResult(session, id, result)
                    } catch (e: Exception) {
                        replyError(session, id, e)
                    }
                }
                pendingReply(id)
            }
            else -> syncError(id, -32601, "Unsupported method: $method")
        }
    }

    // ---- User decisions -----------------------------------------------------

    fun approve(request: PendingWalletRequest) {
        if (!pending.remove(request)) return
        scope.launch {
            try {
                completeApproved(request)
            } catch (e: Exception) {
                replyError(request.session, request.id, e)
            }
        }
    }

    fun reject(request: PendingWalletRequest) {
        if (!pending.remove(request)) return
        replyError(request.session, request.id, WalletException(4001, "User rejected the request"))
    }

    private suspend fun completeApproved(request: PendingWalletRequest) {
        when (val action = request.action) {
            is WalletAction.Connect -> {
                requireUsableKey()
                approveHost(action.host)
                val address = currentAddress()
                emitEvent(
                    request.session, "accountsChanged",
                    buildJsonArray { add(JsonPrimitive(address)) },
                )
                replyResult(request.session, request.id, buildJsonArray { add(JsonPrimitive(address)) })
            }
            is WalletAction.SignMessage -> {
                val signature = withContext(Dispatchers.Default) { Evm.signHash(currentKey(), action.digest) }
                replyResult(request.session, request.id, JsonPrimitive(signature))
            }
            is WalletAction.SignTypedData -> {
                val signature = withContext(Dispatchers.Default) { Evm.signHash(currentKey(), action.digest) }
                replyResult(request.session, request.id, JsonPrimitive(signature))
            }
            is WalletAction.SendTransaction -> {
                val raw = withContext(Dispatchers.Default) {
                    TxSigner.signedRaw(currentKey(), action.tx.unsigned(action.chain.chainId))
                }
                val hash = rpc(
                    action.chain, "eth_sendRawTransaction",
                    buildJsonArray { add(JsonPrimitive(raw)) },
                )
                replyResult(request.session, request.id, hash)
            }
            is WalletAction.SwitchChain -> {
                setCurrentChain(action.chain)
                emitEvent(request.session, "chainChanged", JsonPrimitive(action.chain.hexChainId()))
                replyResult(request.session, request.id, JsonNull)
            }
            is WalletAction.AddChain -> {
                storeCustomChain(action.chain)
                setCurrentChain(action.chain)
                emitEvent(request.session, "chainChanged", JsonPrimitive(action.chain.hexChainId()))
                replyResult(request.session, request.id, JsonNull)
            }
        }
    }

    // ---- Transactions ---------------------------------------------------------

    private suspend fun prepareTx(obj: JsonObject): PreparedTx {
        val chain = mutableChain.value
        val address = currentAddress()
        val toText = obj["to"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }
        if (toText != null && !Evm.isAddress(toText)) {
            throw WalletException(-32602, "Invalid recipient address")
        }
        val value = obj["value"]?.let { parseUint(it) } ?: BigInteger.ZERO
        val dataText = (obj["data"] ?: obj["input"])?.jsonPrimitive?.contentOrNull ?: "0x"
        val data = runCatching { Hex.decode(dataText) }.getOrElse {
            throw WalletException(-32602, "Invalid transaction data")
        }
        val nonce = obj["nonce"]?.let { parseUint(it) } ?: parseUint(
            rpc(chain, "eth_getTransactionCount", buildJsonArray {
                add(JsonPrimitive(address))
                add(JsonPrimitive("pending"))
            }),
        )
        // A dApp's fee fields are honoured as the legacy gas price: simple, and
        // accepted by every EVM chain. The sheet shows the resulting price.
        val gasPrice = (obj["gasPrice"] ?: obj["maxFeePerGas"])?.let { parseUint(it) } ?: parseUint(
            rpc(chain, "eth_gasPrice", JsonArray(emptyList())),
        )
        val gasLimit = (obj["gas"] ?: obj["gasLimit"])?.let { parseUint(it) } ?: estimateGas(chain, address, toText, value, data, dataText)
        return PreparedTx(toText?.lowercase(), value, data, nonce, gasPrice, gasLimit)
    }

    private suspend fun estimateGas(
        chain: EvmChain,
        from: String,
        to: String?,
        value: BigInteger,
        data: ByteArray,
        dataText: String,
    ): BigInteger {
        return try {
            parseUint(
                rpc(chain, "eth_estimateGas", buildJsonArray {
                    add(buildJsonObject {
                        put("from", JsonPrimitive(from))
                        if (to != null) put("to", JsonPrimitive(to))
                        put("value", JsonPrimitive("0x" + value.toString(16)))
                        put("data", JsonPrimitive(dataText))
                    })
                }),
            )
        } catch (e: WalletRpcException) {
            if (to != null && data.isEmpty()) BigInteger.valueOf(21_000)
            else throw WalletException(-32603, "Could not estimate gas: ${e.message}")
        }
    }

    // ---- Chains and approvals --------------------------------------------

    private fun approveHost(host: String) {
        if (host.isEmpty()) return
        val updated = mutableHosts.value + host
        prefs.edit().putStringSet(KEY_HOSTS, updated).apply()
        mutableHosts.value = updated
    }

    private fun setCurrentChain(chain: EvmChain) {
        prefs.edit().putLong(KEY_CHAIN, chain.chainId).apply()
        mutableChain.value = chain
    }

    private fun storeCustomChain(chain: EvmChain) {
        chains = chains + (chain.chainId to chain)
        val custom = chains.values.filter { candidate ->
            BUILT_INS.none { it.chainId == candidate.chainId }
        }
        prefs.edit().putString(KEY_CUSTOM_CHAINS, json.encodeToString(custom)).apply()
    }

    private fun loadCustomChains(): List<EvmChain> = runCatching {
        val text = prefs.getString(KEY_CUSTOM_CHAINS, null) ?: return@runCatching emptyList()
        json.decodeFromString<List<EvmChain>>(text)
    }.getOrDefault(emptyList())

    private fun parseNewChain(params: JsonArray): EvmChain {
        val obj = params.firstOrNull()?.jsonObject
            ?: throw WalletException(-32602, "Missing chain parameters")
        val chainId = chainIdOf(params) ?: throw WalletException(-32602, "Missing chainId")
        val rpcUrl = obj["rpcUrls"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull
            ?: throw WalletException(-32602, "Missing RPC URL")
        if (!rpcUrl.startsWith("https://")) throw WalletException(-32602, "RPC URL must use https")
        val currency = obj["nativeCurrency"]?.jsonObject
        val explorer = obj["blockExplorerUrls"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull
        return EvmChain(
            chainId = chainId,
            name = obj["chainName"]?.jsonPrimitive?.contentOrNull ?: "Chain $chainId",
            rpcUrl = rpcUrl,
            symbol = currency?.get("symbol")?.jsonPrimitive?.contentOrNull ?: "ETH",
            explorerUrl = explorer,
        )
    }

    private fun chainIdOf(params: JsonArray): Long? {
        val node = params.firstOrNull()?.jsonObject ?: return null
        val text = node["chainId"]?.jsonPrimitive?.content ?: return null
        return if (text.startsWith("0x") || text.startsWith("0X")) {
            text.drop(2).toLongOrNull(16)
        } else {
            text.toLongOrNull()
        }
    }

    // ---- Parameter helpers --------------------------------------------------

    /** personal_sign/eth_sign params arrive as [message, address] (MetaMask order) or reversed. */
    private fun signMessageParams(params: JsonArray): Pair<String, String?> {
        val first = params.getOrNull(0)?.jsonPrimitive?.contentOrNull ?: ""
        val second = params.getOrNull(1)?.jsonPrimitive?.contentOrNull
        val ours = mutableAddress.value
        fun isOurs(value: String?): Boolean =
            value != null && ours != null && value.equals(ours, ignoreCase = true)
        return when {
            isOurs(second) -> first to second
            isOurs(first) -> (second ?: "") to first
            else -> first to second
        }
    }

    private fun messageBytes(message: String): ByteArray =
        if (message.startsWith("0x") && message.length % 2 == 0 &&
            message.drop(2).all { Character.digit(it, 16) >= 0 }
        ) {
            Hex.decode(message)
        } else {
            message.toByteArray(Charsets.UTF_8)
        }

    private fun messageText(message: String): String {
        val bytes = messageBytes(message)
        val decoded = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull().orEmpty()
        return if (decoded.all { !it.isISOControl() || it == '\n' }) {
            decoded.ifBlank { message }
        } else {
            message
        }.take(400)
    }

    private fun parseUint(element: JsonElement): BigInteger {
        val text = element.jsonPrimitive.content
        return try {
            when {
                text.startsWith("0x") || text.startsWith("0X") ->
                    if (text.length <= 2) BigInteger.ZERO else BigInteger(text.drop(2), 16)
                else -> BigInteger(text)
            }
        } catch (e: NumberFormatException) {
            throw WalletException(-32602, "Invalid numeric value: $text")
        }
    }

    private fun permissionsObject(): JsonObject = buildJsonObject {
        put("parentCapability", JsonPrimitive("eth_accounts"))
        put("caveats", JsonNull)
    }

    // ---- Replies --------------------------------------------------------------

    private fun enqueue(request: PendingWalletRequest): String {
        enqueueOnMain(request)
        return pendingReply(request.id)
    }

    private fun enqueueOnMain(request: PendingWalletRequest) {
        scope.launch { pending.add(request) }
    }

    private fun drainPending(error: WalletException) {
        val waiting = pending.toList()
        pending.clear()
        waiting.forEach { replyError(it.session, it.id, error) }
    }

    private fun syncResult(id: String, result: JsonElement): String =
        buildJsonObject {
            put("id", JsonPrimitive(id))
            put("result", result)
        }.toString()

    private fun syncError(id: String, code: Int, message: String): String =
        buildJsonObject {
            put("id", JsonPrimitive(id))
            put("error", errorObject(code, message))
        }.toString()

    private fun pendingReply(id: String): String =
        buildJsonObject {
            put("id", JsonPrimitive(id))
            put("pending", JsonPrimitive(true))
        }.toString()

    private fun errorObject(code: Int, message: String): JsonObject = buildJsonObject {
        put("code", JsonPrimitive(code))
        put("message", JsonPrimitive(message))
    }

    private fun replyResult(session: EngineSession, id: String, result: JsonElement) {
        val payload = buildJsonObject {
            put("id", JsonPrimitive(id))
            put("result", result)
        }.toString()
        deliver(session, "window.__evoWalletResolve", payload)
    }

    private fun replyError(session: EngineSession, id: String, error: Throwable) {
        val (code, message) = when (error) {
            is WalletException -> error.code to (error.message ?: "Wallet error")
            is WalletRpcException -> error.code to (error.message ?: "Network error")
            else -> -32603 to (error.message ?: "Internal wallet error")
        }
        val payload = buildJsonObject {
            put("id", JsonPrimitive(id))
            put("error", errorObject(code, message))
        }.toString()
        deliver(session, "window.__evoWalletResolve", payload)
    }

    private fun emitEvent(session: EngineSession, event: String, data: JsonElement) {
        val payload = buildJsonObject {
            put("event", JsonPrimitive(event))
            put("data", data)
        }.toString()
        deliver(session, "window.__evoWalletEvent", payload)
    }

    private fun deliver(session: EngineSession, function: String, payload: String) {
        scope.launch {
            runCatching {
                session.evaluate("$function && $function(${JSONObject.quote(payload)})")
            }
        }
    }

    // ---- JSON-RPC ---------------------------------------------------------------

    private suspend fun rpc(chain: EvmChain, method: String, params: JsonArray): JsonElement =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("jsonrpc", JsonPrimitive("2.0"))
                put("id", JsonPrimitive(1))
                put("method", JsonPrimitive(method))
                put("params", params)
            }.toString()
            val connection = (URL(chain.rpcUrl).openConnection() as? HttpURLConnection)
                ?: throw WalletRpcException("RPC URL is not http(s)")
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 20_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("User-Agent", USER_AGENT)
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.readText().orEmpty()
                if (code !in 200..299) throw WalletRpcException("RPC server returned HTTP $code")
                val root = json.parseToJsonElement(text).jsonObject
                root["error"]?.let { error ->
                    val obj = error.jsonObject
                    throw WalletRpcException(
                        obj["message"]?.jsonPrimitive?.contentOrNull ?: "RPC error",
                        obj["code"]?.jsonPrimitive?.intOrNull ?: -32603,
                    )
                }
                root["result"] ?: JsonNull
            } catch (e: WalletRpcException) {
                throw e
            } catch (e: IOException) {
                throw WalletRpcException(e.message ?: "Network error")
            } finally {
                connection.disconnect()
            }
        }

    private companion object {
        const val KEY_HOSTS = "hosts"
        const val KEY_CHAIN = "chainId"
        const val KEY_CUSTOM_CHAINS = "customChains"
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"

        val ETHEREUM = EvmChain(1, "Ethereum", "https://eth.llamarpc.com", "ETH", "https://etherscan.io")
        val BUILT_INS: List<EvmChain> = listOf(
            ETHEREUM,
            EvmChain(137, "Polygon", "https://polygon-rpc.com", "MATIC", "https://polygonscan.com"),
            EvmChain(56, "BNB Smart Chain", "https://bsc-dataseed.binance.org", "BNB", "https://bscscan.com"),
            EvmChain(42161, "Arbitrum One", "https://arb1.arbitrum.io/rpc", "ETH", "https://arbiscan.io"),
            EvmChain(8453, "Base", "https://mainnet.base.org", "ETH", "https://basescan.org"),
            EvmChain(10, "Optimism", "https://mainnet.optimism.io", "ETH", "https://optimistic.etherscan.io"),
            EvmChain(43114, "Avalanche", "https://api.avax.network/ext/bc/C/rpc", "AVAX", "https://snowtrace.io"),
        )

        /** Read-only calls forwarded to the chain's public RPC. */
        val FORWARDED_METHODS: Set<String> = setOf(
            "eth_call", "eth_getBalance", "eth_blockNumber", "eth_getTransactionCount",
            "eth_getCode", "eth_getStorageAt", "eth_gasPrice", "eth_estimateGas", "eth_feeHistory",
            "eth_getBlockByNumber", "eth_getBlockByHash", "eth_getBlockTransactionCountByNumber",
            "eth_getBlockTransactionCountByHash", "eth_getTransactionByHash",
            "eth_getTransactionByBlockHashAndIndex", "eth_getTransactionByBlockNumberAndIndex",
            "eth_getTransactionReceipt", "eth_getUncleByBlockHashAndIndex",
            "eth_getUncleByBlockNumberAndIndex", "eth_getUncleCountByBlockHash",
            "eth_getUncleCountByBlockNumber", "eth_getLogs", "eth_syncing", "eth_mining",
            "eth_hashrate", "eth_protocolVersion", "eth_sendRawTransaction",
        )
    }
}
