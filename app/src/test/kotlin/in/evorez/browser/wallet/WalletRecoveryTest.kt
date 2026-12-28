package `in`.evorez.browser.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Recovery-credential verification (pre-CI correction 2): the pure check
 * that runs BEFORE any encrypted wallet data may be replaced. Addresses are
 * the well-known BIP-39 test vectors (cross-checked with eth-account).
 */
class WalletRecoveryTest {
    private val abandonPhrase =
        "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
    private val abandonAddress = "0x9858EfFD232B4033E47d90003D41EC34EcaEda94"
    private val legalPhrase =
        "legal winner thank year wave sausage worth useful legal winner thank yellow"
    private val legalAddress = "0x58A57ed9d8d624cBD12e2C467D34787555bB1b25"

    @Test
    fun `matching phrase verifies against the known address`() {
        assertEquals(
            abandonAddress,
            verifyRecoveryPhrase(abandonPhrase, abandonAddress).getOrThrow(),
        )
        // Case-insensitive expected address (checksummed vs stored forms).
        assertTrue(verifyRecoveryPhrase(abandonPhrase, abandonAddress.lowercase()).isSuccess)
    }

    @Test
    fun `valid phrase for a different wallet is refused`() {
        val result = verifyRecoveryPhrase(legalPhrase, abandonAddress)
        assertTrue(result.isFailure)
        assertEquals(
            "That phrase belongs to a different wallet",
            result.exceptionOrNull()?.message,
        )
    }

    @Test
    fun `unknown expected address accepts any valid phrase`() {
        assertEquals(
            legalAddress,
            verifyRecoveryPhrase(legalPhrase, null).getOrThrow(),
        )
    }

    @Test
    fun `bad checksum is refused`() {
        // Twelve words, but the checksum word is wrong for this entropy.
        val result = verifyRecoveryPhrase(
            "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon zoo",
            null,
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun `garbage input is refused`() {
        assertTrue(verifyRecoveryPhrase("not a phrase", null).isFailure)
        assertTrue(verifyRecoveryPhrase("", null).isFailure)
        assertTrue(verifyRecoveryPhrase(abandonPhrase + " extra", null).isFailure)
    }
}
