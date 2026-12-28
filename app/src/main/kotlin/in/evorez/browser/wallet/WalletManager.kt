package `in`.evorez.browser.wallet

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.os.Build
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.edit
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.model.hostOf
import java.io.IOException
import java.math.BigInteger
import javax.crypto.Cipher
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.Collections
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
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

/**
 * Storage partition suffix for a profile's wallet (Phase 13 isolation).
 * Normal -> "" (the pre-isolation legacy location: existing wallets stay
 * exactly where they are and are never assigned to named profiles).
 * Named -> a sanitized, hash-suffixed partition per profile id.
 * Private -> null: private tabs get no wallet at all.
 */
internal fun walletStorageSuffix(profile: ProfileKind): String? = when (profile) {
    is ProfileKind.Private -> null
    is ProfileKind.Normal -> ""
    is ProfileKind.Named -> "_named_" +
        profile.storeName.lowercase().replace(Regex("[^a-z0-9_]"), "_") +
        "_" + Integer.toHexString(profile.storeName.hashCode())
}

/**
 * Wallet partition for a tab, failing closed (pre-CI correction 1): private
 * tabs never have a wallet, the main profile keeps the legacy partition, a
 * named profile gets its own partition ONLY when the engine supports
 * separate profile stores — otherwise null, never the main profile's wallet.
 */
internal fun walletSuffixForTab(
    profileId: String,
    isPrivate: Boolean,
    profilesSupported: Boolean,
): String? = when {
    isPrivate -> null
    profileId.isEmpty() -> ""
    !profilesSupported -> null
    else -> walletStorageSuffix(ProfileKind.Named(profileId))
}

/**
 * Verifies recovery credentials without touching storage (pre-CI correction
 * 2): the phrase must be valid BIP-39 (checksum), and its derived account-0
 * address must match [expectedAddress] when one is known — the vault's
 * plaintext address, or the saved primary account. Returns the derived
 * address. Nothing is read from or written to disk here.
 */
internal fun verifyRecoveryPhrase(
    phrase: String,
    expectedAddress: String?,
): Result<String> = runCatching {
    val normalized = Bip39.normalize(phrase)
    require(Bip39.isValid(normalized)) {
        "That recovery phrase is invalid — check the words and their order"
    }
    val derived = HdWallet.mnemonicToPrivateKey(normalized)
    val address = Evm.addressOf(derived)
    derived.fill(0)
    require(
        expectedAddress == null || address.equals(expectedAddress, ignoreCase = true),
    ) { "That phrase belongs to a different wallet" }
    address
}

/** An EVM network the wallet can sign and broadcast for. */
@Serializable
data class EvmChain(
    val chainId: Long,
    val name: String,
    val rpcUrl: String,
    val symbol: String = "ETH",
    val explorerUrl: String? = null,
    /** Extra RPC endpoints tried when [rpcUrl] fails, in order. */
    val rpcUrls: List<String> = emptyList(),
    /** Test networks (Sepolia and friends) — hidden until the user opts in. */
    val testnet: Boolean = false,
) {
    fun hexChainId(): String = "0x" + chainId.toString(16)

    /** Primary endpoint first, then fallbacks, de-duplicated. */
    fun allRpcUrls(): List<String> = (listOf(rpcUrl) + rpcUrls).distinct()
}

/**
 * One account in the wallet. Derived accounts carry their BIP-44 index and
 * can sign; watch-only accounts (index -1) are address-only and never sign.
 */
@Serializable
data class WalletAccount(
    val index: Int,
    val address: String,
    val label: String = "",
    val watchOnly: Boolean = false,
)

/** A user-known ERC-20 token on a chain (imported, or added by a site). */
@Serializable
data class TokenAsset(
    val chainId: Long,
    val address: String,
    val symbol: String,
    val decimals: Int,
    val name: String = "",
    val hidden: Boolean = false,
    val spam: Boolean = false,
)

/** A watched ERC-721 (enumerable) contract for the NFTs list. */
@Serializable
data class NftContract(
    val chainId: Long,
    val address: String,
    val label: String = "",
)

/** One broadcast transaction, remembered locally for the Activity list. */
@Serializable
data class TxRecord(
    val hash: String,
    val chainId: Long,
    val from: String,
    val to: String?,
    val valueWei: String,
    val timestamp: Long,
    val status: String = "pending",
    /** Set for ERC-20 sends: how Activity should render the amount. */
    val tokenSymbol: String? = null,
    val tokenDecimals: Int = 18,
)

/** Result of probing a chain's RPC with eth_blockNumber. */
data class RpcStatus(
    val ok: Boolean,
    val latencyMs: Long? = null,
    val block: Long? = null,
    val url: String? = null,
)

/** Block-explorer page for an address, or null when the chain has no explorer. */
fun explorerAddressUrl(chain: EvmChain, address: String): String? =
    chain.explorerUrl?.trimEnd('/')?.let { "$it/address/$address" }

/** Block-explorer page for a transaction, or null when the chain has no explorer. */
fun explorerTxUrl(chain: EvmChain, hash: String): String? =
    chain.explorerUrl?.trimEnd('/')?.let { "$it/tx/$hash" }

/** A prepared legacy transaction, limits already filled from the network. */
data class PreparedTx(
    val to: String?,
    val valueWei: BigInteger,
    val data: ByteArray,
    val nonce: BigInteger,
    val gasPriceWei: BigInteger,
    val gasLimit: BigInteger,
    /** Median network gas price at prepare time (fee-gouging warning). */
    val networkGasPriceWei: BigInteger? = null,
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
        /** True for eth_sign (signs a raw hash, no EIP-191 prefix) — the sheet warns. */
        val rawHash: Boolean = false,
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

    data class WatchAsset(override val host: String, val token: TokenAsset) : WalletAction

    data class SwitchChain(override val host: String, val chain: EvmChain) : WalletAction
    data class AddChain(override val host: String, val chain: EvmChain) : WalletAction
}

/** One in-flight provider request waiting on the user. */
class PendingWalletRequest(
    val id: String,
    val session: EngineSession,
    val action: WalletAction,
) {
    /** Signing account at enqueue time; approval aborts if it changed (13b). */
    var accountAddress: String? = null

    val host: String get() = action.host
}

class WalletException(val code: Int, message: String) : Exception(message)

class WalletRpcException(message: String, val code: Int = -32603) : Exception(message)

/** A native-coin price quote (USD + INR per coin). */
data class TokenPrice(val usd: Double, val inr: Double)

/** Fee inputs for one send. [baseFeePerGas] is null on pre-1559 chains. */
data class FeeQuote(
    val baseFeePerGas: BigInteger?,
    val maxPriorityFeePerGas: BigInteger,
    val legacyGasPrice: BigInteger,
    val gasLimit: BigInteger,
) {
    /** maxFeePerGas for Slow(0) / Standard(1) / Fast(2); legacy price if no base fee. */
    fun maxFeeFor(level: Int): BigInteger {
        val base = baseFeePerGas ?: return legacyGasPrice
        val multiplier = when (level) {
            0 -> 100L
            1 -> 115L
            else -> 140L
        }
        return base.multiply(BigInteger.valueOf(multiplier))
            .divide(BigInteger.valueOf(100L))
            .add(maxPriorityFeePerGas)
    }

    /** Worst-case fee spend at [level]: gasLimit x effective gas price. */
    fun maxFeeTotal(level: Int): BigInteger = gasLimit.multiply(maxFeeFor(level))
}

/** "0x"-stripped, 64-hex left-padded address word for ABI encoding. */
internal fun abiAddressWord(address: String): String =
    Hex.encode(Hex.decode(address), prefix = false).lowercase().padStart(64, '0')

/** ERC-20 balanceOf(owner) call data. */
internal fun erc20BalanceOfData(owner: String): String =
    "0x70a08231" + abiAddressWord(owner)

/** ERC-20 transfer(to, amount) call data. */
internal fun erc20TransferData(to: String, amount: BigInteger): String =
    "0xa9059cbb" + abiAddressWord(to) +
        Hex.encode(Secp256k1.toBytes32(amount), prefix = false)

/** ERC-20 approve(spender, amount) call data. */
internal fun erc20ApproveData(spender: String, amount: BigInteger): String =
    "0x095ea7b3" + abiAddressWord(spender) +
        Hex.encode(Secp256k1.toBytes32(amount), prefix = false)

/** Decodes an ABI uint256 hex result, or null when malformed. */
internal fun abiDecodeUint(hexResult: String): BigInteger? {
    val bytes = runCatching { Hex.decode(hexResult) }.getOrNull() ?: return null
    if (bytes.isEmpty()) return null
    return BigInteger(1, bytes)
}

/** Decodes an ABI dynamic string (symbol()/name() results), or null. */
internal fun abiDecodeString(hexResult: String): String? {
    val bytes = runCatching { Hex.decode(hexResult) }.getOrNull() ?: return null
    if (bytes.size < 64) return null
    fun word(offset: Int): BigInteger = BigInteger(1, bytes.copyOfRange(offset, offset + 32))
    val offsetWord = word(0)
    if (offsetWord.bitLength() > 31) return null
    val bodyOffset = offsetWord.toInt()
    if (bodyOffset + 32 > bytes.size) return null
    val lengthWord = word(bodyOffset)
    if (lengthWord.bitLength() > 31) return null
    val length = lengthWord.toInt()
    if (length < 0 || bodyOffset + 32 + length > bytes.size) return null
    return runCatching {
        String(bytes.copyOfRange(bodyOffset + 32, bodyOffset + 32 + length), Charsets.UTF_8)
    }.getOrNull()
}

