package `in`.evorez.browser.wallet

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * EIP-6963 identity and legacy-property sync of the in-page provider script.
 * The icon itself is built from launcher artwork at runtime (needs Android),
 * so these tests pin the metadata contract and the placeholder seam.
 */
class WalletProviderScriptTest {
    private val template: String = WalletProviderScript.SCRIPT_TEMPLATE

    @Test
    fun `announces Evo Wallet with valid discovery metadata`() {
        assertTrue("name: 'Evo Wallet'" in template)
        assertTrue("rdns: 'in.evorez.browser'" in template)
        val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        assertTrue(uuid.containsMatchIn(template))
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
    fun `legacy chain and account properties are synced at install`() {
        // dApps that read window.ethereum.chainId / networkVersion /
        // selectedAddress directly must not see nulls ("Unknown network").
        assertTrue("function syncState()" in template)
        assertTrue("provider.networkVersion" in template)
        assertTrue("method: 'eth_chainId'" in template)
        assertTrue("method: 'eth_accounts'" in template)
    }
}
