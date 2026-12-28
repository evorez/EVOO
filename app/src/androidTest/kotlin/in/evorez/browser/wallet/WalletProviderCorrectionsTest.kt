package `in`.evorez.browser.wallet

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.print.PrintDocumentAdapter
import android.view.View
import android.widget.Button
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.FindResult
import `in`.evorez.browser.engine.HistoryItem
import `in`.evorez.browser.engine.PageState
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.engine.SessionConfig
import `in`.evorez.browser.engine.SessionDelegate
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression suite for the final pre-CI wallet corrections, driven through
 * the real provider bridge ([WalletManager.onBridgeRequest]) with a fake
 * engine session that records every native-to-page evaluation:
 *  1. wallet_addEthereumChain never switches networks (known chain is a
 *     no-op; an approved add only stores the network).
 *  2. chainChanged is emitted only on actual chain changes (not on
 *     connect, add, or re-selecting the active chain).
 *  3. eth_accounts stays empty for unauthorized origins and locked
 *     wallets; lock broadcasts accountsChanged([]).
 * Emulator-only, public BIP-39 test mnemonic, dedicated prefs partition.
 */
@RunWith(AndroidJUnit4::class)
@SmallTest
class WalletProviderCorrectionsTest {
    private val testMnemonic =
        "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
    private val expectedAddress = "0x9858EfFD232B4033E47d90003D41EC34EcaEda94"

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
        scopes.clear()
    }

    /** Minimal [EngineSession] double: fixed page state, records evaluations. */
    private class FakeSession(context: Context, url: String) : EngineSession {
        override val profile: ProfileKind = ProfileKind.Normal
        override val view: View = Button(context)
        override val state: StateFlow<PageState> = MutableStateFlow(PageState(url = url))
        override val findResult: StateFlow<FindResult> = MutableStateFlow(FindResult())
        override var delegate: SessionDelegate = object : SessionDelegate {}

        val evaluated = CopyOnWriteArrayList<String>()

        override fun load(url: String) {}
        override fun reload() {}
        override fun stop() {}
        override fun goBack() {}
        override fun goForward() {}
        override fun dismissError(): Boolean = false
        override fun history(): List<HistoryItem> = emptyList()
        override fun goToHistory(offset: Int) {}
        override fun configure(config: SessionConfig) {}
        override fun setDocumentStartScript(slot: String, script: String?): Boolean = false
        override fun evaluate(script: String, callback: ((String?) -> Unit)?) {
            evaluated += script
        }
        override fun find(query: String) {}
        override fun findNext(forward: Boolean) {}
        override fun clearFind() {}
        override fun sendMediaCommand(command: String) {}
        override fun saveState(): ByteArray? = null
        override fun restoreState(state: ByteArray): Boolean = false
        override fun captureThumbnail(maxWidthPx: Int): Bitmap? = null
        override fun createPrintAdapter(jobName: String): PrintDocumentAdapter? = null
        override fun saveArchive(path: String, callback: (Boolean) -> Unit) {}
        override fun setActive(active: Boolean) {}
        override fun attachTo(context: Context) {}
        override fun destroy() {}
    }

    private lateinit var manager: WalletManager
    private lateinit var session: FakeSession

    @Before
    fun setUp() = runBlocking {
        val isEmulator = Build.FINGERPRINT.contains("generic") ||
            Build.MODEL.contains("sdk") || Build.PRODUCT.contains("sdk")
        assumeTrue("emulator only", isEmulator)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scopes += scope
        manager = WalletManager(context, scope, "_corrections")
        if (manager.created.value) {
            assumeTrue(
                "non-test wallet present in corrections partition",
                manager.address.value == expectedAddress,
            )
            manager.removeWallet()
        }
        manager.createFromMnemonic(testMnemonic).getOrThrow()
        // Start on Sepolia so Mainnet adds/switches are observable changes.
        assertTrue(manager.switchChainFromSettings(11155111L).isSuccess)
        session = FakeSession(context, "https://example.com/")
        session.evaluated.clear()
    }

    @After
    fun removeTestWallet() {
        if (::manager.isInitialized) manager.removeWallet()
    }

    private fun request(method: String, params: JSONArray = JSONArray()): JSONObject {
        val raw = JSONObject()
            .put("id", "test-1")
            .put("method", method)
            .put("params", params)
            .toString()
        return JSONObject(manager.onBridgeRequest(session, raw))
    }

    private fun await(desc: String, cond: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            if (cond()) return
            Thread.sleep(50)
        }
        fail("timed out waiting for: $desc")
    }

    private fun awaitPending(): PendingWalletRequest {
        await("pending wallet request") { manager.pending.isNotEmpty() }
        return manager.pending.first()
    }

    private fun chainChangedCount(): Int =
        session.evaluated.count { it.contains("chainChanged") }

    @Test
    fun addKnownChainNeverSwitches() {
        val params = JSONArray().put(
            JSONObject()
                .put("chainId", "0x1")
                .put("chainName", "Ethereum")
                .put("nativeCurrency", JSONObject().put("symbol", "ETH").put("decimals", 18))
                .put("rpcUrls", JSONArray().put("https://eth.llamarpc.com")),
        )
        val reply = request("wallet_addEthereumChain", params)
        assertFalse("known chain must not wait for approval: $reply", reply.has("pending"))
        assertEquals(11155111L, manager.chain.value.chainId)
        assertTrue(manager.pending.isEmpty())
        assertEquals(0, chainChangedCount())
    }

    @Test
    fun addUnknownChainStoresWithoutSwitching() {
        val params = JSONArray().put(
            JSONObject()
                .put("chainId", "0x539")
                .put("chainName", "Corrections Testnet")
                .put("nativeCurrency", JSONObject().put("symbol", "TST").put("decimals", 18))
                .put("rpcUrls", JSONArray().put("https://rpc.example.com")),
        )
        val reply = request("wallet_addEthereumChain", params)
        assertTrue("new chain must ask first: $reply", reply.optBoolean("pending"))
        val pending = awaitPending()
        assertTrue(pending.action is WalletAction.AddChain)
        manager.approve(pending)
        await("add approval resolved in page") {
            session.evaluated.any { it.contains("__evoWalletResolve") }
        }
        assertEquals(11155111L, manager.chain.value.chainId)
        assertTrue(manager.allChains().any { it.chainId == 1337L })
        assertEquals(0, chainChangedCount())
    }

    @Test
    fun ethAccountsGatedByApprovalAndLock() {
        // Unapproved origin: empty even though the wallet is unlocked.
        var reply = request("eth_accounts")
        assertEquals(0, reply.getJSONArray("result").length())

        // Approve the connection through the real sheet path.
        reply = request("eth_requestAccounts")
        assertTrue(reply.optBoolean("pending"))
        manager.approve(awaitPending())
        await("connect resolved in page") {
            session.evaluated.any { it.contains(expectedAddress) }
        }
        // Connect broadcasts the account but must NOT emit chainChanged.
        assertEquals(0, chainChangedCount())

        reply = request("eth_accounts")
        assertEquals(expectedAddress, reply.getJSONArray("result").getString(0))

        // Locking empties eth_accounts and tells the page via accountsChanged.
        session.evaluated.clear()
        manager.lock()
        reply = request("eth_accounts")
        assertEquals(0, reply.getJSONArray("result").length())
        await("accountsChanged([]) after lock") {
            session.evaluated.any { it.contains("accountsChanged") }
        }
    }

    @Test
    fun chainChangedOnlyOnActualSwitch() {
        // Approve this origin first so broadcasts have a target session.
        val reply = request("eth_requestAccounts")
        assertTrue(reply.optBoolean("pending"))
        manager.approve(awaitPending())
        await("connect resolved in page") {
            session.evaluated.any { it.contains(expectedAddress) }
        }
        session.evaluated.clear()

        // Re-selecting the active chain: success, no event.
        assertTrue(manager.switchChainFromSettings(11155111L).isSuccess)
        assertEquals(0, chainChangedCount())

        // A real switch emits exactly one chainChanged with the new hex id.
        assertTrue(manager.switchChainFromSettings(1L).isSuccess)
        await("chainChanged broadcast") { chainChangedCount() == 1 }
        assertTrue(session.evaluated.any { it.contains("0x1") })
        assertEquals(1L, manager.chain.value.chainId)
    }
}
