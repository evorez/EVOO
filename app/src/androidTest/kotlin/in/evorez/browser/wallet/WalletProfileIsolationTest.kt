package `in`.evorez.browser.wallet

import android.content.Context
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import `in`.evorez.browser.engine.ProfileKind
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 13 regression suite: per-profile isolation, legacy-partition
 * preservation, locking semantics and account switching. Emulator-only and
 * guarded against installs holding a non-test wallet (public BIP-39 test
 * mnemonic with zero funds only). Not yet run anywhere.
 */
@RunWith(AndroidJUnit4::class)
@SmallTest
class WalletProfileIsolationTest {
    private val testMnemonic =
        "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
    private val expectedAddress = "0x9858EfFD232B4033E47d90003D41EC34EcaEda94"
    private val watchAddress = "0x2B5AD5c4795c026514f8317c7a215E218DcCD6cF"

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
        scopes.clear()
    }

    private fun manager(context: Context, suffix: String): WalletManager {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scopes += scope
        return WalletManager(context, scope, suffix)
    }

    /** Returns a clean manager for [suffix], or skips the test when unsafe. */
    private fun cleanManager(context: Context, suffix: String): WalletManager {
        val isEmulator = Build.FINGERPRINT.contains("generic") ||
            Build.MODEL.contains("sdk") || Build.PRODUCT.contains("sdk")
        assumeTrue("emulator only", isEmulator)
        val manager = manager(context, suffix)
        if (manager.created.value) {
            // A leftover from an interrupted earlier run of THIS test is safe
            // to clear; anything else must never be touched.
            assumeTrue(
                "non-test wallet present in partition '$suffix'",
                manager.address.value == expectedAddress,
            )
            manager.removeWallet()
        }
        return manager
    }

    @Test
    fun namedProfileStartsEmptyAndLegacyVaultStaysPut() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val normal = cleanManager(context, walletStorageSuffix(ProfileKind.Normal)!!)
        val named = cleanManager(
            context,
            walletStorageSuffix(ProfileKind.Named("Work"))!!,
        )
        try {
            // The legacy wallet belongs to Normal only — never to named profiles.
            assertFalse(named.created.value)
            assertNull(named.address.value)

            normal.createFromMnemonic(testMnemonic).getOrThrow()
            assertEquals(expectedAddress, normal.address.value)
            // Pre-isolation location preserved byte-for-byte (no forced move).
            assertTrue(File(context.filesDir, "wallet/vault.json").exists())
            assertFalse(named.created.value)

            // The named profile can hold an independent wallet of its own.
            named.createFromMnemonic(testMnemonic).getOrThrow()
            assertEquals(expectedAddress, named.address.value)
            assertTrue(
                File(context.filesDir, "wallet${named.storageSuffix}/vault.json").exists(),
            )
        } finally {
            normal.removeWallet()
            named.removeWallet()
        }
    }

    @Test
    fun lockBlocksSigningActionsUntilUnlock() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = cleanManager(context, "")
        try {
            manager.createFromMnemonic(testMnemonic).getOrThrow()
            assertTrue(manager.unlocked.value)

            manager.lock()
            assertFalse(manager.unlocked.value)
            assertTrue(manager.addDerivedAccount().isFailure)

            assertTrue(manager.unlock())
            assertTrue(manager.unlocked.value)
            assertTrue(manager.addDerivedAccount().isSuccess)
        } finally {
            manager.removeWallet()
        }
    }

    @Test
    fun accountSwitchingWatchOnlyAndRemovalGuards() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = cleanManager(context, "")
        try {
            manager.createFromMnemonic(testMnemonic).getOrThrow()
            val second = manager.addDerivedAccount().getOrThrow()
            assertEquals(2, manager.accounts.value.size)

            assertTrue(manager.switchAccount(second.address).isSuccess)
            assertEquals(second.address, manager.activeAccount.value?.address)
            assertEquals(second.address, manager.signingAddress())

            val watch = manager.addWatchAccount(watchAddress, "Watch").getOrThrow()
            assertTrue(manager.switchAccount(watch.address).isSuccess)
            assertNull(manager.signingAddress())

            // Active account and the primary vault account refuse removal.
            assertTrue(manager.removeAccount(watch.address).isFailure)
            assertTrue(manager.switchAccount(expectedAddress).isSuccess)
            assertTrue(manager.removeAccount(expectedAddress).isFailure)
            assertTrue(manager.removeAccount(watch.address).isSuccess)

            manager.renameAccount(second.address, "Savings")
            assertEquals(
                "Savings",
                manager.accounts.value.first { it.address == second.address }.label,
            )
        } finally {
            manager.removeWallet()
        }
    }

    @Test
    fun brokenVaultRecoveryVerifiesBeforeReplacing() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val firstManager = cleanManager(context, "")
        val vaultFile = File(context.filesDir, "wallet/vault.json")
        try {
            firstManager.createFromMnemonic(testMnemonic).getOrThrow()
            assertTrue(firstManager.addDerivedAccount().isSuccess)
            firstManager.lock()

            // Healthy vault: recovery must refuse without touching the file.
            val healthyBytes = vaultFile.readBytes()
            assertTrue(firstManager.recoverBrokenVault(testMnemonic).isFailure)
            assertTrue(healthyBytes.contentEquals(vaultFile.readBytes()))

            // Break the ciphertext through the JSON itself: still valid
            // base64, so the read reaches the GCM tag check and fails there.
            val payload = org.json.JSONObject(vaultFile.readText())
            val data = payload.getString("data")
            val corrupted = (if (data[0] == 'A') 'B' else 'A') + data.substring(1)
            payload.put("data", corrupted)
            vaultFile.writeText(payload.toString())

            val brokenManager = manager(context, "")
            assertFalse(brokenManager.unlock())
            assertTrue(brokenManager.vaultBroken.value)

            // Valid phrase for a DIFFERENT wallet: refuse, file untouched.
            val corruptedBytes = vaultFile.readBytes()
            val wrong = brokenManager.recoverBrokenVault(
                "legal winner thank year wave sausage worth useful legal winner thank yellow",
            )
            assertTrue(wrong.isFailure)
            assertTrue(corruptedBytes.contentEquals(vaultFile.readBytes()))

            // Correct phrase: verifies, restores, accounts preserved, and the
            // pre-recovery backup is kept as the rollback artifact.
            brokenManager.recoverBrokenVault(testMnemonic).getOrThrow()
            assertEquals(expectedAddress, brokenManager.address.value)
            assertTrue(brokenManager.unlocked.value)
            assertFalse(brokenManager.vaultBroken.value)
            assertEquals(2, brokenManager.accounts.value.size)
            assertTrue(File(context.filesDir, "wallet/vault.json.recovery.bak").exists())
        } finally {
            firstManager.removeWallet()
        }
    }

    @Test
    fun strongProtectionUnavailableWithoutEnrolledStrongBiometric() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = cleanManager(context, "")
        try {
            manager.createFromMnemonic(testMnemonic).getOrThrow()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                assumeTrue(
                    "requires an environment without an enrolled strong biometric",
                    !manager.strongBiometricAvailable(),
                )
                // Cannot be armed without an enrolled strong biometric, and
                // the vault must remain on the standard key, fully usable.
                assertNull(manager.prepareStrongProtectionCipher())
                assertFalse(manager.authBound.value)
            }
            manager.lock()
            assertTrue(manager.unlock())
        } finally {
            manager.removeWallet()
        }
    }
}
