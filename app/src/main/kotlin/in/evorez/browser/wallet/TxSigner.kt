package `in`.evorez.browser.wallet

import java.math.BigInteger

/**
 * An EIP-1559 (type-2) transaction. No access list entries are ever
 * attached by EVO — the empty list keeps the encoding simple and valid.
 */
data class UnsignedTx1559(
    val chainId: Long,
    val nonce: BigInteger,
    val maxPriorityFeePerGas: BigInteger,
    val maxFeePerGas: BigInteger,
    val gasLimit: BigInteger,
    val to: ByteArray?,
    val value: BigInteger,
    val data: ByteArray,
)

/** A legacy transaction, signed with EIP-155 replay protection for its chain. */
data class UnsignedTx(
    val nonce: BigInteger,
    val gasPrice: BigInteger,
    val gasLimit: BigInteger,
    val to: ByteArray?,
    val value: BigInteger,
    val data: ByteArray,
    val chainId: Long,
)

/**
 * Legacy EIP-155 signing: works on every EVM chain (including post-London ones,
 * which still accept legacy transactions). The sighash and structure are checked
 * against the EIP-155 example in WalletCryptoTest.
 */
internal object TxSigner {
    private const val TYPE_1559: Byte = 0x02

    fun sighash(tx: UnsignedTx): ByteArray =
        Keccak256.hash(Rlp.encode(signingFields(tx)))

    fun signedRaw(privateKey: ByteArray, tx: UnsignedTx): String {
        val key = Secp256k1.privateKeyOrNull(privateKey) ?: throw IllegalArgumentException("Invalid private key")
        val signature = Secp256k1.sign(key, sighash(tx))
        val v = BigInteger.valueOf(tx.chainId).multiply(BigInteger.valueOf(2))
            .add(BigInteger.valueOf(35L + signature.recoveryId))
        val raw = Rlp.encode(
            listOf(
                tx.nonce, tx.gasPrice, tx.gasLimit,
                tx.to ?: ByteArray(0), tx.value, tx.data,
                v, signature.r, signature.s,
            ),
        )
        return Hex.encode(raw)
    }

    fun sighash1559(tx: UnsignedTx1559): ByteArray =
        Keccak256.hash(byteArrayOf(TYPE_1559) + Rlp.encode(signingFields1559(tx)))

    fun signedRaw1559(privateKey: ByteArray, tx: UnsignedTx1559): String {
        val key = Secp256k1.privateKeyOrNull(privateKey)
            ?: throw IllegalArgumentException("Invalid private key")
        val signature = Secp256k1.sign(key, sighash1559(tx))
        val raw = byteArrayOf(TYPE_1559) + Rlp.encode(
            signingFields1559(tx) + listOf(
                BigInteger.valueOf(signature.recoveryId.toLong()),
                signature.r,
                signature.s,
            ),
        )
        return Hex.encode(raw)
    }

    private fun signingFields1559(tx: UnsignedTx1559): List<Any> = listOf(
        BigInteger.valueOf(tx.chainId), tx.nonce, tx.maxPriorityFeePerGas,
        tx.maxFeePerGas, tx.gasLimit,
        tx.to ?: ByteArray(0), tx.value, tx.data, emptyList<Any>(),
    )

    private fun signingFields(tx: UnsignedTx): List<Any> = listOf(
        tx.nonce, tx.gasPrice, tx.gasLimit,
        tx.to ?: ByteArray(0), tx.value, tx.data,
        BigInteger.valueOf(tx.chainId), BigInteger.ZERO, BigInteger.ZERO,
    )
}
