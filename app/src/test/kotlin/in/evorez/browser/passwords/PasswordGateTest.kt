package `in`.evorez.browser.passwords

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * EVO4-18: the PIN gate's pure maths.
 *
 * The PIN is never stored and never encrypts credentials; verification is
 * a Keystore-keyed confirmation tag over a PBKDF2 stretch of the PIN.
 * These tests pin the format rules, the backoff ladder, and the tag
 * computation (deterministic for the right PIN, different for a wrong
 * PIN, a wrong salt, or a wrong key).
 */
class PasswordGateTest {

    private val key = PasswordGate.testKey(ByteArray(32) { (it * 7 + 1).toByte() })
    private val salt = ByteArray(16) { (it * 3 + 5).toByte() }

    @Test
    fun acceptsExactlyFourDigits() {
        assertTrue(PasswordGate.isValidPin("0000"))
        assertTrue(PasswordGate.isValidPin("1234"))
        assertTrue(PasswordGate.isValidPin("9876"))
    }

    @Test
    fun rejectsAnythingElse() {
        assertFalse(PasswordGate.isValidPin(""))
        assertFalse(PasswordGate.isValidPin("123"))
        assertFalse(PasswordGate.isValidPin("12345"))
        assertFalse(PasswordGate.isValidPin("12a4"))
        assertFalse(PasswordGate.isValidPin(" 123"))
        assertFalse(PasswordGate.isValidPin("123 "))
        assertFalse(PasswordGate.isValidPin("١٢٣٤")) // non-ASCII digits
    }

    @Test
    fun backoffLadderIsBoundedAndGrows() {
        assertEquals(0L, PasswordGate.backoffMs(0))
        assertEquals(0L, PasswordGate.backoffMs(1))
        assertEquals(0L, PasswordGate.backoffMs(2))
        assertEquals(30_000L, PasswordGate.backoffMs(3))
        assertEquals(60_000L, PasswordGate.backoffMs(4))
        assertEquals(120_000L, PasswordGate.backoffMs(5))
        assertEquals(300_000L, PasswordGate.backoffMs(6))
        assertEquals(900_000L, PasswordGate.backoffMs(7))
        assertEquals(3_600_000L, PasswordGate.backoffMs(8))
        assertEquals(3_600_000L, PasswordGate.backoffMs(1000))
    }

    @Test
    fun deriveKeyIs32BytesAndDeterministic() {
        val a = PasswordGate.deriveKeyBytes("1234", salt)
        val b = PasswordGate.deriveKeyBytes("1234", salt)
        assertEquals(32, a.size)
        assertArrayEquals(a, b)
    }

    @Test
    fun confirmationTagMatchesOnlyForTheRightPinSaltAndKey() {
        val tag = PasswordGate.computeKcv(key, "1234", salt)
        // Same inputs -> same tag (otherwise verification could never pass).
        assertArrayEquals(tag, PasswordGate.computeKcv(key, "1234", salt))
        // Wrong PIN -> different tag.
        assertFalse(tag.contentEquals(PasswordGate.computeKcv(key, "1235", salt)))
        // Wrong salt -> different tag.
        val otherSalt = ByteArray(16) { (it * 5 + 2).toByte() }
        assertFalse(tag.contentEquals(PasswordGate.computeKcv(key, "1234", otherSalt)))
        // Wrong Keystore key -> different tag (no offline oracle from files).
        val otherKey = PasswordGate.testKey(ByteArray(32) { (it * 11 + 3).toByte() })
        assertFalse(tag.contentEquals(PasswordGate.computeKcv(otherKey, "1234", salt)))
    }

    @Test
    fun stretchedPinsDifferForEveryDigitChange() {
        val base = PasswordGate.deriveKeyBytes("1234", salt)
        for (candidate in listOf("0234", "1134", "1294", "1230", "4321")) {
            assertFalse(
                "derived key must change for $candidate",
                base.contentEquals(PasswordGate.deriveKeyBytes(candidate, salt)),
            )
        }
    }
}
