package `in`.evorez.browser.wallet

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import android.util.Base64
import java.io.File
import java.security.InvalidKeyException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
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
 * Formats: v1 = encrypted raw key; v2 = v1 + encrypted phrase fields
 * (mIv/mData); v3 = one ciphertext wrapping {key, mnemonic?}, so a single
 * authorized Cipher operation (one biometric prompt) reads or writes
 * everything. All formats are read; new writes are v3.
 *
 * Strong protection (v3, Android 11+): the vault key is bound to per-use
 * strong-biometric authentication — timeout 0, AUTH_BIOMETRIC_STRONG only,
 * wrapped in a BiometricPrompt CryptoObject. That is the only configuration
 * where Android honors enrollment invalidation: a timed validity window or
 * allowing AUTH_DEVICE_CREDENTIAL silently exempts the key. Enrollment
 * changes destroy the key irreversibly; the recovery phrase restores the
 * wallet (WalletManager.recoverBrokenVault).
 */
internal class WalletVault(context: Context, private val suffix: String = "") {
    // Per-profile partitions (Phase 13): suffix "" is the legacy location,
    // so pre-isolation wallets are preserved in place for the Normal profile.
    private val dir = File(context.applicationContext.filesDir, "wallet$suffix")
    private val file = File(dir, "vault.json")

    /** Backup of a broken vault taken before recovery replaces it. */
    private val backupFile = File(dir, "vault.json.recovery.bak")

    /** Backup taken before a protection migration; deleted on success. */
    private val migrationFile = File(dir, "vault.json.migration.bak")

    /** Checksummed address of the stored key, known even while locked. */
    var address: String? = null
        private set

    /** True when an encrypted recovery phrase is stored. */
    var hasMnemonic: Boolean = false
        private set

    /** True when the auth-bound (strong protection) key encrypts this vault. */
    var authBound: Boolean = false
        private set

    /**
     * True after the vault proved unreadable (invalidated key or tampered
     * ciphertext). A mere "authentication required" does NOT set this — that
     * is recoverable by authenticating again.
     */
    var broken: Boolean = false
        private set

    init {
        refreshFromFile()
    }

    private fun refreshFromFile() {
        val payload = readPayload()
        address = payload?.optString("address")?.takeIf { it.startsWith("0x") }
        hasMnemonic = payload?.optBoolean("hasMnemonic", false) == true ||
            (!payload?.optString("mData").isNullOrEmpty() &&
                !payload?.optString("mIv").isNullOrEmpty())
        authBound = payload?.optBoolean("authBound", false) ?: false
    }

    fun exists(): Boolean = address != null

    @Synchronized
    fun store(privateKey: ByteArray, mnemonic: String? = null) {
        require(privateKey.size == 32) { "A private key is 32 bytes" }
        val cipher = newEncryptCipher()
        writeEncrypted(privateKey, mnemonic, cipher, cipher.iv)
    }

    /** Encrypts with an already-initialized cipher (prompt-authorized for auth-bound keys). */
    @Synchronized
    fun storeWithCipher(privateKey: ByteArray, mnemonic: String?, cipher: Cipher, iv: ByteArray) {
        require(privateKey.size == 32) { "A private key is 32 bytes" }
        writeEncrypted(privateKey, mnemonic, cipher, iv)
    }

    private fun writeEncrypted(privateKey: ByteArray, mnemonic: String?, cipher: Cipher, iv: ByteArray) {
        val inner = JSONObject()
            .put("key", Base64.encodeToString(privateKey, Base64.NO_WRAP))
        if (mnemonic != null) inner.put("mnemonic", mnemonic)
        val payload = JSONObject()
            .put("v", 3)
            .put("authBound", authBound)
            .put("hasMnemonic", mnemonic != null)
            .put("address", Evm.addressOf(privateKey))
            .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .put(
                "data",
                Base64.encodeToString(
                    cipher.doFinal(inner.toString().toByteArray(Charsets.UTF_8)),
                    Base64.NO_WRAP,
                ),
            )
        dir.mkdirs()
        file.writeText(payload.toString())
        address = payload.getString("address")
        hasMnemonic = mnemonic != null
    }

