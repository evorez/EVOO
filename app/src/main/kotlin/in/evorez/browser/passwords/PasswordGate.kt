package `in`.evorez.browser.passwords

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/**
 * EVO4-18: the vault's user-chosen 4-digit PIN layer.
 *
 * Security shape (deliberate):
 * - The PIN itself is NEVER stored, and it never encrypts credentials:
 *   the vault's data key stays in the AndroidKeyStore exactly as before
 *   (see [PasswordVault]). The PIN is one factor of the *gate*, never of
 *   the cipher — so it can never be, even partly, the sole protection.
 * - Verification is a key-confirmation check: PBKDF2 stretches the PIN
 *   with a random per-enrollment salt, and the result is confirmed
 *   against an HMAC-SHA256 tag computed with a Keystore-held key that
 *   never leaves secure storage. The stored tag is not key material and
 *   cannot be used as such; a wrong guess fails the constant-time
 *   comparison just as surely as a corrupted store does.
 * - Because the HMAC key lives in the Keystore, reading the prefs file
 *   alone gives no offline oracle: testing a guess needs the device's
 *   Keystore as well.
 * - Attempts are rate-limited with an exponential backoff persisted in
 *   private storage (survives process death). The device-credential path
 *   (fingerprint/face/screen lock) is always available as the escape.
 *   Locking NEVER deletes or rewrites saved credentials — this class
 *   cannot even write the vault file.
 *
 * Enrollment and removal require a successful device-credential
 * authentication at the UI layer; changing the PIN requires the current
 * PIN. Correctness of *which* factor the user presented is the UI's job;
 * this file only owns the PIN proof.
 */
class PasswordGate(context: Context) {
    private val appContext = context.applicationContext

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Salt + key-confirmation tag; absent until enrollment. */
    private var storedSalt: ByteArray? = null
    private var storedKcv: ByteArray? = null

    /** Consecutive-failure backoff state, persisted with the gate blob. */
    private var failures = 0
    private var lockedUntilMs = 0L

    init {
        readStored()
        failures = prefs.getInt(KEY_FAILURES, 0)
        lockedUntilMs = prefs.getLong(KEY_LOCK_UNTIL, 0L)
    }

    /** True when a PIN is enrolled. */
    val enrolled: Boolean get() = storedSalt != null && storedKcv != null

    /** Milliseconds until the PIN path accepts another attempt (0 when free). */
    fun backoffRemainingMs(now: Long = System.currentTimeMillis()): Long =
        (lockedUntilMs - now).coerceAtLeast(0L)

    /** Consecutive misses so far (drives the "attempts left" hint in the UI). */
    fun failuresSoFar(): Int = failures

    /**
     * Enrolls (or replaces) the PIN. The UI must have already passed a
     * device-credential authentication and collected the PIN twice
     * (enter + confirm). The plaintext PIN exists only for this call.
     */
    fun enroll(pin: String) {
        require(isValidPin(pin)) { "PIN must be exactly 4 digits" }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val kcv = computeKcv(hmacKey(), pin, salt)
        writeStored(salt, kcv)
        storedSalt = salt
        storedKcv = kcv
        resetAttempts()
    }

    /**
     * Removes the PIN (UI gates this behind device-credential auth).
     * Saved credentials are untouched; the vault still opens by system
     * authentication. The Keystore HMAC key is destroyed.
     */
    fun remove() {
        prefs.edit { remove(KEY_GATE_BLOB) }
        storedSalt = null
        storedKcv = null
        deleteHmacKey()
        resetAttempts()
    }

    /**
     * Verifies [pin] against the enrolled confirmation tag. Wrong pins
     * count toward the persisted backoff; a correct pin clears it.
     * Returns false during an active backoff without testing the pin.
     */
    fun verify(pin: String): Boolean {
        val salt = storedSalt ?: return false
        val kcv = storedKcv ?: return false
        if (!isValidPin(pin)) return false
        val now = System.currentTimeMillis()
        if (now < lockedUntilMs) return false
        val ok = MessageDigest.isEqual(computeKcv(hmacKey(), pin, salt), kcv)
        if (ok) {
            resetAttempts()
        } else {
            failures += 1
            lockedUntilMs = now + backoffMs(failures)
            prefs.edit {
                putInt(KEY_FAILURES, failures)
                putLong(KEY_LOCK_UNTIL, lockedUntilMs)
            }
        }
        return ok
    }

