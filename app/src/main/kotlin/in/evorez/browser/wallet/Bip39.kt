package `in`.evorez.browser.wallet

import java.security.MessageDigest
import java.text.Normalizer
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * BIP-39 mnemonics: entropy <-> words with the SHA-256 checksum, and the
 * 2048-round PBKDF2 seed stretch. Words are matched after NFKD normalisation,
 * as the spec requires.
 */
internal object Bip39 {
    private val indexByWord: Map<String, Int> = Bip39Words.WORDS.withIndex().associate { it.value to it.index }

    fun normalize(mnemonic: String): String =
        Normalizer.normalize(mnemonic, Normalizer.Form.NFKD).trim().lowercase()
            .split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    fun mnemonicFromEntropy(entropy: ByteArray): String {
        require(entropy.size in 16..32 && entropy.size % 4 == 0) { "Entropy must be 16-32 bytes in steps of 4" }
        val checksumBits = entropy.size * 8 / 32
        val hash = MessageDigest.getInstance("SHA-256").digest(entropy)
        val bits = StringBuilder(entropy.size * 8 + checksumBits)
        for (byte in entropy) bits.append((byte.toInt() and 0xff).toString(2).padStart(8, '0'))
        bits.append((hash[0].toInt() and 0xff).toString(2).padStart(8, '0').substring(0, checksumBits))
        val words = ArrayList<String>(bits.length / 11)
        var i = 0
        while (i < bits.length) {
            words.add(Bip39Words.WORDS[bits.substring(i, i + 11).toInt(2)])
            i += 11
        }
        return words.joinToString(" ")
    }

    /** The entropy behind a valid mnemonic, or null when words or checksum are wrong. */
    fun entropyFromMnemonic(mnemonic: String): ByteArray? {
        val words = normalize(mnemonic).split(" ")
        if (words.size !in intArrayOf(12, 15, 18, 21, 24)) return null
        val bits = StringBuilder(words.size * 11)
        for (word in words) {
            val index = indexByWord[word] ?: return null
            bits.append(index.toString(2).padStart(11, '0'))
        }
        val checksumBits = bits.length / 33
        val entropyBits = bits.length - checksumBits
        val entropy = ByteArray(entropyBits / 8)
        for (i in entropy.indices) {
            entropy[i] = bits.substring(i * 8, i * 8 + 8).toInt(2).toByte()
        }
        val expected = (MessageDigest.getInstance("SHA-256").digest(entropy)[0].toInt() and 0xff)
            .toString(2).padStart(8, '0').substring(0, checksumBits)
        if (bits.substring(entropyBits) != expected) return null
        return entropy
    }

    fun isValid(mnemonic: String): Boolean = entropyFromMnemonic(mnemonic) != null

    /** The 64-byte BIP-39 seed. An empty passphrase matches every other wallet's default account. */
    fun seed(mnemonic: String, passphrase: String = ""): ByteArray {
        val password = Normalizer.normalize(mnemonic, Normalizer.Form.NFKD).toCharArray()
        val salt = Normalizer.normalize("mnemonic" + passphrase, Normalizer.Form.NFKD)
            .toByteArray(Charsets.UTF_8)
        val spec = PBEKeySpec(password, salt, 2048, 512)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
