package `in`.evorez.browser.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * EIP-6963 identity and legacy-property sync of the in-page provider script.
 * The icon itself is built from launcher artwork at runtime (needs Android),
 * so these tests pin the metadata contract and the placeholder seam.
 * Regression pins (final corrections): the EIP-6963 UUID is minted per
 * provider session (never a shared constant), and selectedAddress is never
 * synced opportunistically at install — native code gates it behind host
 * approval + unlock via accountsChanged broadcasts only.
 */
class WalletProviderScriptTest {
    private val template: String = WalletProviderScript.SCRIPT_TEMPLATE

    @Test
    fun `announces Evo Wallet with valid discovery metadata`() {
        assertTrue("name: 'Evo Wallet'" in template)
        assertTrue("rdns: 'in.evorez.browser'" in template)
    }

    @Test
    fun `uuid is minted fresh per provider session`() {
        assertTrue("uuid: sessionUuid()" in template)
        assertTrue("function sessionUuid()" in template)
        assertTrue("crypto.randomUUID" in template)
        assertFalse("7f2b9c1e-8a4d-4e5b-9c3a-1d2e3f4a5b6c" in template)
    }

    @Test
    fun `does not impersonate MetaMask`() {
        assertTrue("isMetaMask: false" in template)
        assertFalse("isMetaMask: true" in template)
        assertTrue("isEvoWallet: true" in template)
    }

    @Test
    fun `icon is a replaceable placeholder, never the blank rect`() {
        assertTrue("__EVO_WALLET_ICON__" in template)
        assertFalse("8967e8" in template)
        val built = template.replace("__EVO_WALLET_ICON__", "data:image/png;base64,AAAA")
        assertTrue("data:image/png;base64,AAAA" in built)
        assertFalse("__EVO_WALLET_ICON__" in built)
    }

    @Test
    fun `chain properties sync at install but selectedAddress does not`() {
        // Legacy chainId/networkVersion are safe to fill immediately (any
        // origin may know the wallet's chain); the account is not.
        assertTrue("function syncState()" in template)
        assertTrue("provider.networkVersion" in template)
        assertTrue("method: 'eth_chainId'" in template)
        assertFalse("method: 'eth_accounts'" in template)
        assertFalse("evo_init_accounts" in template)
        // selectedAddress may only be assigned by the accountsChanged
        // handler (native-gated broadcasts), exactly once in the script.
        assertEquals(1, template.split("provider.selectedAddress").size - 1)
    }
}
