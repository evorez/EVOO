package `in`.evorez.browser.wallet

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device smoke test for the wallet core. Uses ONLY the public BIP-39
 * known-answer mnemonic ("abandon" x11 + "about", zero funds) on an
 * emulator. Guards: skips on physical devices, and skips if a different
 * wallet already exists in the test install — it must never overwrite a
 * real wallet. Not yet run anywhere (authored without a JDK/device).
 */
@RunWith(AndroidJUnit4::class)
@SmallTest
class WalletSmokeInstrumentedTest {
    private val testMnemonic =
        "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
    private val expectedAddress = "0x9858EfFD232B4033E47d90003D41EC34EcaEda94"

    @Test
    fun createsUnlocksDerivesAndSwitchesNetwork() = runBlocking {
        val isEmulator = Build.FINGERPRINT.contains("generic") ||
            Build.MODEL.contains("sdk") || Build.PRODUCT.contains("sdk")
        assumeTrue("emulator only", isEmulator)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        try {
            val wallet = WalletManager(context, scope)
            assumeTrue(
                "a non-test wallet already exists here",
                !wallet.created.value || wallet.address.value == expectedAddress,
            )

            wallet.createFromMnemonic(testMnemonic).getOrThrow()
            assertEquals(expectedAddress, wallet.address.value)
            assertTrue(wallet.canDerive.value)

            val second = wallet.addDerivedAccount().getOrThrow()
            assertTrue(wallet.switchAccount(second.address).isSuccess)
            assertEquals(second.address, wallet.address.value)
            assertTrue(wallet.switchAccount(expectedAddress).isSuccess)
            assertEquals(expectedAddress, wallet.address.value)

            assertTrue(wallet.switchChainFromSettings(11155111L).isSuccess)
            assertEquals(11155111L, wallet.chain.value.chainId)

            // Best-effort network read: a wei amount online, null offline —
            // the call itself must never throw.
            wallet.nativeBalanceWei(11155111L, expectedAddress)

            wallet.removeWallet()
            assertFalse(wallet.created.value)
        } finally {
            scope.cancel()
        }
    }
}
