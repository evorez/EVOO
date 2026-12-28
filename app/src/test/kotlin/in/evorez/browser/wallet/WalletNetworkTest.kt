package `in`.evorez.browser.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Network registry behaviour (Phase 1): RPC fallback ordering, explorer URL
 * building and the Sepolia testnet shape. Pure-JVM: no Android framework here,
 * so WalletManager's persistence paths are covered on-device instead.
 */
class WalletNetworkTest {
    private val sepolia = EvmChain(
        chainId = 11155111L,
        name = "Sepolia",
        rpcUrl = "https://ethereum-sepolia-rpc.publicnode.com",
        symbol = "ETH",
        explorerUrl = "https://sepolia.etherscan.io",
        rpcUrls = listOf("https://rpc.sepolia.org", "https://eth-sepolia.drpc.org"),
        testnet = true,
    )

    private val address = "0x9858EfFD232B4033E47d90003D41EC34EcaEda94"

    @Test
    fun `rpc urls put the primary first and de-duplicate fallbacks`() {
        assertEquals(
            listOf(
                "https://ethereum-sepolia-rpc.publicnode.com",
                "https://rpc.sepolia.org",
                "https://eth-sepolia.drpc.org",
            ),
            sepolia.allRpcUrls(),
        )
        val duplicated = sepolia.copy(
            rpcUrls = listOf(sepolia.rpcUrl, "https://rpc.sepolia.org"),
        )
        assertEquals(
            listOf(sepolia.rpcUrl, "https://rpc.sepolia.org"),
            duplicated.allRpcUrls(),
        )
    }

    @Test
    fun `chains default to mainnet without fallbacks`() {
        val chain = EvmChain(1L, "Ethereum", "https://eth.llamarpc.com")
        assertFalse(chain.testnet)
        assertEquals(listOf("https://eth.llamarpc.com"), chain.allRpcUrls())
        assertEquals("ETH", chain.symbol)
    }

    @Test
    fun `sepolia is a testnet with the well-known chain id hex`() {
        assertTrue(sepolia.testnet)
        assertEquals("0xaa36a7", sepolia.hexChainId())
    }

    @Test
    fun `explorer urls join base and path`() {
        assertEquals(
            "https://sepolia.etherscan.io/address/$address",
            explorerAddressUrl(sepolia, address),
        )
        assertEquals(
            "https://sepolia.etherscan.io/tx/0xabc",
            explorerTxUrl(sepolia, "0xabc"),
        )
        val slashed = sepolia.copy(explorerUrl = "https://sepolia.etherscan.io/")
        assertEquals(
            "https://sepolia.etherscan.io/address/$address",
            explorerAddressUrl(slashed, address),
        )
    }

    @Test
    fun `explorer urls are null without an explorer`() {
        val bare = EvmChain(999L, "Nowhere", "https://rpc.example.com")
        assertNull(explorerAddressUrl(bare, address))
        assertNull(explorerTxUrl(bare, "0xabc"))
    }
}
