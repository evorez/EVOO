package `in`.evorez.browser.backup

import `in`.evorez.browser.model.Bookmark
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.HistoryEntry
import `in`.evorez.browser.model.ParsedUrl
import `in`.evorez.browser.model.SiteSettings
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a backup holds. Private tabs, cookies, site storage and passwords are never included. */
@Serializable
data class BackupContent(
    val createdAt: Long,
    val appVersion: String,
    val settings: BrowserSettings? = null,
    val bookmarks: List<Bookmark> = emptyList(),
    val siteSettings: List<SiteSettings> = emptyList(),
    val history: List<HistoryEntry>? = null,
    /** Encoded normal-tab session, as written by the tab session codec. */
    val tabSession: String? = null,
)

@Serializable
internal data class Encryption(val kdf: String, val iterations: Int, val salt: String, val iv: String)

@Serializable
internal data class Envelope(
    val format: String,
    val version: Int,
    val encryption: Encryption? = null,
    /** SHA-256 of [payload] to detect truncation or corruption. */
    val sha256: String,
    val payload: String,
)

sealed interface BackupReadResult {
    data class Success(val content: BackupContent, val encrypted: Boolean) : BackupReadResult
    data object PasswordRequired : BackupReadResult
    data object WrongPassword : BackupReadResult
    data class Invalid(val reason: String) : BackupReadResult
}

object BackupCodec {
    const val FORMAT = "evo-backup"
    const val VERSION = 1
    const val MAX_SIZE = 32 * 1024 * 1024
    private const val ITERATIONS = 600_000
    private const val KDF = "PBKDF2WithHmacSHA256"

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    fun write(content: BackupContent, password: CharArray? = null, iterations: Int = ITERATIONS): ByteArray {
        val plain = json.encodeToString(BackupContent.serializer(), content)
        val envelope = if (password == null || password.isEmpty()) {
            Envelope(FORMAT, VERSION, null, sha256(plain), plain)
        } else {
            val random = SecureRandom()
            val salt = ByteArray(16).also(random::nextBytes)
            val iv = ByteArray(12).also(random::nextBytes)
            val encryption = Encryption(KDF, iterations, encode(salt), encode(iv))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad(encryption))
            val payload = encode(cipher.doFinal(plain.toByteArray()))
            Envelope(FORMAT, VERSION, encryption, sha256(payload), payload)
        }
        return json.encodeToString(Envelope.serializer(), envelope).toByteArray()
    }

    fun read(data: ByteArray, password: CharArray? = null): BackupReadResult {
        if (data.size > MAX_SIZE) return BackupReadResult.Invalid("The file is too large to be an EVO backup")
        val envelope = runCatching { json.decodeFromString(Envelope.serializer(), data.decodeToString()) }.getOrNull()
            ?: return BackupReadResult.Invalid("This is not an EVO backup file")
        if (envelope.format != FORMAT) return BackupReadResult.Invalid("This is not an EVO backup file")
        if (envelope.version > VERSION) return BackupReadResult.Invalid("This backup was made by a newer version of EVO")
        if (sha256(envelope.payload) != envelope.sha256) return BackupReadResult.Invalid("The backup is damaged (checksum mismatch)")

        val encryption = envelope.encryption
        val plain = if (encryption == null) {
            envelope.payload
        } else {
            if (encryption.kdf != KDF || encryption.iterations !in 1..5_000_000) return BackupReadResult.Invalid("Unsupported encryption")
            if (password == null || password.isEmpty()) return BackupReadResult.PasswordRequired
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                val key = deriveKey(password, decode(encryption.salt), encryption.iterations)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, decode(encryption.iv)))
                cipher.updateAAD(aad(encryption))
                cipher.doFinal(decode(envelope.payload)).decodeToString()
            } catch (e: AEADBadTagException) {
                return BackupReadResult.WrongPassword
            } catch (e: Exception) {
                return BackupReadResult.Invalid("The backup could not be decrypted")
            }
        }
        val content = runCatching { json.decodeFromString(BackupContent.serializer(), plain) }.getOrNull()
            ?: return BackupReadResult.Invalid("The backup contents could not be read")
        return BackupReadResult.Success(content.webOnly(), encryption != null)
    }

    /**
     * Restored links may only lead to web pages, as the ones EVO saves do: a
     * `javascript:` link from a crafted file would run inside the open page.
     */
    private fun BackupContent.webOnly() = copy(
        settings = settings?.let { restored ->
            restored.copy(
                shortcuts = restored.shortcuts.filter { isWeb(it.url) },
                customSearchEngines = restored.customSearchEngines.filter { isWeb(it.searchUrl) },
            )
        },
        bookmarks = bookmarks.filter { it.isFolder || isWeb(it.url.orEmpty()) },
        history = history?.filter { isWeb(it.url) },
    )

    private fun isWeb(url: String) = ParsedUrl.parse(url)?.isWeb == true

    private fun aad(e: Encryption) = "$FORMAT:$VERSION:${e.kdf}:${e.iterations}:${e.salt}:${e.iv}".toByteArray()

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return try {
            SecretKeySpec(SecretKeyFactory.getInstance(KDF).generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    private fun decode(text: String): ByteArray = Base64.getDecoder().decode(text)
}
