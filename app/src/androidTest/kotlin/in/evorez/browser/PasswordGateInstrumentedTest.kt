package `in`.evorez.browser

import android.content.Context
import android.security.KeyStore
import androidx.test.core.app.ApplicationProvider
import `in`.evorez.browser.passwords.PasswordGate
import `in`.evorez.browser.passwords.PasswordVault
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * EVO4-18: the real gate on a real device profile — Keystore-backed
 * confirmation tag, persisted enrollment and backoff, and (critically)
 * the guarantee that locking the gate can never delete or rewrite saved
 * credentials.
 */
class PasswordGateInstrumentedTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = clean()

    @After
    fun tearDown() = clean()

    private fun clean() {
        context.getSharedPreferences(PasswordGate.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        runCatching {
            KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }.deleteEntry("evo_password_gate")
        }
        // The vault under test is this test's own; start from an empty file.
        runCatching { java.io.File(context.filesDir, "passwords/vault.json").delete() }
    }

    @Test
    fun enrollVerifyAndRemoveRoundTrip() {
        val gate = PasswordGate(context)
        assertFalse(gate.enrolled)
        assertFalse(gate.verify("1234"))

        gate.enroll("1234")
        assertTrue(gate.enrolled)
        assertTrue(gate.verify("1234"))
        assertFalse(gate.verify("0000"))

        // A fresh instance (process death) still sees the enrollment.
        val reopened = PasswordGate(context)
        assertTrue(reopened.enrolled)
        assertTrue(reopened.verify("1234"))

        reopened.remove()
        assertFalse(reopened.enrolled)
        assertFalse(reopened.verify("1234"))
        assertFalse(PasswordGate(context).enrolled)
    }

    @Test
    fun wrongPinsBackOffAndPersistAcrossInstances() {
        val gate = PasswordGate(context)
        gate.enroll("2580")
        assertFalse(gate.verify("0000"))
        assertFalse(gate.verify("1111"))
        // First two misses are free; the third starts the ladder.
        assertEquals(0L, gate.backoffRemainingMs())
        assertFalse(gate.verify("2222"))
        assertTrue(gate.backoffRemainingMs() > 0)

        // Even the correct PIN is refused during backoff...
        assertFalse(gate.verify("2580"))
        // ...and the backoff survives a fresh instance (process death).
        val reopened = PasswordGate(context)
        assertTrue(reopened.backoffRemainingMs() > 0)
        assertEquals(3, reopened.failuresSoFar())
    }

    @Test
    fun lockingTheGateNeverTouchesSavedCredentials() {
        val gate = PasswordGate(context)
        val vault = PasswordVault(context)
        assertTrue(vault.unlock())
        assertTrue(vault.add("example.com", "user@example.com", "s3cret-value"))
        vault.lock()

        gate.enroll("1234")
        repeat(4) { gate.verify("9999") } // drive the backoff hard
        assertTrue(gate.backoffRemainingMs() > 0)

        // Credentials are all still there after the gate locks us out.
        val reopenedVault = PasswordVault(context)
        assertTrue(reopenedVault.unlock())
        val entries = reopenedVault.findForHost("example.com")
        assertEquals(1, entries.size)
        assertEquals("s3cret-value", entries.single().password)
        reopenedVault.lock()
    }

    @Test
    fun reEnrollmentReplacesThePin() {
        val gate = PasswordGate(context)
        gate.enroll("1111")
        gate.enroll("2222")
        assertFalse(gate.verify("1111"))
        assertTrue(gate.verify("2222"))
    }
}