/** Base units → decimal string with at most [maxFraction] fraction digits. */
internal fun formatUnits(value: BigInteger, decimals: Int, maxFraction: Int = 6): String {
    val negative = value.signum() < 0
    val abs = value.abs()
    val scale = BigInteger.TEN.pow(decimals)
    val whole = abs.divide(scale)
    val fraction = abs.remainder(scale).toString().padStart(decimals, '0')
        .take(maxFraction).trimEnd('0')
    val sign = if (negative) "-" else ""
    return if (fraction.isEmpty()) "$sign$whole" else "$sign$whole.$fraction"
}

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
class WalletManager(
    context: Context,
    private val scope: CoroutineScope,
    /** Storage partition suffix (see [walletStorageSuffix]); "" = legacy/Normal. */
    val storageSuffix: String = "",
) {
    private val appContext = context.applicationContext
    private val vault = WalletVault(appContext, storageSuffix)
    private val prefs = appContext.getSharedPreferences("evo_wallet$storageSuffix", Context.MODE_PRIVATE)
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

    private val mutableFavorites = MutableStateFlow(
        prefs.getStringSet(KEY_FAV_CHAINS, setOf("1", "11155111"))
            ?.mapNotNull { it.toLongOrNull() }?.toSet().orEmpty(),
    )
    /** Chains pinned to the top of the Network Manager. Defaults: Ethereum + Sepolia. */
    val favoriteChains: StateFlow<Set<Long>> = mutableFavorites.asStateFlow()

    private val mutableShowTestnets = MutableStateFlow(
        prefs.getBoolean(KEY_SHOW_TESTNETS, false),
    )
    /** Whether test networks are listed in the Network Manager. */
    val showTestnets: StateFlow<Boolean> = mutableShowTestnets.asStateFlow()

    private val mutableHideBalance = MutableStateFlow(
        prefs.getBoolean(KEY_HIDE_BALANCE, false),
    )
    /** When true the dashboard masks amounts (shoulder-surfing protection). */
    val hideBalance: StateFlow<Boolean> = mutableHideBalance.asStateFlow()

    fun setHideBalance(hide: Boolean) {
        prefs.edit { putBoolean(KEY_HIDE_BALANCE, hide) }
        mutableHideBalance.value = hide
    }

    private val priceCache = mutableMapOf<String, Pair<TokenPrice, Long>>()

    private val mutableAutoLockMinutes = MutableStateFlow(
        prefs.getInt(KEY_AUTO_LOCK_MINUTES, 0),
    )
    /** Minutes of inactivity before auto-lock; 0 = never (manual lock only). */
    val autoLockMinutes: StateFlow<Int> = mutableAutoLockMinutes.asStateFlow()

    fun setAutoLockMinutes(minutes: Int) {
        prefs.edit { putInt(KEY_AUTO_LOCK_MINUTES, minutes) }
        mutableAutoLockMinutes.value = minutes
        touchActivity()
    }

    private val mutableDevMode = MutableStateFlow(
        prefs.getBoolean(KEY_DEV_MODE, false),
    )
    /** Developer mode: chain/RPC diagnostics on the wallet page. */
    val devMode: StateFlow<Boolean> = mutableDevMode.asStateFlow()

    fun setDevMode(on: Boolean) {
        prefs.edit { putBoolean(KEY_DEV_MODE, on) }
        mutableDevMode.value = on
    }

    private val mutableBiometricGate = MutableStateFlow(
        prefs.getBoolean(KEY_BIOMETRIC_GATE, false),
    )
    /**
     * App-level gate: the Settings Unlock button requires a biometric prompt
     * while this is on. The Keystore encryption of the vault is identical
     * either way — this adds a presence check in front of the UI action.
     */
    val biometricGate: StateFlow<Boolean> = mutableBiometricGate.asStateFlow()

    private val mutableAuthBound = MutableStateFlow(vault.authBound)
    /** Strong protection: vault key is authentication-bound (Android 11+). */
    val authBound: StateFlow<Boolean> = mutableAuthBound.asStateFlow()

    private val mutableVaultBroken = MutableStateFlow(vault.broken)
    /** Vault proved unreadable (invalidated key / tampering) — see UI recovery. */
    val vaultBroken: StateFlow<Boolean> = mutableVaultBroken.asStateFlow()

    /** True when a strong (Class 3) biometric is enrolled and usable (Android 11+). */
    fun strongBiometricAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val biometrics = appContext.getSystemService(BiometricManager::class.java)
            ?: return false
        return biometrics.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    /**
     * Encrypt cipher for migrating TO strong protection, or null when it
     * cannot be offered (no enrolled strong biometric, pre-Android-11, or
     * no device lock screen). The UI authorizes it via a CryptoObject prompt.
     */
    fun prepareStrongProtectionCipher(): Pair<Cipher, ByteArray>? {
        if (!strongBiometricAvailable()) return null
        return runCatching { vault.newAuthEncryptCipher() }.getOrNull()
    }

    /** Decrypt cipher for the current vault, to authorize via a biometric prompt. */
    fun newVaultDecryptCipher(): Cipher? =
        runCatching { vault.newDecryptCipher() }.getOrNull()

    /**
     * Re-encrypts the vault under the per-use auth-bound Keystore key.
     * [encryptCipher] must have been authorized by a biometric prompt.
     */
    fun enableAuthBoundProtection(encryptCipher: Cipher, iv: ByteArray): Result<Unit> =
        runCatching {
            require(mutableUnlocked.value) { "Unlock the wallet first" }
            require(strongBiometricAvailable()) {
                "Strong protection needs an enrolled strong biometric on this device"
            }
            vault.migrateToAuthBound(encryptCipher, iv).getOrThrow()
            mutableAuthBound.value = true
        }

    /**
     * Returns the vault to the standard Keystore key. [decryptCipher] must
     * have been authorized by a biometric prompt.
     */
    fun disableAuthBoundProtection(decryptCipher: Cipher): Result<Unit> = runCatching {
        require(mutableUnlocked.value) { "Unlock the wallet first" }
        vault.migrateFromAuthBound(decryptCipher).getOrThrow()
        mutableAuthBound.value = false
    }

    private val mutableAllowRawSign = MutableStateFlow(
        prefs.getBoolean(KEY_ALLOW_RAW_SIGN, false),
    )
    /** eth_sign (raw hash) is OFF unless the user enables it (Phase 13). */
    val allowRawSign: StateFlow<Boolean> = mutableAllowRawSign.asStateFlow()

    fun setAllowRawSign(on: Boolean) {
        prefs.edit { putBoolean(KEY_ALLOW_RAW_SIGN, on) }
        mutableAllowRawSign.value = on
    }

    fun setBiometricGate(on: Boolean) {
        prefs.edit { putBoolean(KEY_BIOMETRIC_GATE, on) }
        mutableBiometricGate.value = on
    }

    @Volatile
    private var lastActivityAt: Long = 0L

    private fun touchActivity() {
        lastActivityAt = System.currentTimeMillis()
    }

    private val mutableHealth = MutableStateFlow<Map<Long, RpcStatus>>(emptyMap())
    /** Last RPC probe result per chain (block height + latency). */
    val chainHealth: StateFlow<Map<Long, RpcStatus>> = mutableHealth.asStateFlow()

    private val mutableTxHistory = MutableStateFlow(loadTxHistory())
    /** Transactions broadcast from this device, newest first. Local records only. */
    val txHistory: StateFlow<List<TxRecord>> = mutableTxHistory.asStateFlow()

    private val mutableTokens = MutableStateFlow(loadTokens())
    /** User-known ERC-20 tokens: manually imported, or added via wallet_watchAsset. */
    val tokens: StateFlow<List<TokenAsset>> = mutableTokens.asStateFlow()

    fun tokensForChain(chainId: Long): List<TokenAsset> =
        mutableTokens.value.filter { it.chainId == chainId }

    /** ERC-20 balanceOf(owner) on [chainId], or null when the RPC can't answer. */
    suspend fun tokenBalance(chainId: Long, tokenAddress: String, owner: String): BigInteger? {
        val target = chains[chainId] ?: return null
        return runCatching {
            val result = rpc(target, "eth_call", buildJsonArray {
                add(buildJsonObject {
                    put("to", JsonPrimitive(tokenAddress))
                    put("data", JsonPrimitive(erc20BalanceOfData(owner)))
                })
                add(JsonPrimitive("latest"))
            })
            abiDecodeUint(result.jsonPrimitive.content)
        }.getOrNull()
    }

    /** Reads symbol()/decimals() from the contract; (symbol, decimals) or null. */
    suspend fun readTokenMetadata(chainId: Long, tokenAddress: String): Pair<String, Int>? {
        val target = chains[chainId] ?: return null
        suspend fun call(data: String): String? = runCatching {
            rpc(target, "eth_call", buildJsonArray {
                add(buildJsonObject {
                    put("to", JsonPrimitive(tokenAddress))
                    put("data", JsonPrimitive(data))
                })
                add(JsonPrimitive("latest"))
            }).jsonPrimitive.content
        }.getOrNull()
        val symbol = call("0x95d89b41")?.let { abiDecodeString(it) }
        val decimals = call("0x313ce567")?.let { abiDecodeUint(it)?.toInt() }
        return if (!symbol.isNullOrBlank() && decimals != null && decimals in 0..36) {
            symbol to decimals
        } else {
            null
        }
    }

    /** Adds or updates a token. Address is checksummed; duplicates update. */
    fun addToken(asset: TokenAsset): Result<Unit> = runCatching {
        require(Evm.isAddress(asset.address)) { "That isn't a valid token address" }
        require(asset.chainId in chains) { "Unknown network" }
        require(asset.symbol.isNotBlank()) { "Token symbol is required" }
        require(asset.decimals in 0..36) { "Decimals must be between 0 and 36" }
        val normalized = asset.copy(
            address = Evm.checksum(Hex.decode(asset.address)),
            symbol = asset.symbol.trim().take(20),
            name = asset.name.trim().take(80),
        )
        val exists = mutableTokens.value.any {
            it.chainId == normalized.chainId &&
                it.address.equals(normalized.address, ignoreCase = true)
        }
        mutableTokens.value = if (exists) {
            mutableTokens.value.map {
                if (it.chainId == normalized.chainId &&
                    it.address.equals(normalized.address, ignoreCase = true)
                ) {
                    normalized.copy(hidden = it.hidden, spam = it.spam)
                } else {
                    it
                }
            }
        } else {
            mutableTokens.value + normalized
        }
        persistTokens()
    }

    fun setTokenHidden(chainId: Long, address: String, hidden: Boolean) =
        updateToken(chainId, address) { it.copy(hidden = hidden) }

    fun setTokenSpam(chainId: Long, address: String, spam: Boolean) =
        updateToken(chainId, address) { it.copy(spam = spam) }

    fun removeToken(chainId: Long, address: String) {
        mutableTokens.value = mutableTokens.value.filterNot {
            it.chainId == chainId && it.address.equals(address, ignoreCase = true)
        }
        persistTokens()
    }

    private fun updateToken(chainId: Long, address: String, transform: (TokenAsset) -> TokenAsset) {
        mutableTokens.value = mutableTokens.value.map {
            if (it.chainId == chainId && it.address.equals(address, ignoreCase = true)) {
                transform(it)
            } else {
                it
            }
        }
        persistTokens()
    }

    private fun persistTokens() {
        prefs.edit { putString(KEY_TOKENS, json.encodeToString(mutableTokens.value)) }
    }

    private fun loadTokens(): List<TokenAsset> = runCatching {
        val text = prefs.getString(KEY_TOKENS, null) ?: return@runCatching emptyList()
        json.decodeFromString<List<TokenAsset>>(text)
    }.getOrDefault(emptyList())

    private val mutableNftContracts = MutableStateFlow(loadNftContracts())
    /** ERC-721 contracts the user watches in the Tokens screen. */
    val nftContracts: StateFlow<List<NftContract>> = mutableNftContracts.asStateFlow()

    fun addNftContract(contract: NftContract): Result<Unit> = runCatching {
        require(Evm.isAddress(contract.address)) { "That isn't a valid contract address" }
        require(contract.chainId in chains) { "Unknown network" }
        val normalized = contract.copy(
            address = Evm.checksum(Hex.decode(contract.address)),
            label = contract.label.trim().take(60),
        )
        require(mutableNftContracts.value.none {
            it.chainId == normalized.chainId &&
                it.address.equals(normalized.address, ignoreCase = true)
        }) { "This contract is already watched" }
        mutableNftContracts.value = mutableNftContracts.value + normalized
        prefs.edit { putString(KEY_NFT_CONTRACTS, json.encodeToString(mutableNftContracts.value)) }
    }

    fun removeNftContract(chainId: Long, address: String) {
        mutableNftContracts.value = mutableNftContracts.value.filterNot {
            it.chainId == chainId && it.address.equals(address, ignoreCase = true)
        }
        prefs.edit { putString(KEY_NFT_CONTRACTS, json.encodeToString(mutableNftContracts.value)) }
    }

    private fun loadNftContracts(): List<NftContract> = runCatching {
        val text = prefs.getString(KEY_NFT_CONTRACTS, null) ?: return@runCatching emptyList()
        json.decodeFromString<List<NftContract>>(text)
    }.getOrDefault(emptyList())

    /**
     * Token IDs owned by [owner] in an enumerable ERC-721 contract, capped at
     * [MAX_NFT_IDS]. Null when the contract doesn't answer enumerable calls.
     */
    suspend fun nftTokenIds(chainId: Long, contract: String, owner: String): List<BigInteger>? {
        val target = chains[chainId] ?: return null
        suspend fun callUint(data: String): BigInteger? = runCatching {
            val result = rpc(target, "eth_call", buildJsonArray {
                add(buildJsonObject {
                    put("to", JsonPrimitive(contract))
                    put("data", JsonPrimitive(data))
                })
                add(JsonPrimitive("latest"))
            })
            abiDecodeUint(result.jsonPrimitive.content)
        }.getOrNull()
        val balance = callUint(erc20BalanceOfData(owner)) ?: return null
        val count = balance.min(BigInteger.valueOf(MAX_NFT_IDS.toLong())).toInt()
        val ids = mutableListOf<BigInteger>()
        for (index in 0 until count) {
            val indexWord = Hex.encode(Secp256k1.toBytes32(BigInteger.valueOf(index.toLong())), prefix = false)
            val id = callUint("0x2f745c59" + abiAddressWord(owner) + indexWord) ?: return null
            ids.add(id)
        }
        return ids
    }

    /** "pending" / "confirmed" / "failed" from the chain receipt, best effort. */
    suspend fun txStatus(chainId: Long, hash: String): String {
        val target = chains[chainId] ?: return "pending"
        return runCatching {
            val receipt = rpc(
                target, "eth_getTransactionReceipt",
                buildJsonArray { add(JsonPrimitive(hash)) },
            )
            if (receipt is JsonNull) {
                "pending"
            } else if (receipt.jsonObject["status"]?.jsonPrimitive?.content == "0x1") {
                "confirmed"
            } else {
                "failed"
            }
        }.getOrDefault("pending")
    }

    fun updateTxStatus(chainId: Long, hash: String, status: String) {
        val updated = mutableTxHistory.value.map {
            if (it.chainId == chainId && it.hash == hash) it.copy(status = status) else it
        }
        if (updated != mutableTxHistory.value) {
            mutableTxHistory.value = updated
            prefs.edit { putString(KEY_TX_HISTORY, json.encodeToString(updated)) }
        }
    }

    /** Pages that have talked to the provider; used to fan out chainChanged. */
    private val sessions: MutableSet<EngineSession> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<EngineSession, Boolean>()))

    // ---- Accounts -----------------------------------------------------------

    private val mutableAccounts = MutableStateFlow(initialAccounts())
    /** Every account: derived signers plus watch-only addresses. */
    val accounts: StateFlow<List<WalletAccount>> = mutableAccounts.asStateFlow()

    private val mutableActiveAccount = MutableStateFlow(initialActiveAccount())
    /** The account the dashboard, bridge and signer currently act as. */
    val activeAccount: StateFlow<WalletAccount?> = mutableActiveAccount.asStateFlow()

    private val mutableCanDerive = MutableStateFlow(vault.hasMnemonic)
    /** True when sibling accounts can be derived (vault v2 phrase wallets). */
    val canDerive: StateFlow<Boolean> = mutableCanDerive.asStateFlow()

    init {
        mutableAddress.value = mutableActiveAccount.value?.address ?: vault.address
        scope.launch {
            while (true) {
                delay(AUTO_LOCK_CHECK_MS)
                val minutes = mutableAutoLockMinutes.value
                if (minutes > 0 && mutableUnlocked.value &&
                    System.currentTimeMillis() - lastActivityAt >= minutes * 60_000L
                ) {
                    lock()
                }
            }
        }
    }

    private fun initialAccounts(): List<WalletAccount> {
        val stored = loadAccounts()
        val vaultAddress = vault.address ?: return stored
        if (stored.any { it.address.equals(vaultAddress, ignoreCase = true) }) return stored
        return listOf(WalletAccount(index = 0, address = vaultAddress)) + stored
    }

    private fun initialActiveAccount(): WalletAccount? {
        val list = mutableAccounts.value
        val saved = prefs.getString(KEY_ACTIVE_ACCOUNT, null)
        return list.firstOrNull { it.address.equals(saved, ignoreCase = true) }
            ?: list.firstOrNull { !it.watchOnly }
            ?: list.firstOrNull()
    }

    private fun loadAccounts(): List<WalletAccount> = runCatching {
        val text = prefs.getString(KEY_ACCOUNTS, null) ?: return@runCatching emptyList()
        json.decodeFromString<List<WalletAccount>>(text)
    }.getOrDefault(emptyList())

    private fun persistAccounts() {
        prefs.edit { putString(KEY_ACCOUNTS, json.encodeToString(mutableAccounts.value)) }
    }

    /** Address dApps may use — never a watch-only account's. */
    fun signingAddress(): String? =
        mutableActiveAccount.value?.takeIf { !it.watchOnly }?.address

    /** Makes [address] active; re-derives the session key while unlocked. */
    fun switchAccount(address: String): Result<Unit> = runCatching {
        val target = mutableAccounts.value.firstOrNull {
            it.address.equals(address, ignoreCase = true)
        } ?: throw IllegalArgumentException("Unknown account")
        var newKey: ByteArray? = null
        if (mutableUnlocked.value && !target.watchOnly) {
            newKey = if (target.index == 0) {
                sessionMnemonic?.let { HdWallet.mnemonicToPrivateKey(it) } ?: vault.load()
            } else {
                val mnemonic = sessionMnemonic ?: vault.loadMnemonic()
                    ?: throw IllegalStateException(
                        "This account's recovery phrase isn't stored on this device",
                    )
                HdWallet.mnemonicToPrivateKey(mnemonic, target.index)
            }
            if (newKey == null || Evm.addressOf(newKey) != target.address) {
                newKey?.fill(0)
                throw IllegalStateException("Could not derive this account's key")
            }
        }
        sessionKey?.fill(0)
        sessionKey = newKey
        mutableActiveAccount.value = target
        mutableAddress.value = target.address
        prefs.edit { putString(KEY_ACTIVE_ACCOUNT, target.address) }
        broadcastAccountsChanged()
    }

    /** Derives the next sibling account (needs a stored phrase, see vault v2). */
    fun addDerivedAccount(): Result<WalletAccount> = runCatching {
        require(mutableCreated.value) { "Create a wallet first" }
        require(mutableUnlocked.value) { "Unlock the wallet first" }
        require(mutableCanDerive.value) {
            "This wallet has no stored recovery phrase — use the upgrade option below"
        }
        val mnemonic = sessionMnemonic ?: vault.loadMnemonic()
            ?: throw IllegalStateException("Recovery phrase unavailable")
        val nextIndex = (mutableAccounts.value.filter { !it.watchOnly }
            .maxOfOrNull { it.index } ?: -1) + 1
        val key = HdWallet.mnemonicToPrivateKey(mnemonic, nextIndex)
        val address = Evm.addressOf(key)
        key.fill(0)
        val account = WalletAccount(index = nextIndex, address = address)
        mutableAccounts.value = mutableAccounts.value + account
        persistAccounts()
        account
    }

    /** Adds an address-only account that can never sign. */
    fun addWatchAccount(addressText: String, label: String): Result<WalletAccount> = runCatching {
        val trimmed = addressText.trim()
        require(Evm.isAddress(trimmed)) { "That isn't a valid Ethereum address" }
        val checksummed = Evm.checksum(Hex.decode(trimmed))
        require(mutableAccounts.value.none { it.address.equals(checksummed, ignoreCase = true) }) {
            "This account is already in the wallet"
        }
        val account = WalletAccount(
            index = -1,
            address = checksummed,
            label = label.trim().take(40),
            watchOnly = true,
        )
        mutableAccounts.value = mutableAccounts.value + account
        persistAccounts()
        account
    }

    fun renameAccount(address: String, label: String) {
        val updated = mutableAccounts.value.map { account ->
            if (account.address.equals(address, ignoreCase = true)) {
                account.copy(label = label.trim().take(40))
            } else {
                account
            }
        }
        mutableAccounts.value = updated
        updated.firstOrNull { it.address.equals(address, ignoreCase = true) }?.let { renamed ->
            if (mutableActiveAccount.value?.address.equals(address, ignoreCase = true)) {
                mutableActiveAccount.value = renamed
            }
        }
        persistAccounts()
    }

    /** Removes a non-primary account. The vault account (index 0) is refused. */
    fun removeAccount(address: String): Result<Unit> = runCatching {
        val target = mutableAccounts.value.firstOrNull {
            it.address.equals(address, ignoreCase = true)
        } ?: throw IllegalArgumentException("Unknown account")
        require(mutableAccounts.value.size > 1) { "Keep at least one account" }
        require(target.watchOnly || target.index != 0) {
            "Your main wallet account can't be removed — remove the wallet instead"
        }
        require(mutableActiveAccount.value?.address?.equals(address, ignoreCase = true) != true) {
            "Switch to another account first"
        }
        mutableAccounts.value = mutableAccounts.value.filterNot {
            it.address.equals(address, ignoreCase = true)
        }
        persistAccounts()
    }

    /**
     * Upgrades a v1 wallet: stores the phrase after proving it derives the
     * vault's account 0, which enables sibling accounts without touching keys.
     */
    fun upgradeWithMnemonic(text: String): Result<Unit> = runCatching {
        require(!vault.authBound) {
            "Turn off strong protection before upgrading this wallet with a recovery phrase"
        }
        val normalized = Bip39.normalize(text)
        require(Bip39.isValid(normalized)) {
            "That recovery phrase is invalid — check the words and their order"
        }
        val derived = HdWallet.mnemonicToPrivateKey(normalized)
        val matches = Evm.addressOf(derived).equals(vault.address, ignoreCase = true)
        derived.fill(0)
        require(matches) { "That phrase doesn't belong to this wallet" }
        vault.storeMnemonic(normalized)
        mutableCanDerive.value = true
    }

    /**
     * Sanitized diagnostics for support reports: chain/RPC health, account
     * labels+addresses, token symbols and transaction hashes/statuses.
     * Never includes keys, phrases, signatures or request payloads.
     */
    fun diagnosticsJson(): String = buildJsonObject {
        put("wallet", JsonPrimitive("Evo Wallet 0.6.0-legacy.1"))
        put("currentChainId", JsonPrimitive(mutableChain.value.chainId))
        put("strongProtection", JsonPrimitive(mutableAuthBound.value))
        // Pre-CI correction 4: unaudited custom crypto blocks production release.
        put("customCryptoAudited", JsonPrimitive(false))
        put("productionReleaseBlocked", JsonPrimitive(true))
        put("chains", buildJsonArray {
            allChains().forEach { chainInfo ->
                add(buildJsonObject {
                    put("chainId", JsonPrimitive(chainInfo.chainId))
                    put("name", JsonPrimitive(chainInfo.name))
                    put("testnet", JsonPrimitive(chainInfo.testnet))
                    put("rpcHost", JsonPrimitive(hostOf(chainInfo.rpcUrl) ?: chainInfo.rpcUrl))
                    put("rpcFallbacks", JsonPrimitive(chainInfo.rpcUrls.size))
                    mutableHealth.value[chainInfo.chainId]?.let { status ->
                        put("rpcOk", JsonPrimitive(status.ok))
                        status.block?.let { put("block", JsonPrimitive(it)) }
                        status.latencyMs?.let { put("latencyMs", JsonPrimitive(it)) }
                    }
                })
            }
        })
        put("accounts", buildJsonArray {
            mutableAccounts.value.forEach { account ->
                add(buildJsonObject {
                    put("label", JsonPrimitive(account.label))
                    put("address", JsonPrimitive(account.address))
                    put("watchOnly", JsonPrimitive(account.watchOnly))
                    put("index", JsonPrimitive(account.index))
                })
            }
        })
        put("tokens", buildJsonArray {
            mutableTokens.value.forEach { token ->
                add(buildJsonObject {
                    put("chainId", JsonPrimitive(token.chainId))
                    put("symbol", JsonPrimitive(token.symbol))
                    put("address", JsonPrimitive(token.address))
                })
            }
        })
        put("transactions", buildJsonArray {
            mutableTxHistory.value.forEach { record ->
                add(buildJsonObject {
                    put("hash", JsonPrimitive(record.hash))
                    put("chainId", JsonPrimitive(record.chainId))
                    put("status", JsonPrimitive(record.status))
                })
            }
        })
    }.toString()

    /** Stored recovery phrase for the backup flow; only while unlocked. */
    fun recoveryPhrase(): String? =
        if (!mutableUnlocked.value) null else sessionMnemonic ?: vault.loadMnemonic()

    private fun broadcastAccountsChanged() {
        val approved = mutableHosts.value
        val payload = buildJsonArray {
            signingAddress()?.let { add(JsonPrimitive(it)) }
        }
        val snapshot = synchronized(sessions) { sessions.toList() }
        snapshot.filter { hostOf(it.state.value.url) in approved }
            .forEach { emitEvent(it, "accountsChanged", payload) }
    }

    /** Provider requests waiting for the user, oldest first. */
    val pending = mutableStateListOf<PendingWalletRequest>()

    @Volatile
    private var sessionKey: ByteArray? = null
    /** Phrase of the unlocked session (memory only; cleared on lock). Lets
     *  account switching/derivation work without re-reading the vault, which
     *  per-use auth-bound keys cannot do outside a biometric prompt. */
    private var sessionMnemonic: String? = null

    // ---- Balances and prices (dashboard) -----------------------------------

    /** Native balance of [address] on [chainId] in wei, or null if the RPC failed. */
    suspend fun nativeBalanceWei(chainId: Long, address: String): BigInteger? {
        val target = chains[chainId] ?: return null
        return runCatching {
            parseUint(
                rpc(target, "eth_getBalance", buildJsonArray {
                    add(JsonPrimitive(address))
                    add(JsonPrimitive("latest"))
                }),
            )
        }.getOrNull()
    }

    /**
     * USD + INR price of a chain's native coin from CoinGecko's free public
     * API (no key; answers cached for two minutes to respect rate limits).
     * Null when the chain has no mapping or the call fails — the dashboard
     * then shows the coin amount without a fiat estimate.
     */
    suspend fun nativePrice(chainId: Long): TokenPrice? {
        val coinId = COINGECKO_IDS[chainId] ?: return null
        priceCache[coinId]?.let { (price, at) ->
            if (System.currentTimeMillis() - at < PRICE_CACHE_MS) return price
        }
        val fetched = withContext(Dispatchers.IO) {
            runCatching {
                val connection = (
                    URL("https://api.coingecko.com/api/v3/simple/price?ids=$coinId&vs_currencies=usd,inr")
                        .openConnection() as? HttpURLConnection
                    ) ?: return@runCatching null
                try {
                    connection.connectTimeout = 8_000
                    connection.readTimeout = 10_000
                    connection.setRequestProperty("User-Agent", USER_AGENT)
                    if (connection.responseCode !in 200..299) return@runCatching null
                    val text = connection.inputStream.bufferedReader().readText()
                    val obj = json.parseToJsonElement(text).jsonObject[coinId]?.jsonObject
                        ?: return@runCatching null
                    val usd = obj["usd"]?.jsonPrimitive?.content?.toDoubleOrNull()
                        ?: return@runCatching null
                    val inr = obj["inr"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: usd
                    TokenPrice(usd, inr)
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()
        }
        if (fetched != null) priceCache[coinId] = fetched to System.currentTimeMillis()
        return fetched
    }

    // ---- Sending (user-confirmed in the Send screen) ------------------------

    /**
     * Prepares fee inputs for a send: priority fee, base fee (when the chain
     * has one), legacy gas price and an estimated gas limit. Returns null
     * when the gas limit can't be estimated (the UI then blocks the send).
     */
    suspend fun feeQuote(
        chainId: Long,
        from: String,
        to: String?,
        valueWei: BigInteger,
        dataHex: String,
    ): FeeQuote? {
        val target = chains[chainId] ?: return null
        val priority = runCatching {
            parseUint(rpc(target, "eth_maxPriorityFeePerGas", JsonArray(emptyList())))
        }.getOrElse { BigInteger.valueOf(1_500_000_000L) }
        val baseFee = runCatching {
            val block = rpc(
                target, "eth_getBlockByNumber",
                buildJsonArray {
                    add(JsonPrimitive("latest"))
                    add(JsonPrimitive(false))
                },
            ).jsonObject
            block["baseFeePerGas"]?.let { parseUint(it) }
        }.getOrNull()
        val legacy = runCatching {
            parseUint(rpc(target, "eth_gasPrice", JsonArray(emptyList())))
        }.getOrElse { priority }
        val estimate = runCatching {
            parseUint(
                rpc(target, "eth_estimateGas", buildJsonArray {
                    add(buildJsonObject {
                        put("from", JsonPrimitive(from))
                        if (to != null) put("to", JsonPrimitive(to))
                        put("value", JsonPrimitive("0x" + valueWei.toString(16)))
                        put("data", JsonPrimitive(dataHex))
                    })
                }),
            )
        }.getOrNull()
        val gasLimit = estimate?.takeIf { it.signum() > 0 }
            ?: if (to != null && dataHex == "0x") {
                BigInteger.valueOf(21_000)
            } else {
                return null
            }
        return FeeQuote(baseFee, priority, legacy, gasLimit)
    }

    /**
     * Signs and broadcasts a transaction the user just confirmed in the Send
     * screen. EIP-1559 when [maxFeePerGas] is set, legacy EIP-155 otherwise.
     * Records the broadcast locally and returns its hash.
     */
    suspend fun sendPrepared(
        chainId: Long,
        to: String?,
        valueWei: BigInteger,
        dataHex: String,
        maxFeePerGas: BigInteger?,
        maxPriorityFeePerGas: BigInteger,
        legacyGasPrice: BigInteger,
        gasLimit: BigInteger,
        tokenSymbol: String? = null,
        tokenDecimals: Int = 18,
    ): Result<String> = runCatching {
        requireUsableKey()
        val target = chains[chainId] ?: throw IllegalArgumentException("Unknown network")
        val from = currentAddress()
        val nonce = parseUint(
            rpc(target, "eth_getTransactionCount", buildJsonArray {
                add(JsonPrimitive(from))
                add(JsonPrimitive("pending"))
            }),
        )
        val data = Hex.decode(dataHex)
        val toBytes = to?.let { Hex.decode(it) }
        val raw = withContext(Dispatchers.Default) {
            val key = currentKey()
            if (maxFeePerGas != null) {
                TxSigner.signedRaw1559(
                    key,
                    UnsignedTx1559(
                        chainId = chainId,
                        nonce = nonce,
                        maxPriorityFeePerGas = maxPriorityFeePerGas,
                        maxFeePerGas = maxFeePerGas,
                        gasLimit = gasLimit,
                        to = toBytes,
                        value = valueWei,
                        data = data,
                    ),
                )
            } else {
                TxSigner.signedRaw(
                    key,
                    UnsignedTx(nonce, legacyGasPrice, gasLimit, toBytes, valueWei, data, chainId),
                )
            }
        }
        val hash = rpc(
            target, "eth_sendRawTransaction",
            buildJsonArray { add(JsonPrimitive(raw)) },
        ).jsonPrimitive.content
        verifyBroadcastHash(raw, hash)
        recordTx(
            TxRecord(
                hash = hash,
                chainId = chainId,
                from = from,
                to = to,
                valueWei = valueWei.toString(),
                timestamp = System.currentTimeMillis(),
                tokenSymbol = tokenSymbol,
                tokenDecimals = tokenDecimals,
            ),
        )
        hash
    }

    /** Sends [amountBaseUnits] of [token] to [to] at the quoted fee level. */
    suspend fun sendToken(
        chainId: Long,
        token: TokenAsset,
        to: String,
        amountBaseUnits: BigInteger,
        fee: FeeQuote,
        level: Int,
    ): Result<String> = sendPrepared(
        chainId = chainId,
        to = token.address,
        valueWei = BigInteger.ZERO,
        dataHex = erc20TransferData(to, amountBaseUnits),
        maxFeePerGas = if (fee.baseFeePerGas != null) fee.maxFeeFor(level) else null,
        maxPriorityFeePerGas = fee.maxPriorityFeePerGas,
        legacyGasPrice = fee.legacyGasPrice,
        gasLimit = fee.gasLimit,
        tokenSymbol = token.symbol,
        tokenDecimals = token.decimals,
    )

    // ---- Key lifecycle ----------------------------------------------------

    fun newMnemonic(): String {
        val entropy = ByteArray(16)
        SecureRandom().nextBytes(entropy)
        return Bip39.mnemonicFromEntropy(entropy)
    }

    fun createFromMnemonic(mnemonic: String): Result<String> = runCatching {
        val normalized = Bip39.normalize(mnemonic)
        require(Bip39.isValid(normalized)) { "That recovery phrase is invalid — check the words and their order" }
        storeKey(HdWallet.mnemonicToPrivateKey(normalized), mnemonic = normalized)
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
        val active = mutableActiveAccount.value
        if (active?.watchOnly == true) {
            // Nothing to decrypt: a watch-only account holds no key.
            mutableUnlocked.value = true
            touchActivity()
            return true
        }
        // Per-use auth-bound vaults cannot decrypt without a
        // prompt-authorized cipher; the UI uses unlockWithCipher for those.
        if (vault.authBound) return false
        val loaded = vault.loadAll() ?: run {
            mutableVaultBroken.value = vault.broken
            return false
        }
        return finishUnlock(loaded.first, loaded.second)
    }

    /** Unlocks a strong-protection vault with a prompt-authorized cipher. */
    fun unlockWithCipher(cipher: Cipher): Boolean {
        val active = mutableActiveAccount.value
        if (active?.watchOnly == true) {
            mutableUnlocked.value = true
            touchActivity()
            return true
        }
        val loaded = vault.loadAllWithCipher(cipher) ?: run {
            mutableVaultBroken.value = vault.broken
            return false
        }
        return finishUnlock(loaded.first, loaded.second)
    }

    private fun finishUnlock(key: ByteArray, mnemonic: String?): Boolean {
        if (Evm.addressOf(key) != vault.address) {
            key.fill(0)
            return false
        }
        val active = mutableActiveAccount.value
        if (active != null && active.index > 0) {
            if (mnemonic == null) {
                key.fill(0)
                return false
            }
            val derived = HdWallet.mnemonicToPrivateKey(mnemonic, active.index)
            key.fill(0)
            if (Evm.addressOf(derived) != active.address) {
                derived.fill(0)
                return false
            }
            sessionKey = derived
            sessionMnemonic = mnemonic
        } else {
            sessionKey = key
        }
        sessionMnemonic = mnemonic
        mutableUnlocked.value = true
        touchActivity()
        return true
    }

    /**
     * Non-destructive recovery for a broken vault (pre-CI correction 2): the
     * phrase and its derived address are verified BEFORE anything on disk
     * changes; the broken file is backed up, rewritten from the verified
     * credentials, and must then unlock — otherwise the backup is restored.
     * Accounts, permissions and history (prefs) are never touched.
     */
    fun recoverBrokenVault(phrase: String): Result<Unit> = runCatching {
        require(vault.broken || mutableVaultBroken.value) {
            "This wallet is readable — use normal unlock instead"
        }
        val expected = vault.address
            ?: mutableAccounts.value.firstOrNull { it.index == 0 }?.address
        verifyRecoveryPhrase(phrase, expected).getOrThrow()
        val normalized = Bip39.normalize(phrase)
        val keyBytes = HdWallet.mnemonicToPrivateKey(normalized)
        try {
            vault.restoreFromRecovery(keyBytes, normalized).getOrThrow()
        } finally {
            keyBytes.fill(0)
        }
        mutableVaultBroken.value = false
        mutableAuthBound.value = false
        mutableCanDerive.value = true
        if (!unlock()) {
            vault.rollbackRecovery()
            mutableVaultBroken.value = true
            throw IllegalStateException(
                "The restored wallet could not be unlocked — previous data restored",
            )
        }
    }

    fun lock() {
        sessionKey?.fill(0)
        sessionKey = null
        sessionMnemonic = null
        mutableUnlocked.value = false
        // Locked = no live provider sessions: tell approved pages the account
        // is gone, then forget every session (13b). Pages re-register on
        // their next request after the next unlock.
        val approved = mutableHosts.value
        val snapshot = synchronized(sessions) { sessions.toList() }
        snapshot.filter { hostOf(it.state.value.url) in approved }
            .forEach { emitEvent(it, "accountsChanged", buildJsonArray {}) }
        synchronized(sessions) { sessions.clear() }
        drainPending(WalletException(-32000, "Wallet was locked"))
    }

    fun removeWallet() {
        sessionKey?.fill(0)
        sessionKey = null
        sessionMnemonic = null
        drainPending(WalletException(-32000, "Wallet was removed"))
        vault.delete()
        prefs.edit { clear() }
        chains = BUILT_INS.associateBy { it.chainId }
        mutableCreated.value = false
        mutableUnlocked.value = false
        mutableAddress.value = null
        mutableHosts.value = emptySet()
        mutableChain.value = ETHEREUM
        mutableFavorites.value = setOf(1L, SEPOLIA_CHAIN_ID)
        mutableShowTestnets.value = false
        mutableHealth.value = emptyMap()
        mutableTxHistory.value = emptyList()
        mutableHideBalance.value = false
        mutableAccounts.value = emptyList()
        mutableActiveAccount.value = null
        mutableCanDerive.value = false
        mutableTokens.value = emptyList()
        mutableAutoLockMinutes.value = 0
        mutableBiometricGate.value = false
        mutableNftContracts.value = emptyList()
        mutableDevMode.value = false
        mutableAllowRawSign.value = false
        mutableAuthBound.value = false
        mutableVaultBroken.value = false
        verifiedChainUrls.clear()
    }

    fun disconnect(host: String) {
        val updated = mutableHosts.value - host
        prefs.edit { putStringSet(KEY_HOSTS, updated) }
        mutableHosts.value = updated
    }

    fun disconnectAll() {
        prefs.edit { remove(KEY_HOSTS) }
        mutableHosts.value = emptySet()
    }

    private fun storeKey(privateKey: ByteArray, mnemonic: String? = null): String {
        vault.store(privateKey, mnemonic)
        if (mnemonic != null) {
            mutableCanDerive.value = true
        }
        sessionKey = privateKey.copyOf()
        sessionMnemonic = mnemonic
        privateKey.fill(0)
        val primary = WalletAccount(index = 0, address = vault.address.orEmpty())
        mutableAccounts.value = listOf(primary)
        mutableActiveAccount.value = primary
        prefs.edit {
            putString(KEY_ACCOUNTS, json.encodeToString(mutableAccounts.value))
            putString(KEY_ACTIVE_ACCOUNT, primary.address)
        }
        mutableCreated.value = true
        mutableUnlocked.value = true
        mutableAddress.value = vault.address
        return vault.address ?: throw IllegalStateException("Wallet was not stored")
    }

    private fun requireUsableKey() {
        if (!mutableCreated.value) {
            throw WalletException(
                -32000,
                "No Evo Wallet yet. Create one in Settings > Wallet, then reload this page.",
            )
        }
        if (mutableActiveAccount.value?.watchOnly == true) {
            throw WalletException(
                -32000,
                "The active account is watch-only and can't sign. " +
                    "Switch to a wallet account in Settings > Wallet.",
            )
        }
        if (sessionKey == null) {
            throw WalletException(
                -32000,
                "Evo Wallet is locked. Unlock it in Settings > Wallet, then try again.",
            )
        }
    }

    private fun currentKey(): ByteArray = sessionKey ?: throw WalletException(
        -32000,
        "Evo Wallet is locked. Unlock it in Settings > Wallet, then try again.",
    )

    private fun currentAddress(): String = signingAddress()
        ?: throw WalletException(
            -32000,
            if (mutableActiveAccount.value?.watchOnly == true) {
                "The active account is watch-only and can't sign. " +
                    "Switch to a wallet account in Settings > Wallet."
            } else {
                "No Evo Wallet yet. Create one in Settings > Wallet."
            },
        )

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
        registerSession(session)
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
            "web3_clientVersion" -> syncResult(id, JsonPrimitive("EVO-Wallet/0.6.0-legacy.1"))
            "net_version" -> syncResult(id, JsonPrimitive(chain.chainId.toString()))
            "eth_accounts" -> syncResult(
                id,
                buildJsonArray {
                    val address = signingAddress()
                    if (address != null && mutableUnlocked.value &&
                        host in mutableHosts.value
                    ) {
                        add(JsonPrimitive(address))
                    }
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
            "wallet_revokePermissions" -> {
                if (host in mutableHosts.value) {
                    disconnect(host)
                    emitEvent(session, "accountsChanged", buildJsonArray {})
                }
                syncResult(id, JsonNull)
            }
            "wallet_watchAsset" -> {
                requireUsableKey()
                val requestObject = params.firstOrNull()?.jsonObject
                    ?: throw WalletException(-32602, "Missing asset parameters")
                val type = requestObject["type"]?.jsonPrimitive?.contentOrNull
                if (type != null && type != "ERC20") {
                    throw WalletException(-32602, "Evo Wallet can only add ERC-20 tokens")
                }
                val options = requestObject["options"]?.jsonObject
                    ?: throw WalletException(-32602, "Missing asset options")
                val address = options["address"]?.jsonPrimitive?.contentOrNull
                    ?: throw WalletException(-32602, "Missing token address")
                if (!Evm.isAddress(address)) {
                    throw WalletException(-32602, "Invalid token address")
                }
                val decimalsNode = options["decimals"]?.jsonPrimitive
                val token = TokenAsset(
                    chainId = chain.chainId,
                    address = Evm.checksum(Hex.decode(address)),
                    symbol = options["symbol"]?.jsonPrimitive?.contentOrNull ?: "TOKEN",
                    decimals = decimalsNode?.intOrNull
                        ?: decimalsNode?.content?.toIntOrNull() ?: 18,
                    name = options["name"]?.jsonPrimitive?.contentOrNull ?: "",
                )
                enqueue(PendingWalletRequest(id, session, WalletAction.WatchAsset(host, token)))
            }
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
                if (method == "eth_sign" && !mutableAllowRawSign.value) {
                    throw WalletException(
                        -32000,
                        "Raw hash signing (eth_sign) is disabled. Enable it in " +
                            "Settings > Wallet > Security only for sites you fully trust.",
                    )
                }
                val (message, requestedAddress) = signMessageParams(params)
                requireRequestedAccount(requestedAddress)
                val text = messageText(message)
                val digest = if (method == "eth_sign") {
                    Hex.decode(message)
                } else {
                    Evm.personalDigest(messageBytes(message))
                }
                enqueue(
                    PendingWalletRequest(
                        id, session,
                        WalletAction.SignMessage(host, text, digest, rawHash = method == "eth_sign"),
                    ),
                )
            }
            "eth_signTypedData", "eth_signTypedData_v1", "eth_signTypedData_v2",
            "eth_signTypedData_v3" -> syncError(
                id, -32601,
                "Evo Wallet supports eth_signTypedData_v4 only",
            )
            "eth_signTypedData_v4" -> {
                requireUsableKey()
                requireRequestedAccount(
                    params.getOrNull(0)?.jsonPrimitive?.contentOrNull
                        ?.takeIf { Evm.isAddress(it) },
                )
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
                if (known.chainId == chain.chainId) {
                    syncResult(id, JsonNull)
                } else {
                    enqueue(PendingWalletRequest(id, session, WalletAction.SwitchChain(host, known)))
                }
            }
            "wallet_addEthereumChain" -> {
                // Adding is not switching: an already-known chain is a
                // successful no-op, and an approved add only stores the
                // network. The active chain changes solely through an
                // explicit wallet_switchEthereumChain approval (or the
                // user in Settings) — never silently from an add request.
                if (chainIdOf(params)?.let { chains[it] } != null) {
                    syncResult(id, JsonNull)
                } else {
                    val newChain = parseNewChain(params)
                    enqueue(PendingWalletRequest(id, session, WalletAction.AddChain(host, newChain)))
                }
            }
            "eth_subscribe", "eth_unsubscribe" -> syncError(
                id, -32601, "Subscriptions are not supported by Evo Wallet",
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
        touchActivity()
        // The page may have navigated while the sheet was up: never sign for a
        // host other than the one that asked. (Tab close is handled eagerly by
        // invalidateSession; this covers in-page navigation to another host.)
        val nowHost = hostOf(request.session.state.value.url).orEmpty()
        if (nowHost != request.host) {
            replyError(
                request.session, request.id,
                WalletException(4900, "The page changed since this request was made"),
            )
            return
        }
        // The signing account must be the one the request was made under:
        // switching accounts while the sheet is up must never silently
        // retarget a signature to the new account.
        val expectedAccount = request.accountAddress
        if (expectedAccount != null &&
            !expectedAccount.equals(signingAddress(), ignoreCase = true)
        ) {
            replyError(
                request.session, request.id,
                WalletException(4900, "The active account changed since this request was made"),
            )
            return
        }
        scope.launch {
            try {
                completeApproved(request)
            } catch (e: Exception) {
                replyError(request.session, request.id, e)
            }
        }
    }

    /**
     * Drops every pending request belonging to [session] (its tab closed or was
     * released). The waiting page promise rejects with 4900 (disconnected).
     * Called by the browser when a session is destroyed.
     */
    fun invalidateSession(session: EngineSession) {
        val mine = pending.filter { it.session === session }
        if (mine.isEmpty()) return
        pending.removeAll(mine)
        mine.forEach {
            replyError(it.session, it.id, WalletException(4900, "The requesting page is gone"))
        }
    }

    fun reject(request: PendingWalletRequest) {
        if (!pending.remove(request)) return
        if (request.action is WalletAction.WatchAsset) {
            // EIP-747: declining to add an asset resolves false, not an error.
            replyResult(request.session, request.id, JsonPrimitive(false))
            return
        }
        replyError(request.session, request.id, WalletException(4001, "User rejected the request"))
    }

    private suspend fun completeApproved(request: PendingWalletRequest) {
        when (val action = request.action) {
            is WalletAction.Connect -> {
                requireUsableKey()
                approveHost(action.host)
                val address = currentAddress()
                broadcastAccountsChanged()
                replyResult(request.session, request.id, buildJsonArray { add(JsonPrimitive(address)) })
            }
            is WalletAction.SignMessage -> {
                val signature = withContext(Dispatchers.Default) { Evm.signHash(currentKey(), action.digest) }
                replyResult(
                    request.session, request.id,
                    JsonPrimitive(verifiedSignatureHex(action.digest, signature)),
                )
            }
            is WalletAction.SignTypedData -> {
                val signature = withContext(Dispatchers.Default) { Evm.signHash(currentKey(), action.digest) }
                replyResult(
                    request.session, request.id,
                    JsonPrimitive(verifiedSignatureHex(action.digest, signature)),
                )
            }
            is WalletAction.SendTransaction -> {
                val raw = withContext(Dispatchers.Default) {
                    TxSigner.signedRaw(currentKey(), action.tx.unsigned(action.chain.chainId))
                }
                val hash = rpc(
                    action.chain, "eth_sendRawTransaction",
                    buildJsonArray { add(JsonPrimitive(raw)) },
                )
                val hashText = hash.jsonPrimitive.contentOrNull
                verifyBroadcastHash(raw, hashText)
                if (hashText != null) {
                    recordTx(
                        TxRecord(
                            hash = hashText,
                            chainId = action.chain.chainId,
                            from = currentAddress(),
                            to = action.tx.to,
                            valueWei = action.tx.valueWei.toString(),
                            timestamp = System.currentTimeMillis(),
                        ),
                    )
                }
                replyResult(request.session, request.id, hash)
            }
            is WalletAction.WatchAsset -> {
                addToken(action.token).fold(
                    onSuccess = {
                        replyResult(request.session, request.id, JsonPrimitive(true))
                    },
                    onFailure = {
                        replyError(
                            request.session, request.id,
                            WalletException(
                                -32602,
                                it.message ?: "Could not add the token",
                            ),
                        )
                    },
                )
            }
            is WalletAction.SwitchChain -> {
                setCurrentChain(action.chain)
                broadcastChainChanged(action.chain)
                replyResult(request.session, request.id, JsonNull)
            }
            is WalletAction.AddChain -> {
                // Store only: adding a network must never move the user to
                // it (and therefore must not emit chainChanged).
                storeCustomChain(action.chain)
                replyResult(request.session, request.id, JsonNull)
            }
        }
    }

    // ---- Transactions ---------------------------------------------------------

    private suspend fun prepareTx(obj: JsonObject): PreparedTx {
        val chain = mutableChain.value
        val address = currentAddress()
        val fromText = (obj["from"] as? JsonPrimitive)?.contentOrNull
            ?.takeIf { Evm.isAddress(it) }
        if (fromText != null && !fromText.equals(address, ignoreCase = true)) {
            throw WalletException(
                -32602,
                "This transaction sends from a different account than the active " +
                    "Evo Wallet account. Switch accounts in Settings > Wallet, " +
                    "then try again.",
            )
        }
        obj["chainId"]?.let { requested ->
            val wanted = parseUint(requested)
            if (wanted != BigInteger.valueOf(chain.chainId)) {
                throw WalletException(
                    -32602,
                    "This transaction is for chain $wanted, but Evo Wallet is on " +
                        "${chain.name} (chain ${chain.chainId}). Switch networks, " +
                        "then try again.",
                )
            }
        }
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
        // If the site set the price, also note the network's own price so the
        // sheet can warn when the site's price is far above it.
        val networkPrice = if (obj["gasPrice"] != null || obj["maxFeePerGas"] != null) {
            runCatching {
                parseUint(rpc(chain, "eth_gasPrice", JsonArray(emptyList())))
            }.getOrNull()
        } else {
            null
        }
        return PreparedTx(toText?.lowercase(), value, data, nonce, gasPrice, gasLimit, networkPrice)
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
            when {
                to != null && data.isEmpty() -> BigInteger.valueOf(21_000)
                to == null -> {
                    // Contract creation: some endpoints reject the estimate
                    // when the `from` balance cannot cover value+gas. Retry
                    // with the bare creation payload before failing.
                    runCatching {
                        parseUint(
                            rpc(chain, "eth_estimateGas", buildJsonArray {
                                add(buildJsonObject {
                                    put("value", JsonPrimitive("0x" + value.toString(16)))
                                    put("data", JsonPrimitive(dataText))
                                })
                            }),
                        )
                    }.getOrElse {
                        throw WalletException(-32603, "Could not estimate gas: ${e.message}")
                    }
                }
                else -> throw WalletException(-32603, "Could not estimate gas: ${e.message}")
            }
        }
    }

    // ---- Chains and approvals --------------------------------------------

    private fun approveHost(host: String) {
        if (host.isEmpty()) return
        val updated = mutableHosts.value + host
        prefs.edit { putStringSet(KEY_HOSTS, updated) }
        mutableHosts.value = updated
    }

    private fun setCurrentChain(chain: EvmChain) {
        prefs.edit { putLong(KEY_CHAIN, chain.chainId) }
        mutableChain.value = chain
    }

    private fun storeCustomChain(chain: EvmChain) {
        chains = chains + (chain.chainId to chain)
        persistCustomChains()
    }

    private fun persistCustomChains() {
        val custom = chains.values.filter { candidate ->
            BUILT_INS.none { it.chainId == candidate.chainId }
        }
        prefs.edit { putString(KEY_CUSTOM_CHAINS, json.encodeToString(custom)) }
    }

    // ---- Network Manager (Settings) ---------------------------------------

    /** Every network the wallet knows: built-ins plus the user's custom chains. */
    fun allChains(): List<EvmChain> = chains.values.sortedBy { it.chainId }

    fun isCustomChain(chainId: Long): Boolean =
        chainId in chains && BUILT_INS.none { it.chainId == chainId }

    fun toggleFavorite(chainId: Long) {
        val updated = if (chainId in mutableFavorites.value) {
            mutableFavorites.value - chainId
        } else {
            mutableFavorites.value + chainId
        }
        prefs.edit { putStringSet(KEY_FAV_CHAINS, updated.map { it.toString() }.toSet()) }
        mutableFavorites.value = updated
    }

    fun setShowTestnets(show: Boolean) {
        prefs.edit { putBoolean(KEY_SHOW_TESTNETS, show) }
        mutableShowTestnets.value = show
    }

    /**
     * User-initiated switch from the Network Manager. Refused while any wallet
     * request still waits for approval, so the network under a pending signature
     * can never change silently. (Approved dApp switches bypass this on purpose:
     * the user has just consented in the sheet.)
     */
    fun switchChainFromSettings(chainId: Long): Result<Unit> = runCatching {
        require(pending.isEmpty()) {
            "A wallet request is waiting for your approval — finish or reject it first"
        }
        val target = chains[chainId] ?: throw IllegalArgumentException("Unknown network")
        if (target.chainId == mutableChain.value.chainId) return@runCatching
        setCurrentChain(target)
        broadcastChainChanged(target)
    }

    /** Adds or updates a user network. Built-in chain IDs are refused. */
    fun upsertCustomChain(chain: EvmChain): Result<Unit> = runCatching {
        require(chain.chainId > 0) { "Chain ID must be a positive number" }
        require(BUILT_INS.none { it.chainId == chain.chainId }) {
            "Chain ${chain.chainId} is a built-in network and can't be edited here"
        }
        require(chain.name.isNotBlank()) { "Network name is required" }
        require(chain.rpcUrl.startsWith("https://")) { "RPC URL must start with https://" }
        require(chain.symbol.isNotBlank()) { "Currency symbol is required" }
        if (!chain.explorerUrl.isNullOrBlank()) {
            require(chain.explorerUrl.startsWith("https://")) { "Explorer URL must start with https://" }
        }
        storeCustomChain(
            chain.copy(
                name = chain.name.trim(),
                rpcUrl = chain.rpcUrl.trim(),
                symbol = chain.symbol.trim().uppercase(),
                explorerUrl = chain.explorerUrl?.trim()?.takeIf { it.isNotEmpty() },
            ),
        )
    }

    /** Removes a user network. Built-ins and the active network are refused. */
    fun removeCustomChain(chainId: Long): Result<Unit> = runCatching {
        require(isCustomChain(chainId)) { "Built-in networks can't be removed" }
        require(mutableChain.value.chainId != chainId) { "Switch to another network first" }
        chains = chains - chainId
        persistCustomChains()
    }

    /** Probes one chain's RPC (eth_blockNumber) and publishes latency + block. */
    fun probeChain(chainId: Long) {
        val target = chains[chainId] ?: return
        scope.launch {
            val started = System.nanoTime()
            val elapsedMs = { (System.nanoTime() - started) / 1_000_000 }
            val status = try {
                val result = rpc(target, "eth_blockNumber", JsonArray(emptyList()))
                val block = result.jsonPrimitive.content.removePrefix("0x").toLongOrNull(16)
                RpcStatus(ok = true, latencyMs = elapsedMs(), block = block, url = target.rpcUrl)
            } catch (e: Exception) {
                RpcStatus(ok = false, latencyMs = elapsedMs())
            }
            mutableHealth.value = mutableHealth.value + (chainId to status)
        }
    }

    fun probeAllChains() {
        allChains().forEach { probeChain(it.chainId) }
    }

    private fun registerSession(session: EngineSession) {
        sessions += session
    }

    /** Tells every approved page (not just the requesting one) about a switch. */
    private fun broadcastChainChanged(chain: EvmChain) {
        val approved = mutableHosts.value
        val snapshot = synchronized(sessions) { sessions.toList() }
        val targets = snapshot.filter { hostOf(it.state.value.url) in approved }
        targets.forEach { emitEvent(it, "chainChanged", JsonPrimitive(chain.hexChainId())) }
    }

    /**
     * The hash an RPC returns for a broadcast must be keccak256 of exactly
     * the signed bytes we sent; anything else means a broken or hostile
     * endpoint, and the broadcast is reported as failed (13b).
     */
    private fun verifyBroadcastHash(signedRawHex: String, reportedHash: String?) {
        if (reportedHash.isNullOrBlank()) return
        val expected = Hex.encode(Keccak256.hash(Hex.decode(signedRawHex)))
        if (!expected.equals(reportedHash, ignoreCase = true)) {
            throw WalletException(-32603, "RPC returned an unexpected transaction hash")
        }
    }

    private fun recordTx(record: TxRecord) {
        val updated = (listOf(record) + mutableTxHistory.value).take(MAX_TX_RECORDS)
        prefs.edit { putString(KEY_TX_HISTORY, json.encodeToString(updated)) }
        mutableTxHistory.value = updated
    }

    private fun loadTxHistory(): List<TxRecord> = runCatching {
        val text = prefs.getString(KEY_TX_HISTORY, null) ?: return@runCatching emptyList()
        json.decodeFromString<List<TxRecord>>(text)
    }.getOrDefault(emptyList())

    private fun loadCustomChains(): List<EvmChain> = runCatching {
        val text = prefs.getString(KEY_CUSTOM_CHAINS, null) ?: return@runCatching emptyList()
        json.decodeFromString<List<EvmChain>>(text)
    }.getOrDefault(emptyList())

    private fun parseNewChain(params: JsonArray): EvmChain {
        val obj = params.firstOrNull()?.jsonObject
            ?: throw WalletException(-32602, "Missing chain parameters")
        val chainId = chainIdOf(params) ?: throw WalletException(-32602, "Missing chainId")
        val rpcUrls = obj["rpcUrls"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            ?.filter { it.startsWith("https://") }.orEmpty()
        val rpcUrl = rpcUrls.firstOrNull()
            ?: throw WalletException(-32602, "Missing https RPC URL")
        val currency = obj["nativeCurrency"]?.jsonObject
        val explorer = obj["blockExplorerUrls"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.startsWith("https://") }
        return EvmChain(
            chainId = chainId,
            name = obj["chainName"]?.jsonPrimitive?.contentOrNull ?: "Chain $chainId",
            rpcUrl = rpcUrl,
            symbol = currency?.get("symbol")?.jsonPrimitive?.contentOrNull ?: "ETH",
            explorerUrl = explorer,
            rpcUrls = rpcUrls.drop(1),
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

    /**
     * personal_sign/eth_sign params arrive as [message, address] (viem /
     * MetaMask order) or reversed. The split itself lives in
     * [Evm.splitSignMessageParams] so it is unit-testable without Android.
     */
    private fun signMessageParams(params: JsonArray): Pair<String, String?> =
        Evm.splitSignMessageParams(
            params.getOrNull(0)?.jsonPrimitive?.contentOrNull,
            params.getOrNull(1)?.jsonPrimitive?.contentOrNull,
            mutableAddress.value,
        )

    /**
     * A sign/send request may name the account it wants. When it names one
     * that is not the active signing account, refuse loudly instead of
     * signing with the active key: the signature would recover to an address
     * the site never asked about (OpenRouter's "Incorrect signature").
     */
    private fun requireRequestedAccount(requested: String?) {
        if (requested == null || !Evm.isAddress(requested)) return
        val active = signingAddress() ?: return
        if (!requested.equals(active, ignoreCase = true)) {
            throw WalletException(
                -32000,
                "This request names a different signing account than the active " +
                    "Evo Wallet account. Switch accounts in Settings > Wallet, " +
                    "then try again.",
            )
        }
    }

    /**
     * Defense in depth before any signature leaves the wallet: recover the
     * signer from the signature just produced and compare it with the active
     * account. A mismatch (stale key, wrong derivation) becomes an honest
     * error instead of an invalid signature handed to the site.
     */
    private fun verifiedSignatureHex(digest: ByteArray, signatureHex: String): String {
        val expected = signingAddress() ?: return signatureHex
        val bytes = runCatching { Hex.decode(signatureHex) }.getOrNull()
        if (bytes == null || bytes.size != 65) {
            throw WalletException(-32603, "Signature verification failed")
        }
        val recovered = runCatching {
            val point = Secp256k1.recover(
                digest,
                Secp256k1.Signature(
                    BigInteger(1, bytes.copyOfRange(0, 32)),
                    BigInteger(1, bytes.copyOfRange(32, 64)),
                    (bytes[64].toInt() and 0xff) - 27,
                ),
            )
            Evm.addressOfPublicKey(point)
        }.getOrNull()
        if (recovered == null || !recovered.equals(expected, ignoreCase = true)) {
            throw WalletException(-32603, "Signature verification failed")
        }
        return signatureHex
    }

    private fun messageBytes(message: String): ByteArray =
        if ((message.startsWith("0x") || message.startsWith("0X")) && message.length % 2 == 0 &&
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
        if (request.accountAddress == null) request.accountAddress = signingAddress()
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

    /**
     * Posts to the chain's RPC, falling back through its [EvmChain.allRpcUrls]
     * when an endpoint is unreachable or errors. Retrying the same signed raw
     * transaction is safe: it always produces the identical hash.
     */
    /** (chainId, url) pairs whose reported chain id matched the registry. */
    private val verifiedChainUrls: MutableSet<Pair<Long, String>> =
        Collections.synchronizedSet(mutableSetOf())

    private suspend fun rpc(chain: EvmChain, method: String, params: JsonArray): JsonElement {
        var lastError: WalletRpcException? = null
        for (url in chain.allRpcUrls()) {
            try {
                val result = rpcOnce(url, method, params)
                verifyChainIdentity(chain, url)?.let { mismatch ->
                    lastError = mismatch
                    continue
                }
                return result
            } catch (e: WalletRpcException) {
                lastError = e
            }
        }
        throw lastError ?: WalletRpcException("No RPC URL configured for ${chain.name}")
    }

    /**
     * Once per (chain, endpoint): the endpoint must report the chain id the
     * registry expects, otherwise its answers (balances, fees, receipts)
     * cannot be trusted for this chain. Returns an error to try the next
     * endpoint, or null when identity is confirmed/unverifiable-right-now.
     */
    private suspend fun verifyChainIdentity(chain: EvmChain, url: String): WalletRpcException? {
        if ((chain.chainId to url) in verifiedChainUrls) return null
        val reported = runCatching {
            parseUint(rpcOnce(url, "eth_chainId", JsonArray(emptyList())))
        }.getOrNull() ?: return null
        return if (reported == BigInteger.valueOf(chain.chainId)) {
            verifiedChainUrls += chain.chainId to url
            null
        } else {
            WalletRpcException(
                "RPC ${hostOf(url) ?: url} reports chain $reported, expected ${chain.chainId}",
            )
        }
    }

    private suspend fun rpcOnce(url: String, method: String, params: JsonArray): JsonElement =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("jsonrpc", JsonPrimitive("2.0"))
                put("id", JsonPrimitive(1))
                put("method", JsonPrimitive(method))
                put("params", params)
            }.toString()
            val connection = (URL(url).openConnection() as? HttpURLConnection)
                ?: throw WalletRpcException("RPC URL is not http(s)")
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 8_000
                connection.readTimeout = 15_000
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
        const val KEY_FAV_CHAINS = "favoriteChains"
        const val KEY_SHOW_TESTNETS = "showTestnets"
        const val KEY_TX_HISTORY = "txHistory"
        const val KEY_HIDE_BALANCE = "hideBalance"
        const val KEY_ACCOUNTS = "accounts"
        const val KEY_ACTIVE_ACCOUNT = "activeAccount"
        const val KEY_TOKENS = "tokens"
        const val KEY_AUTO_LOCK_MINUTES = "autoLockMinutes"
        const val KEY_BIOMETRIC_GATE = "biometricGate"
        const val KEY_NFT_CONTRACTS = "nftContracts"
        const val MAX_NFT_IDS = 100
        const val KEY_DEV_MODE = "devMode"
        const val KEY_ALLOW_RAW_SIGN = "allowRawSign"
        const val AUTO_LOCK_CHECK_MS = 15_000L
        const val PRICE_CACHE_MS = 120_000L

        /** Chain id → CoinGecko coin id for fiat quotes (free public API). */
        val COINGECKO_IDS: Map<Long, String> = mapOf(
            1L to "ethereum",
            11155111L to "ethereum",
            137L to "matic-network",
            56L to "binancecoin",
            42161L to "ethereum",
            8453L to "ethereum",
            10L to "ethereum",
            43114L to "avalanche-2",
        )
        const val SEPOLIA_CHAIN_ID = 11155111L
        const val MAX_TX_RECORDS = 200
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36 EVO-Wallet/0.6.0"

        val ETHEREUM = EvmChain(
            1, "Ethereum", "https://eth.llamarpc.com", "ETH", "https://etherscan.io",
            rpcUrls = listOf("https://ethereum-rpc.publicnode.com", "https://eth.drpc.org"),
        )
        val SEPOLIA = EvmChain(
            SEPOLIA_CHAIN_ID, "Sepolia", "https://ethereum-sepolia-rpc.publicnode.com", "ETH",
            "https://sepolia.etherscan.io",
            rpcUrls = listOf("https://rpc.sepolia.org", "https://eth-sepolia.drpc.org"),
            testnet = true,
        )
        val BUILT_INS: List<EvmChain> = listOf(
            ETHEREUM,
            SEPOLIA,
            EvmChain(
                137, "Polygon", "https://polygon-rpc.com", "MATIC", "https://polygonscan.com",
                rpcUrls = listOf("https://polygon-bor-rpc.publicnode.com", "https://polygon.drpc.org"),
            ),
            EvmChain(
                56, "BNB Smart Chain", "https://bsc-dataseed.binance.org", "BNB", "https://bscscan.com",
                rpcUrls = listOf("https://bsc-rpc.publicnode.com", "https://bsc.drpc.org"),
            ),
            EvmChain(
                42161, "Arbitrum One", "https://arb1.arbitrum.io/rpc", "ETH", "https://arbiscan.io",
                rpcUrls = listOf("https://arbitrum.drpc.org", "https://arb1.arbitrum.io/rpc"),
            ),
            EvmChain(
                8453, "Base", "https://mainnet.base.org", "ETH", "https://basescan.org",
                rpcUrls = listOf("https://base-rpc.publicnode.com", "https://base.drpc.org"),
            ),
            EvmChain(
                10, "Optimism", "https://mainnet.optimism.io", "ETH", "https://optimistic.etherscan.io",
                rpcUrls = listOf("https://optimism-rpc.publicnode.com", "https://optimism.drpc.org"),
            ),
            EvmChain(
                43114, "Avalanche", "https://api.avax.network/ext/bc/C/rpc", "AVAX", "https://snowtrace.io",
                rpcUrls = listOf("https://avalanche-c-chain-rpc.publicnode.com", "https://avalanche.drpc.org"),
            ),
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
