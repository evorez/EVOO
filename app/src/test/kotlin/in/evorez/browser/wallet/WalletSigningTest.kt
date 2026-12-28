package `in`.evorez.browser.wallet

import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Signing vectors cross-checked against eth-account (the audited Python
 * signer) and an independent Python RFC 6979 implementation: private key 1,
 * deterministic nonces, EIP-155 legacy signing and low-s enforcement.
 */
class WalletSigningTest {
    private val keyBytes: ByteArray = Secp256k1.toBytes32(BigInteger.ONE)

    @Test
    fun `rfc6979 signature matches eth-account for the same digest`() {
        val digest = Keccak256.hash("hello evo wallet".toByteArray(Charsets.UTF_8))
        val signature = Secp256k1.sign(BigInteger.ONE, digest)
        assertEquals(
            BigInteger("b83d8cbfe4ac97e3bfa00e112886031b50f866030cc3225fcbbe93f902693bac", 16),
            signature.r,
        )
        assertEquals(
            BigInteger("ae85c5b5e80442d9286d75071f1677dfe3edfd0cd5fc40dd4b330fe17ecb3a7", 16),
            signature.s,
        )
        assertEquals(1, signature.recoveryId)
    }

    @Test
    fun `signing is deterministic`() {
        val digest = Keccak256.hash("same input twice".toByteArray(Charsets.UTF_8))
        val first = Secp256k1.sign(BigInteger.ONE, digest)
        val second = Secp256k1.sign(BigInteger.ONE, digest)
        assertEquals(first, second)
    }

    @Test
    fun `signatures are low-s and recover to the signer`() {
        val publicKey = Secp256k1.publicKey(BigInteger.ONE)
        for (word in listOf("a", "evo", "sepolia", "another digest")) {
            val digest = Keccak256.hash(word.toByteArray(Charsets.UTF_8))
            val signature = Secp256k1.sign(BigInteger.ONE, digest)
            assertTrue(signature.s <= Secp256k1.N.shiftRight(1))
            assertEquals(publicKey, Secp256k1.recover(digest, signature))
        }
    }

    @Test
    fun `eip1559 type-2 raw transaction matches eth-account`() {
        val tx = UnsignedTx1559(
            chainId = 11155111L,
            nonce = BigInteger.valueOf(5),
            maxPriorityFeePerGas = BigInteger.valueOf(1_500_000_000L),
            maxFeePerGas = BigInteger.valueOf(30_000_000_000L),
            gasLimit = BigInteger.valueOf(50_000),
            to = Hex.decode("0x9858EfFD232B4033E47d90003D41EC34EcaEda94"),
            value = BigInteger("250000000000000000"),
            data = ByteArray(0),
        )
        assertEquals(
            "0x02f87683aa36a7058459682f008506fc23ac0082c350949858effd232b4033e47d90003d41ec34ecaeda94" +
                "8803782dace9d9000080c001a00b6a54710f65de30e6fcde9526192b75e906314964a446fa874f8b42dd123e6d" +
                "a04dda889a6e3fc8470c2c971240e3be8f676c5ed11e5b33fd0536f9b7feace431",
            TxSigner.signedRaw1559(keyBytes, tx),
        )
    }

    @Test
    fun `eip155 legacy raw transaction matches eth-account`() {
        val tx = UnsignedTx(
            nonce = BigInteger.valueOf(5),
            gasPrice = BigInteger.valueOf(20_000_000_000L),
            gasLimit = BigInteger.valueOf(21_000),
            to = Hex.decode("0x9858EfFD232B4033E47d90003D41EC34EcaEda94"),
            value = BigInteger("250000000000000000"),
            data = ByteArray(0),
            chainId = 11155111L,
        )
        assertEquals(
            "0xf870058504a817c800825208949858effd232b4033e47d90003d41ec34ecaeda94" +
                "8803782dace9d90000808401546d72a079220f3de96c3a6219a9ab4d90d6d368732c" +
                "348b0febf17fc2ed12e0579a8e0fa0067d0ee4000542d55cb2b08615fdaacb7a08a3" +
                "21568dca8aad1813264823671f",
            TxSigner.signedRaw(keyBytes, tx),
        )
    }
}
