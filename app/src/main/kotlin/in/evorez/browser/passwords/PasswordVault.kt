package `in`.evorez.browser.passwords

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

/** One saved login. [password] only exists in memory while the vault is unlocked. */
data class PasswordEntry(
    val host: String,
    val username: String,
    val password: String,
    val createdAt: Long,
)

/**
 * EVO2-18: the built-in password manager's store.
 *
 * Entries are encrypted at rest with an AndroidKeyStore AES-GCM key that
 * never leaves secure storage (and, on Android 9+, cannot be used while the
 * device is locked). The ciphertext lives in one JSON file in private
 * storage. Decrypted entries exist in memory only between [unlock] and
 * [lock]; the UI gates [unlock] behind the system biometric/device-
 * credential prompt, and the vault re-locks itself after a few minutes or
 * when the app goes to the background ([lock] from MainActivity.onStop).
 *
 * The "never ask for this site" host list is kept separately, unencrypted:
 * it holds only hostnames the user has already seen in a prompt, the same
 * metadata a browser keeps for its prompt suppression. Passwords themselves
 * are never in that file, and never in private tabs at all (the capture
 * bridge is not installed there).
 */
class PasswordVault(context: Context) {
    private val dir = File(context.applicationContext.filesDir, "passwords").apply { mkdirs() }
    private val file = File(dir, "vault.json")
    private val neverFile = File(dir, "never.json")

    /** True while entries are decrypted in memory. Observed by settings/address bar. */
    var unlocked by mutableStateOf(false)
        private set

    private var entriesCache: MutableList<PasswordEntry>? = null
    private var unlockedAt = 0L

    // The never-ask list is small; read it fresh each time (called rarely).
    fun neverAsksFor(host: String): Boolean = neverHosts().contains(host)

    fun neverAsk(host: String) {
        val hosts = neverHosts().toMutableSet()
        hosts += host
        runCatching {
            neverFile.writeText(JSONObject().put("hosts", JSONArray(hosts.toList())).toString())
        }
    }

    private fun neverHosts(): Set<String> {
        val text = runCatching { if (neverFile.isFile) neverFile.readText() else null }.getOrNull() ?: return emptySet()
        val array = runCatching { JSONObject(text).optJSONArray("hosts") }.getOrNull() ?: return emptySet()
        return (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotEmpty) }.toSet()
    }

    /** Decrypts the vault into memory. Returns false when there is nothing readable. */
    @Synchronized
    fun unlock(): Boolean {
        if (entriesCache != null) {
            unlockedAt = System.currentTimeMillis()
            return true
        }
        val loaded = load() ?: return false
        entriesCache = loaded.toMutableList()
        unlockedAt = System.currentTimeMillis()
        unlocked = true
        return true
    }

    @Synchronized
    fun lock() {
        entriesCache = null
        unlocked = false
    }

    private fun autoLocked(): Boolean =
        entriesCache != null && System.currentTimeMillis() - unlockedAt > AUTO_LOCK_MS

    /** The unlocked entries, or empty while locked (an expired unlock re-locks). */
    @Synchronized
    fun entries(): List<PasswordEntry> {
        if (autoLocked()) lock()
        return entriesCache?.toList() ?: emptyList()
    }

    @Synchronized
    fun findForHost(host: String): List<PasswordEntry> = entries().filter { it.host == host }

    @Synchronized
    fun contains(host: String, username: String, password: String): Boolean =
        entries().any { it.host == host && it.username == username && it.password == password }

    /** Adds or updates one login. Only works while unlocked; the UI unlocks first. */
    @Synchronized
    fun add(host: String, username: String, password: String): Boolean {
        if (autoLocked()) lock()
        val cache = entriesCache ?: return false
        val now = System.currentTimeMillis()
        cache.removeAll { it.host == host && it.username == username }
        cache += PasswordEntry(host, username, password, now)
        unlockedAt = now
        return save(cache)
    }

    /** The unlocked entries as a plain-text CSV file (Chrome's shape). Null while locked. */
    @Synchronized
    fun exportCsv(): String? {
        if (autoLocked()) lock()
        val cache = entriesCache?.toList() ?: return null
        return PasswordCsv.toCsv(cache)
    }

    /**
     * Adds the logins found in a passwords CSV file (see [PasswordCsv]).
     * Returns how many were saved; duplicates replace by host + username.
     * Only works while unlocked; the UI unlocks first.
     */
    @Synchronized
    fun importCsv(text: String): Int {
        if (autoLocked()) lock()
        if (entriesCache == null) return 0
        var saved = 0
        for (entry in PasswordCsv.parse(text)) {
            if (add(entry.host, entry.username, entry.password)) saved++
        }
        return saved
    }

    @Synchronized
    fun delete(host: String, username: String): Boolean {
        if (autoLocked()) lock()
        val cache = entriesCache ?: return false
        cache.removeAll { it.host == host && it.username == username }
        return save(cache)
    }

    // ---- storage ----

    private fun save(entries: List<PasswordEntry>): Boolean {
        val payload = JSONObject()
        val array = JSONArray()
        for (entry in entries) {
            array.put(
                JSONObject()
                    .put("host", entry.host)
                    .put("username", entry.username)
                    .put("password", entry.password)
                    .put("createdAt", entry.createdAt),
            )
        }
        payload.put("entries", array)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.doFinal(payload.toString().toByteArray(Charsets.UTF_8))
        val stored = JSONObject()
            .put("v", 1)
            .put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .put("data", Base64.encodeToString(data, Base64.NO_WRAP))
        return runCatching {
            dir.mkdirs()
            file.writeText(stored.toString())
            true
        }.getOrDefault(false)
    }

    private fun load(): List<PasswordEntry>? {
        if (!file.isFile) return emptyList()
        val stored = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
        val iv = runCatching { Base64.decode(stored.optString("iv"), Base64.NO_WRAP) }.getOrNull() ?: return null
        val data = runCatching { Base64.decode(stored.optString("data"), Base64.NO_WRAP) }.getOrNull() ?: return null
        val plain = try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(data)
        } catch (e: javax.crypto.AEADBadTagException) {
            // Encrypted under a key this install no longer holds (builds
            // before the AndroidKeyStore lookup fix rotated the key on
            // every load, so their files were never readable again). The
            // entries are unrecoverable either way; start fresh rather
            // than locking the vault forever. Other failures (keystore
            // temporarily unavailable) still report as locked.
            return emptyList()
        } catch (e: javax.crypto.BadPaddingException) {
            return emptyList()
        } catch (e: java.security.InvalidAlgorithmParameterException) {
            return emptyList()
        } catch (e: Exception) {
            return null
        }
        val payload = runCatching { JSONObject(String(plain, Charsets.UTF_8)) }.getOrNull() ?: return null
        val array = payload.optJSONArray("entries") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val host = item.optString("host")
            if (host.isEmpty()) return@mapNotNull null
            PasswordEntry(
                host = host,
                username = item.optString("username"),
                password = item.optString("password"),
                createdAt = item.optLong("createdAt", 0L),
            )
        }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        // The key may only be used while the device itself is unlocked.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) builder.setUnlockedDeviceRequired(true)
        generator.init(builder.build())
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "evo_passwords_vault"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        /** Entries stay in memory at most this long after the last unlock/use. */
        const val AUTO_LOCK_MS = 2 * 60_000L
    }
}
