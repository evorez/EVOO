package `in`.evorez.browser.wallet

import java.math.BigInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * BIP-32 derivation of EVM accounts, m/44'/60'/0'/0/<index> (the path
 * MetaMask and Brave use). Account 0 is the default every wallet shows;
 * successive indices derive sibling accounts from the same seed.
 */
internal object HdWallet {
    fun ethereumPrivateKey(seed: ByteArray, accountIndex: Int = 0): ByteArray {
        require(accountIndex >= 0) { "Account index must be >= 0" }
        var parts = master(seed)
        for (index in path(accountIndex)) parts = child(parts.first, parts.second, index)
        return Secp256k1.toBytes32(parts.first)
    }

    fun mnemonicToPrivateKey(mnemonic: String, accountIndex: Int = 0): ByteArray =
        ethereumPrivateKey(Bip39.seed(mnemonic), accountIndex)

    private fun path(accountIndex: Int): List<Int> = listOf(
        44 or HARDENED, 60 or HARDENED, 0 or HARDENED, 0, accountIndex,
    )

    private const val HARDENED = 0x80000000.toInt()

    private fun master(seed: ByteArray): Pair<BigInteger, ByteArray> {
        val digest = hmacSha512("Bitcoin seed".toByteArray(Charsets.UTF_8), seed)
        return BigInteger(1, digest.copyOfRange(0, 32)) to digest.copyOfRange(32, 64)
    }

    private fun child(key: BigInteger, chainCode: ByteArray, index: Int): Pair<BigInteger, ByteArray> {
        val data = if (index and HARDENED != 0) {
            byteArrayOf(0) + Secp256k1.toBytes32(key) + serial32(index)
        } else {
            Secp256k1.compressed(Secp256k1.publicKey(key)) + serial32(index)
        }
        val digest = hmacSha512(chainCode, data)
        val childKey = BigInteger(1, digest.copyOfRange(0, 32)).add(key).mod(Secp256k1.N)
        require(childKey.signum() > 0) { "Derived an invalid child key" }
        return childKey to digest.copyOfRange(32, 64)
    }

    private fun serial32(index: Int): ByteArray = byteArrayOf(
        (index ushr 24).toByte(), (index ushr 16).toByte(), (index ushr 8).toByte(), index.toByte(),
    )

    private fun hmacSha512(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA512")
        mac.init(SecretKeySpec(key, "HmacSHA512"))
        return mac.doFinal(data)
    }
}
