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
}
