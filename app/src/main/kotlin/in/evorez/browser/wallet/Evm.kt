package `in`.evorez.browser.wallet

import java.math.BigInteger

/** Ethereum addresses, EIP-191 message hashing and signature formatting. */
internal object Evm {
    /** EIP-55 checksummed address for a 32-byte private key. */
    fun addressOf(privateKey: ByteArray): String {
        val key = Secp256k1.privateKeyOrNull(privateKey) ?: throw IllegalArgumentException("Invalid private key")
        return addressOfPublicKey(Secp256k1.publicKey(key))
    }

    /** Checksummed address for a public point (used to verify recovered signers). */
    fun addressOfPublicKey(point: Secp256k1.Point): String =
        checksum(Keccak256.hash(Secp256k1.uncompressed(point)).copyOfRange(12, 32))

    fun checksum(bytes20: ByteArray): String {
        require(bytes20.size == 20) { "An address is 20 bytes" }
        val hex = Hex.encode(bytes20, prefix = false)
        val hash = Hex.encode(Keccak256.hash(hex.toByteArray(Charsets.UTF_8)), prefix = false)
        val builder = StringBuilder("0x")
        for (i in hex.indices) {
            val char = hex[i]
            builder.append(if (Character.digit(hash[i], 16) >= 8) char.uppercaseChar() else char)
        }
        return builder.toString()
    }

    fun isAddress(text: String?): Boolean {
        if (text == null || text.length != 42 || !text.startsWith("0x")) return false
        return text.drop(2).all { Character.digit(it, 16) >= 0 }
    }

    /** The EIP-191 prefixed digest personal_sign signs. */
    fun personalDigest(message: ByteArray): ByteArray {
        val prefix = "\u0019Ethereum Signed Message:\n${message.size}".toByteArray(Charsets.UTF_8)
        return Keccak256.hash(prefix + message)
    }

    /** Signs a 32-byte digest and returns 0x + r||s||v with v as 27/28 (EIP-191 style). */
    fun signHash(privateKey: ByteArray, digest: ByteArray): String {
        val key = Secp256k1.privateKeyOrNull(privateKey) ?: throw IllegalArgumentException("Invalid private key")
        val signature = Secp256k1.sign(key, digest)
        val out = Secp256k1.toBytes32(signature.r) + Secp256k1.toBytes32(signature.s) +
            byteArrayOf((27 + signature.recoveryId).toByte())
        return Hex.encode(out)
    }

    fun signPersonal(privateKey: ByteArray, message: ByteArray): String =
        signHash(privateKey, personalDigest(message))

    /**
     * Splits personal_sign/eth_sign params into (message, requested address).
     * Wallets receive both orders in the wild: [message, address] (viem,
     * MetaMask) and [address, message] (legacy eth_sign style). The shape
     * decides, not just our current address: an address-shaped parameter is
     * the address even when it names a different account (the caller then
     * refuses instead of silently signing for the wrong account — the
     * OpenRouter "Incorrect signature" failure mode).
     */
    fun splitSignMessageParams(first: String?, second: String?, ours: String?): Pair<String, String?> {
        fun isOurs(value: String?): Boolean =
            value != null && ours != null && value.equals(ours, ignoreCase = true)
        return when {
            isOurs(second) -> (first ?: "") to second
            isOurs(first) -> (second ?: "") to first
            isAddress(second) -> (first ?: "") to second
            isAddress(first) -> (second ?: "") to first
            else -> (first ?: "") to second
        }
    }

    fun toBigInteger(bytes: ByteArray): BigInteger =
        if (bytes.isEmpty()) BigInteger.ZERO else BigInteger(1, bytes)
}