    /**
     * Stores/updates the recovery phrase. v3 vaults rewrite the single blob
     * (needs the key read back, so auth-bound vaults are refused by the
     * manager before this is called); legacy vaults write the mData fields.
     */
    @Synchronized
    fun storeMnemonic(mnemonic: String) {
        val payload = readPayload()
        if (payload?.optInt("v", 0) == 3) {
            val keyBytes = load() ?: throw IllegalStateException(
                "Could not read the wallet to store the phrase",
            )
            try {
                val cipher = newEncryptCipher()
                writeEncrypted(keyBytes, mnemonic, cipher, cipher.iv)
            } finally {
                keyBytes.fill(0)
            }
            return
        }
        val cipher = newEncryptCipher()
        val target = payload ?: JSONObject()
        target.put("mIv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
        target.put(
            "mData",
            Base64.encodeToString(
                cipher.doFinal(mnemonic.toByteArray(Charsets.UTF_8)),
                Base64.NO_WRAP,
            ),
        )
        dir.mkdirs()
        file.writeText(target.toString())
        hasMnemonic = true
    }

    /** The stored recovery phrase, or null for v1 / private-key wallets. */
    @Synchronized
    fun loadMnemonic(): String? {
        val payload = readPayload() ?: return null
        if (payload.optInt("v", 0) == 3) {
            val bytes = decryptBlob(payload, null) ?: return null
            return parseV3(bytes)?.optString("mnemonic")?.takeIf { it.isNotEmpty() }
        }
        val iv = payload.optString("mIv")
        val data = payload.optString("mData")
        if (iv.isEmpty() || data.isEmpty()) return null
        val ivBytes = decodeBase64OrNull(iv) ?: return null
        val dataBytes = decodeBase64OrNull(data) ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE, key(),
            GCMParameterSpec(128, ivBytes),
        )
        return try {
            String(
                cipher.doFinal(dataBytes),
                Charsets.UTF_8,
            )
        } catch (e: UserNotAuthenticatedException) {
            null
        } catch (e: InvalidKeyException) {
            broken = true
            null
        } catch (e: AEADBadTagException) {
            broken = true
            null
        }
    }

    @Synchronized
    fun load(): ByteArray? {
        val payload = readPayload() ?: return null
        val bytes = decryptBlob(payload, null) ?: return null
        if (payload.optInt("v", 0) != 3) return bytes
        val inner = parseV3(bytes) ?: return null
        return Base64.decode(inner.optString("key"), Base64.NO_WRAP)
            .takeIf { it.size == 32 }
    }

    /** Key + phrase in one read (v3 single blob; legacy reads both stores). */
    @Synchronized
    fun loadAll(): Pair<ByteArray, String?>? {
        val payload = readPayload() ?: return null
        if (payload.optInt("v", 0) == 3) {
            val bytes = decryptBlob(payload, null) ?: return null
            val inner = parseV3(bytes) ?: return null
            val key = Base64.decode(inner.optString("key"), Base64.NO_WRAP)
                .takeIf { it.size == 32 } ?: return null
            val mnemonic = inner.optString("mnemonic").takeIf { it.isNotEmpty() }
            hasMnemonic = mnemonic != null
            return key to mnemonic
        }
        val key = load() ?: return null
        return key to loadMnemonic()
    }

    /**
     * loadAll with a prompt-authorized cipher (auth-bound vaults). A
     * legacy-format auth-bound vault (never shipped) would return no phrase:
     * its separate phrase blob needs a second authorized operation.
     */
    @Synchronized
    fun loadAllWithCipher(cipher: Cipher): Pair<ByteArray, String?>? {
        val payload = readPayload() ?: return null
        val bytes = decryptBlob(payload, cipher) ?: return null
        if (payload.optInt("v", 0) != 3) return bytes to null
        val inner = parseV3(bytes) ?: return null
        val key = Base64.decode(inner.optString("key"), Base64.NO_WRAP)
            .takeIf { it.size == 32 } ?: return null
        val mnemonic = inner.optString("mnemonic").takeIf { it.isNotEmpty() }
        hasMnemonic = mnemonic != null
        return key to mnemonic
    }

