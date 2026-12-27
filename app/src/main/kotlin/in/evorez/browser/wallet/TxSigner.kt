package `in`.evorez.browser.wallet

import java.math.BigInteger

/** A legacy transaction, signed with EIP-155 replay protection for its chain. */
internal data class UnsignedTx(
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

    private fun signingFields(tx: UnsignedTx): List<Any> = listOf(
        tx.nonce, tx.gasPrice, tx.gasLimit,
        tx.to ?: ByteArray(0), tx.value, tx.data,
        BigInteger.valueOf(tx.chainId), BigInteger.ZERO, BigInteger.ZERO,
    )
}
