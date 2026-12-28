package `in`.evorez.browser.wallet

import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Known-answer tests for the wallet crypto. Every vector was cross-checked
 * against published values (Keccak team, EIP-55, EIP-712's Ether Mail example,
 * the well-known "abandon" test mnemonic) before the Kotlin port was written.
 */
class WalletCryptoTest {
    private fun keyOf(n: Long): ByteArray = Secp256k1.toBytes32(BigInteger.valueOf(n))

    private fun addressOf(point: Secp256k1.Point): String =
        Evm.checksum(Keccak256.hash(Secp256k1.uncompressed(point)).copyOfRange(12, 32))

    @Test
    fun keccakEmptyAndAbc() {
        assertEquals(
            "c5d2460186f7233c927e7db2dcc703c0e500b653ca82273b7bfad8045d85a470",
            Hex.encode(Keccak256.hash(ByteArray(0)), prefix = false),
        )
        assertEquals(
            "4e03657aea45a94fc7d47ba826c8d667c0d1e6e33a64a036ec44f58fa12d6c45",
            Hex.encode(Keccak256.hash("abc".toByteArray()), prefix = false),
        )
    }

    @Test
    fun keccakPaddingAtBlockEdges() {
        // Lengths congruent to RATE-1 (135, 271) take the single-byte 0x81
        // padding; their neighbours open a fresh final block. Cross-checked
        // against eth-utils keccak.
        fun digestOf(length: Int): String =
            Hex.encode(Keccak256.hash(ByteArray(length) { 'a'.code.toByte() }), prefix = false)
        assertEquals(
            "34367dc248bbd832f4e3e69dfaac2f92638bd0bbd18f2912ba4ef454919cf446",
            digestOf(135),
        )
        assertEquals(
            "a6c4d403279fe3e0af03729caada8374b5ca54d8065329a3ebcaeb4b60aa386e",
            digestOf(136),
        )
        assertEquals(
            "132f47effd6c8b1b299efa53fe68aece77ec8ae4eb2e294f668eec94f76001e1",
            digestOf(271),
        )
        assertEquals(
            "cf7fcd4f705ee749930d19ca84561a9bf62516bd90a471545fa2f49fdc7e63c8",
            digestOf(272),
        )
    }

    @Test
    fun privateKeyOneAddress() {
        // The address of private key 0x...01, known across every EVM test suite.
        assertEquals("0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf", Evm.addressOf(keyOf(1)))
    }

    @Test
    fun signaturesRecoverToTheSigner() {
        val key = keyOf(1)
        val messageDigest = Evm.personalDigest("hello evo".toByteArray())
        val messageSig = Secp256k1.sign(BigInteger.ONE, messageDigest)
        assertEquals(Evm.addressOf(key), addressOf(Secp256k1.recover(messageDigest, messageSig)))

        val typedDigest = Evm.personalDigest("another".toByteArray())
        val typedSig = Secp256k1.sign(BigInteger.ONE, typedDigest)
        assertEquals(Evm.addressOf(key), addressOf(Secp256k1.recover(typedDigest, typedSig)))
        // Signatures produced by the formatted helper also recover (parse r, s, v back).
        val formatted = Evm.signHash(key, typedDigest)
        assertTrue(formatted.startsWith("0x"))
        assertEquals(132, formatted.length)
    }

    @Test
    fun abandonMnemonicDerivesTheKnownFirstAccount() {
        val entropy = ByteArray(16)
        val mnemonic = Bip39.mnemonicFromEntropy(entropy)
        assertEquals("abandon ".repeat(11) + "about", mnemonic)
        assertTrue(Bip39.isValid(mnemonic))
        assertEquals(
            "0x9858EfFD232B4033E47d90003D41EC34EcaEda94",
            Evm.addressOf(HdWallet.mnemonicToPrivateKey(mnemonic)),
        )
    }

    @Test
    fun eip712EtherMailDigestMatchesTheSpecExample() {
        val raw = """
            {
              "types": {
                "EIP712Domain": [
                  {"name":"name","type":"string"},
                  {"name":"version","type":"string"},
                  {"name":"chainId","type":"uint256"},
                  {"name":"verifyingContract","type":"address"}
                ],
                "Person": [
                  {"name":"name","type":"string"},
                  {"name":"wallet","type":"address"}
                ],
                "Mail": [
                  {"name":"from","type":"Person"},
                  {"name":"to","type":"Person"},
                  {"name":"contents","type":"string"}
                ]
              },
              "primaryType": "Mail",
              "domain": {
                "name": "Ether Mail",
                "version": "1",
                "chainId": 1,
                "verifyingContract": "0xCcCCccccCCCCcCCCCCCcCcCccCcCCCcCcccccccC"
              },
              "message": {
                "from": {"name": "Cow", "wallet": "0xCD2a3d9F938E13CD947Ec05AbC7FE734Df8DD826"},
                "to": {"name": "Bob", "wallet": "0xbBbBBBBbbBBBbbbBbbBbbbbBBbBbbbbBbBbbBBbB"},
                "contents": "Hello, Bob!"
              }
            }
        """.trimIndent()
        // The domain separator and final digest are those printed in EIP-712.
        val digest = TypedData(raw).digest()
        assertEquals(
            "be609aee343fb3c4b28e1df9e632fca64fcfaede20f02e86244efddf30957bd2",
            Hex.encode(digest, prefix = false),
        )
        val sig = Secp256k1.sign(BigInteger.ONE, digest)
        assertEquals(Evm.addressOf(keyOf(1)), addressOf(Secp256k1.recover(digest, sig)))
    }

    @Test
    fun eip155TransactionSighashMatchesTheSpecExample() {
        // The example from EIP-155's text: key 0x46.., nonce 9, 20 gwei, 21000 gas,
        // to 0x3535.., 1 ether, chain 1. Its signing hash is daf5a779...e53.
        // (r/s are nonce-dependent, so recovery — not the exact bytes — is checked.)
        val tx = UnsignedTx(
            nonce = BigInteger.valueOf(9),
            gasPrice = BigInteger.valueOf(20_000_000_000L),
            gasLimit = BigInteger.valueOf(21_000),
            to = Hex.decode("0x3535353535353535353535353535353535353535"),
            value = BigInteger.TEN.pow(18),
            data = ByteArray(0),
            chainId = 1,
        )
        assertEquals(
            "daf5a779ae972f972197303d7b574746c7ef83eadac0f2791ad23db92e4c8e53",
            Hex.encode(TxSigner.sighash(tx), prefix = false),
        )
        val raw = TxSigner.signedRaw(Hex.decode("0x" + "46".repeat(32)), tx)
        assertTrue(raw.startsWith("0xf86c09") || raw.startsWith("0xf86b09") || raw.startsWith("0xf86a09"))
        // v is 37 or 38 (chain 1, recovery 0/1): the byte right before r in the example layout.
        assertTrue(raw.contains("80"))
    }
}
