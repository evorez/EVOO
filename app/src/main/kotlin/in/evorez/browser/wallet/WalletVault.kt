package `in`.evorez.browser.wallet

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/**
 * The wallet's private key, encrypted under an AndroidKeyStore AES key that
 * never leaves the device's secure storage. The ciphertext and the public
 * address live in one JSON file in the app's private storage; the key itself
 * only exists in memory while the wallet is unlocked.
 *
 * Vault v2 (additive): wallets created from a recovery phrase also store the
 * phrase itself, encrypted the same way (fields mIv/mData), which enables
 * deriving sibling accounts and the backup quiz. Wallets created before v2
 * (and private-key imports) have no phrase fields and keep working as
 * single-account wallets until the user upgrades by re-entering the phrase.
 */
internal class WalletVault(context: Context, private val suffix: String = "") {
    // Per-profile partitions (Phase 13): suffix "" is the legacy location,
    // so pre-isolation wallets are preserved in place for the Normal profile.
    private val file = File(context.applicationContext.filesDir, "wallet$suffix/vault.json")

    /** Checksummed address of the stored key, known even while locked. */
    var address: String? = null
        private set

    /** True when an encrypted recovery phrase is stored (vault v2). */
    var hasMnemonic: Boolean = false
        private set

    init {
        val payload = runCatching { JSONObject(file.readText()) }.getOrNull()
        address = payload?.optString("address")?.takeIf { it.startsWith("0x") }
        hasMnemonic = !payload?.optString("mData").isNullOrEmpty() &&
            !payload?.optString("mIv").isNullOrEmpty()
    }

    fun exists(): Boolean = address != null

    @Synchronized
    fun store(privateKey: ByteArray) {
        require(privateKey.size == 32) { "A private key is 32 bytes" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val payload = JSONObject()
            .put("address", Evm.addressOf(privateKey))
            .put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .put("data", Base64.encodeToString(cipher.doFinal(privateKey), Base64.NO_WRAP))
        file.parentFile?.mkdirs()
        file.writeText(payload.toString())
        address = payload.getString("address")
    }

    /** Encrypts and stores the recovery phrase alongside the key (v2 fields). */
    @Synchronized
    fun storeMnemonic(mnemonic: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val payload = runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() }
        payload.put("mIv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
        payload.put(
            "mData",
            Base64.encodeToString(
                cipher.doFinal(mnemonic.toByteArray(Charsets.UTF_8)),
                Base64.NO_WRAP,
            ),
        )
        file.parentFile?.mkdirs()
        file.writeText(payload.toString())
        hasMnemonic = true
    }

    /** The stored recovery phrase, or null for v1 / private-key wallets. */
    @Synchronized
    fun loadMnemonic(): String? {
        val payload = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
        val iv = payload.optString("mIv")
        val data = payload.optString("mData")
        if (iv.isEmpty() || data.isEmpty()) return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE, key(),
            GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)),
        )
        return runCatching {
            String(
                cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)),
                Charsets.UTF_8,
            )
        }.getOrNull()
    }

    @Synchronized
    fun load(): ByteArray? {
        val payload = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
        val iv = Base64.decode(payload.optString("iv"), Base64.NO_WRAP)
        val data = Base64.decode(payload.optString("data"), Base64.NO_WRAP)
        if (iv.isEmpty() || data.isEmpty()) return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return cipher.doFinal(data)
    }

    @Synchronized
    fun delete() {
        file.delete()
        address = null
        hasMnemonic = false
    }

    private fun key(): SecretKey {
        val alias = ALIAS + suffix
        val store = KeyStore.getInstance("AndroidKeyStore")
        store.load(null)
        (store.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ALIAS = "evo_wallet_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