    private fun resetAttempts() {
        failures = 0
        lockedUntilMs = 0L
        prefs.edit {
            putInt(KEY_FAILURES, 0)
            putLong(KEY_LOCK_UNTIL, 0L)
        }
    }

    // ---- Keystore HMAC key (get-or-create; never leaves secure storage) ----

    private fun hmacKey(): SecretKey {
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
        ).setDigests(KeyProperties.DIGEST_SHA256)
        // The gate key may only be used while the device itself is unlocked.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) builder.setUnlockedDeviceRequired(true)
        generator.init(builder.build())
        return generator.generateKey()
    }

    private fun deleteHmacKey() {
        runCatching {
            val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
            store.deleteEntry(KEY_ALIAS)
        }
    }

    // ---- storage ----

    private fun readStored() {
        val text = prefs.getString(KEY_GATE_BLOB, null) ?: return
        runCatching {
            val json = JSONObject(text)
            storedSalt = Base64.decode(json.getString("s"), Base64.NO_WRAP)
            storedKcv = Base64.decode(json.getString("k"), Base64.NO_WRAP)
        }.onFailure {
            storedSalt = null
            storedKcv = null
        }
    }

    private fun writeStored(salt: ByteArray, kcv: ByteArray) {
        val json = JSONObject()
            .put("s", Base64.encodeToString(salt, Base64.NO_WRAP))
            .put("k", Base64.encodeToString(kcv, Base64.NO_WRAP))
        prefs.edit { putString(KEY_GATE_BLOB, json.toString()) }
    }

    companion object {
        const val PREFS = "evo_password_gate"
        private const val KEY_GATE_BLOB = "gate_blob"
        private const val KEY_FAILURES = "failures"
        private const val KEY_LOCK_UNTIL = "locked_until_ms"
        private const val KEY_ALIAS = "evo_password_gate"
        private const val SALT_BYTES = 16
        const val PBKDF2_ITERATIONS = 120_000
        private val KCV_LABEL = "evo-password-gate-kcv-v1".toByteArray(Charsets.US_ASCII)

        /** A PIN is exactly four ASCII digits. */
        fun isValidPin(pin: String): Boolean =
            pin.length == 4 && pin.all { it in '0'..'9' }

        /**
         * Backoff ladder: the first two misses are free (typos shouldn't
         * punish), then 30s, 1m, 2m, 5m, 15m, 1h, and 1h thereafter. The
         * device-credential path always remains available as the escape.
         */
        fun backoffMs(failures: Int): Long = when {
            failures <= 2 -> 0L
            failures == 3 -> 30_000L
            failures == 4 -> 60_000L
            failures == 5 -> 120_000L
            failures == 6 -> 300_000L
            failures == 7 -> 900_000L
            else -> 3_600_000L
        }

        /** PBKDF2 stretches [pin] with [salt] into 32 bytes. Pure; unit-testable. */
        fun deriveKeyBytes(pin: String, salt: ByteArray): ByteArray {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
            return factory.generateSecret(spec).encoded
        }

        /**
         * The confirmation tag: HMAC-SHA256([key], label ‖ derived pin) —
         * a proof the entered PIN matches enrollment, usable as nothing
         * else. Pure given a key; exercised by unit tests with a
         * locally-made [SecretKeySpec] instead of a Keystore key.
         */
        fun computeKcv(key: SecretKey, pin: String, salt: ByteArray): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(key)
            mac.update(KCV_LABEL)
            return mac.doFinal(deriveKeyBytes(pin, salt))
        }

        /** Convenience for tests: a plain (non-Keystore) HMAC key from raw bytes. */
        fun testKey(bytes: ByteArray): SecretKey = SecretKeySpec(bytes, "HmacSHA256")
    }
}
