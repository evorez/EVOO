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

    @Test
    fun `rfc6979 second key matches eth-account`() {
        val key2 = BigInteger.valueOf(2)
        val digest = Keccak256.hash("sepolia test 11155111".toByteArray(Charsets.UTF_8))
        val signature = Secp256k1.sign(key2, digest)
        assertEquals(
            BigInteger("30fb7c70dd42b9aeb9720bfef90bde1d91274a18afb7b1d8f84734053e53b669", 16),
            signature.r,
        )
        assertEquals(
            BigInteger("19022730bfc813b8085bdcadbed837555178776575e1de4318285276892498a8", 16),
            signature.s,
        )
        assertEquals(1, signature.recoveryId)
    }

    @Test
    fun `personal_sign matches eth-account for key two`() {
        val key2Bytes = Secp256k1.toBytes32(BigInteger.valueOf(2))
        val expected = "0x" +
            "9bc682e9f6f30bde13c466b808900dc7d8d89d5d9b71e580f206f71a149c018c" +
            "7daa06cb5e3a0a6bbd3d825d31ece8130859e302da9670f543e89a21add786c5" +
            "1c"
        assertEquals(
            expected,
            Evm.signPersonal(key2Bytes, "hello".toByteArray(Charsets.UTF_8)),
        )
    }

    @Test
    fun `eip155 legacy contract-call raw matches eth-account`() {
        val approveData = Hex.decode(
            "0x095ea7b3" +
                "0000000000000000000000009858effd232b4033e47d90003d41ec34ecaeda94" +
                "f".repeat(64),
        )
        val tx = UnsignedTx(
            nonce = BigInteger.valueOf(9),
            gasPrice = BigInteger.valueOf(25_000_000_000L),
            gasLimit = BigInteger.valueOf(46_000),
            to = Hex.decode("0x3535353535353535353535353535353535353535"),
            value = BigInteger.ZERO,
            data = approveData,
            chainId = 11155111L,
        )
        assertEquals(
            "0xf8ad098505d21dba0082b3b094353535353535353535353535353535353535353580b844095ea7b3" +
                "0000000000000000000000009858effd232b4033e47d90003d41ec34ecaeda94" +
                "f".repeat(64) +
                "8401546d72a09b2a1342d54599a1e75ccdccca87a3e5eee96661ae46337e0f2e8bb69d0587a1a0" +
                "50612c7bdac84b78597a348a035994f1666e2724a333a336b1768aca175304f0",
            TxSigner.signedRaw(keyBytes, tx),
        )
    }

    @Test
    fun `personal_sign matches eth-account for a long SIWE-shaped message`() {
        // EIP-4361 shape as sent by OpenRouter-style sign-in for key 1's
        // address; 286 bytes forces multi-block Keccak in personalDigest.
        val siwe = listOf(
            "openrouter.ai wants you to sign in with your Ethereum account:",
            "0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf",
            "",
            "Sign in with Ethereum to the app.",
            "",
            "URI: https://openrouter.ai/",
            "Version: 1",
            "Chain ID: 1",
            "Nonce: x9Kd2pQa",
            "Issued At: 2026-12-28T07:00:00.000Z",
            "Expiration Time: 2026-12-28T07:10:00.000Z",
        ).joinToString("\n")
        assertEquals(
            "0xcb679b0a252a0317f92db732f1f52084f0d4a22ef1ee8cab8b687f7a351dfa616e8698526701899a3ea0bee391ebe30d1167fd6a9d0552f666e816989e25c2a31c",
            Evm.signPersonal(keyBytes, siwe.toByteArray(Charsets.UTF_8)),
        )
    }

    @Test
    fun `sign message params split by shape in both orders`() {
        val ours = "0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf"
        val other = "0x000000000000000000000000000000000000dEaD"
        val message = "hello"
        // [message, address] (viem / MetaMask order)
        assertEquals(message to ours, Evm.splitSignMessageParams(message, ours, ours))
        assertEquals(message to other, Evm.splitSignMessageParams(message, other, ours))
        // [address, message] (legacy order)
        assertEquals(message to ours, Evm.splitSignMessageParams(ours, message, ours))
        assertEquals(message to other, Evm.splitSignMessageParams(other, message, ours))
        // Hex-encoded message (what viem sends) is not address-shaped.
        val hex = "0x68656c6c6f"
        assertEquals(hex to ours, Evm.splitSignMessageParams(hex, ours, ours))
        assertEquals(hex to other, Evm.splitSignMessageParams(other, hex, ours))
        // No address anywhere: keep the conventional assumption.
        assertEquals(message to null, Evm.splitSignMessageParams(message, null, ours))
    }

    @Test
    fun `legacy contract-creation raw matches eth-account`() {
        val initCode = ByteArray(512) { (it % 256).toByte() }
        val tx = UnsignedTx(
            nonce = BigInteger.valueOf(3),
            gasPrice = BigInteger.valueOf(20_000_000_000L),
            gasLimit = BigInteger.valueOf(500_000),
            to = null,
            value = BigInteger.ZERO,
            data = initCode,
            chainId = 11155111L,
        )
        assertEquals(
            "0xf90257038504a817c8008307a1208080b90200000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f202122232425262728292a2b2c2d2e2f303132333435363738393a3b3c3d3e3f404142434445464748494a4b4c4d4e4f505152535455565758595a5b5c5d5e5f606162636465666768696a6b6c6d6e6f707172737475767778797a7b7c7d7e7f808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9fa0a1a2a3a4a5a6a7a8a9aaabacadaeafb0b1b2b3b4b5b6b7b8b9babbbcbdbebfc0c1c2c3c4c5c6c7c8c9cacbcccdcecfd0d1d2d3d4d5d6d7d8d9dadbdcdddedfe0e1e2e3e4e5e6e7e8e9eaebecedeeeff0f1f2f3f4f5f6f7f8f9fafbfcfdfeff000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f202122232425262728292a2b2c2d2e2f303132333435363738393a3b3c3d3e3f404142434445464748494a4b4c4d4e4f505152535455565758595a5b5c5d5e5f606162636465666768696a6b6c6d6e6f707172737475767778797a7b7c7d7e7f808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9fa0a1a2a3a4a5a6a7a8a9aaabacadaeafb0b1b2b3b4b5b6b7b8b9babbbcbdbebfc0c1c2c3c4c5c6c7c8c9cacbcccdcecfd0d1d2d3d4d5d6d7d8d9dadbdcdddedfe0e1e2e3e4e5e6e7e8e9eaebecedeeeff0f1f2f3f4f5f6f7f8f9fafbfcfdfeff8401546d71a0f5818ea16f816ef085b4dfd132f5c84ae2de9b938ad8a01f035343dd9419916ba0488b75f3e28582a698409185cb0cf8ff95b99174bc23a95056b15a45fdd3d9f0",
            TxSigner.signedRaw(keyBytes, tx),
        )
    }

    @Test
    fun `eip1559 contract-creation raw matches eth-account`() {
        val initCode = ByteArray(512) { (it % 256).toByte() }
        val tx = UnsignedTx1559(
            chainId = 11155111L,
            nonce = BigInteger.valueOf(4),
            maxPriorityFeePerGas = BigInteger.valueOf(1_500_000_000L),
            maxFeePerGas = BigInteger.valueOf(30_000_000_000L),
            gasLimit = BigInteger.valueOf(600_000),
            to = null,
            value = BigInteger.ZERO,
            data = initCode,
        )
        assertEquals(
            "0x02f9025d83aa36a7048459682f008506fc23ac00830927c08080b90200000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f202122232425262728292a2b2c2d2e2f303132333435363738393a3b3c3d3e3f404142434445464748494a4b4c4d4e4f505152535455565758595a5b5c5d5e5f606162636465666768696a6b6c6d6e6f707172737475767778797a7b7c7d7e7f808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9fa0a1a2a3a4a5a6a7a8a9aaabacadaeafb0b1b2b3b4b5b6b7b8b9babbbcbdbebfc0c1c2c3c4c5c6c7c8c9cacbcccdcecfd0d1d2d3d4d5d6d7d8d9dadbdcdddedfe0e1e2e3e4e5e6e7e8e9eaebecedeeeff0f1f2f3f4f5f6f7f8f9fafbfcfdfeff000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f202122232425262728292a2b2c2d2e2f303132333435363738393a3b3c3d3e3f404142434445464748494a4b4c4d4e4f505152535455565758595a5b5c5d5e5f606162636465666768696a6b6c6d6e6f707172737475767778797a7b7c7d7e7f808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9fa0a1a2a3a4a5a6a7a8a9aaabacadaeafb0b1b2b3b4b5b6b7b8b9babbbcbdbebfc0c1c2c3c4c5c6c7c8c9cacbcccdcecfd0d1d2d3d4d5d6d7d8d9dadbdcdddedfe0e1e2e3e4e5e6e7e8e9eaebecedeeeff0f1f2f3f4f5f6f7f8f9fafbfcfdfeffc001a050f07e8e5b6db4e1edec1ad6f7939d0c68363e59391a5616127152ea2cd6720ca01febe520107f82353605f0418d8a416b199f9c184922b3d1a05fec100ea04ad1",
            TxSigner.signedRaw1559(keyBytes, tx),
        )
    }
}