    /** A decrypt cipher for the current vault, ready for a BiometricPrompt CryptoObject. */
    @Synchronized
    fun newDecryptCipher(): Cipher {
        val payload = readPayload() ?: throw IllegalStateException("No wallet vault")
        val iv = Base64.decode(payload.optString("iv"), Base64.NO_WRAP)
        return Cipher.getInstance(TRANSFORMATION).also {
            it.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        }
    }

    /** An encrypt cipher under the auth-bound key, ready for a CryptoObject prompt. */
    @Synchronized
    fun newAuthEncryptCipher(): Pair<Cipher, ByteArray> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, authKey())
        return cipher to cipher.iv
    }

    private fun newEncryptCipher(): Cipher =
        Cipher.getInstance(TRANSFORMATION).also { it.init(Cipher.ENCRYPT_MODE, key()) }

    /**
     * Re-encrypts key (+ phrase) under the auth-bound key using a
     * prompt-authorized cipher. Backs the file up first and restores it on
     * any failure, so the vault stays readable throughout.
     */
    @Synchronized
    fun migrateToAuthBound(encryptCipher: Cipher, iv: ByteArray): Result<Unit> {
        if (authBound) return Result.success(Unit)
        val loaded = loadAll() ?: return Result.failure(
            IllegalStateException("Could not read the wallet to migrate it"),
        )
        val (keyBytes, mnemonic) = loaded
        backupTo(migrationFile)
        return try {
            authBound = true
            storeWithCipher(keyBytes, mnemonic, encryptCipher, iv)
            migrationFile.delete()
            Result.success(Unit)
        } catch (e: Exception) {
            restoreFrom(migrationFile, brokenAfter = false)
            Result.failure(e)
        } finally {
            keyBytes.fill(0)
        }
    }

    /**
     * Re-encrypts key (+ phrase) back under the standard key. The decrypt
     * cipher must have been authorized by a biometric prompt. Backs up first
     * and verifies the rewritten vault reads back before dropping the backup.
     */
    @Synchronized
    fun migrateFromAuthBound(decryptCipher: Cipher): Result<Unit> {
        if (!authBound) return Result.success(Unit)
        val wasV3 = readPayload()?.optInt("v", 0) == 3
        val loaded = loadAllWithCipher(decryptCipher) ?: return Result.failure(
            IllegalStateException("Could not read the wallet to migrate it"),
        )
        val (keyBytes, mnemonic) = loaded
        if (!wasV3 && mnemonic == null && hasMnemonic) {
            // Refuse to silently drop a legacy phrase we cannot decrypt here.
            keyBytes.fill(0)
            return Result.failure(
                IllegalStateException("Could not read the recovery phrase to migrate it"),
            )
        }
        backupTo(migrationFile)
        return try {
            authBound = false
            store(keyBytes, mnemonic)
            val check = load()
            require(check != null && Evm.addressOf(check) == address) {
                "Migrated wallet failed verification"
            }
            check.fill(0)
            migrationFile.delete()
            Result.success(Unit)
        } catch (e: Exception) {
            restoreFrom(migrationFile, brokenAfter = false)
            Result.failure(e)
        } finally {
            keyBytes.fill(0)
        }
    }

    /**
     * Replaces a BROKEN vault with a fresh one built from already-verified
     * recovery credentials. The broken file is backed up first
     * (vault.json.recovery.bak, kept afterwards as the rollback artifact);
     * on any failure the backup is restored and the vault stays broken.
     * Keystore keys are never deleted here, so rollback always works.
     */
    @Synchronized
    fun restoreFromRecovery(privateKey: ByteArray, mnemonic: String): Result<Unit> {
        require(privateKey.size == 32) { "A private key is 32 bytes" }
        backupTo(backupFile)
        val hadFile = backupFile.exists()
        return try {
            authBound = false
            broken = false
            store(privateKey, mnemonic)
            val check = load()
            require(
                check != null && Evm.addressOf(check) == Evm.addressOf(privateKey),
            ) { "Restored wallet failed verification" }
            check.fill(0)
            Result.success(Unit)
        } catch (e: Exception) {
            if (hadFile) {
                restoreFrom(backupFile, brokenAfter = true)
            } else {
                file.delete()
                refreshFromFile()
                broken = true
            }
            Result.failure(e)
        }
    }

    /** Undoes restoreFromRecovery (e.g. the manager's post-restore unlock failed). */
    @Synchronized
    fun rollbackRecovery() {
        if (backupFile.exists()) restoreFrom(backupFile, brokenAfter = true)
    }

    @Synchronized
    fun delete() {
        file.delete()
        backupFile.delete()
        migrationFile.delete()
        address = null
        hasMnemonic = false
        authBound = false
        broken = false
        runCatching {
            val store = KeyStore.getInstance("AndroidKeyStore")
            store.load(null)
            if (store.containsAlias(ALIAS + suffix)) store.deleteEntry(ALIAS + suffix)
            val authAlias = AUTH_ALIAS + suffix
            if (store.containsAlias(authAlias)) store.deleteEntry(authAlias)
        }
    }

    private fun readPayload(): JSONObject? =
        runCatching { JSONObject(file.readText()) }.getOrNull()

    private fun parseV3(bytes: ByteArray): JSONObject? =
        runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()

    /** Decodes vault base64; malformed encoding means a tampered/corrupt
     *  file, classified as broken rather than crashing the caller. */
    private fun decodeBase64OrNull(text: String): ByteArray? = try {
        Base64.decode(text, Base64.NO_WRAP)
    } catch (e: IllegalArgumentException) {
        broken = true
        null
    }

    /** Decrypts the main blob; a provided cipher must already be initialized for decrypt. */
    private fun decryptBlob(payload: JSONObject, cipher: Cipher?): ByteArray? {
        val ivText = payload.optString("iv")
        val dataText = payload.optString("data")
        if (ivText.isEmpty() || dataText.isEmpty()) return null
        val iv = decodeBase64OrNull(ivText) ?: return null
        val data = decodeBase64OrNull(dataText) ?: return null
        val active = cipher ?: Cipher.getInstance(TRANSFORMATION).also {
            it.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        }
        return try {
            active.doFinal(data)
        } catch (e: UserNotAuthenticatedException) {
            null // recoverable: authenticate again, then retry
        } catch (e: InvalidKeyException) {
            broken = true // key invalidated (e.g. biometrics changed)
            null
        } catch (e: AEADBadTagException) {
            broken = true // tampered or corrupted ciphertext
            null
        }
    }

    private fun backupTo(target: File) {
        if (file.exists()) {
            dir.mkdirs()
            file.copyTo(target, overwrite = true)
        }
    }

    private fun restoreFrom(source: File, brokenAfter: Boolean) {
        if (source.exists()) {
            source.copyTo(file, overwrite = true)
        } else {
            file.delete()
        }
        refreshFromFile()
        broken = brokenAfter
    }

    private fun key(): SecretKey =
        if (authBound) authKey() else baseKey()

    private fun baseKey(): SecretKey {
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

    /**
     * Authentication-bound key: every use requires a fresh strong-biometric
     * authorization of that exact Cipher operation, and Android destroys the
     * key when biometric enrollment changes — but ONLY in this configuration
     * (per-use, AUTH_BIOMETRIC_STRONG alone). A validity window or allowing
     * the device credential exempts the key from enrollment invalidation.
     * Only generated on Android 11+ (callers gate on SDK level).
     */
    private fun authKey(): SecretKey {
        val alias = AUTH_ALIAS + suffix
        val store = KeyStore.getInstance("AndroidKeyStore")
        store.load(null)
        (store.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(
                0,
                KeyProperties.AUTH_BIOMETRIC_STRONG,
            )
        }
        generator.init(builder.build())
        return generator.generateKey()
    }

    private companion object {
        const val ALIAS = "evo_wallet_v1"
        const val AUTH_ALIAS = "evo_wallet_auth_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
