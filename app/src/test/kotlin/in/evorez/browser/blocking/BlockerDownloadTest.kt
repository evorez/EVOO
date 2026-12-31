package `in`.evorez.browser.blocking

import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * EVO-03 update-pipeline guarantees: a truncated or stub download never
 * replaces the known-good list, and failure reasons shown in Settings are
 * fixed friendly strings — never raw socket errors (local IP/port) as the
 * old UI leaked.
 */
class BlockerDownloadTest {

    @Test
    fun acceptsAFullDownloadOverAnOlderOne() {
        assertTrue(BlockerManager.acceptDownload(newLines = 85_887, previousLines = 85_000))
    }

    @Test
    fun rejectsATruncatedUpdate() {
        assertFalse(BlockerManager.acceptDownload(newLines = 900, previousLines = 85_887))
        assertFalse(BlockerManager.acceptDownload(newLines = 49_999, previousLines = 100_000))
    }

    @Test
    fun acceptsHalfOrMoreOfThePreviousList() {
        assertTrue(BlockerManager.acceptDownload(newLines = 50_000, previousLines = 100_000))
    }

    @Test
    fun rejectsStubsAndEmptyBodies() {
        assertFalse(BlockerManager.acceptDownload(newLines = 0, previousLines = 0))
        assertFalse(BlockerManager.acceptDownload(newLines = 3, previousLines = 0))
        assertFalse(BlockerManager.acceptDownload(newLines = 3, previousLines = 500))
    }

    @Test
    fun firstDownloadMustStillLookLikeAFullList() {
        // EVO4-10: a first download used to be accepted at 10 lines, so a
        // stub/error body became "the list" and shadowed the bundled
        // EasyList indefinitely. No previous version to compare against
        // does not lower the plausibility floor.
        assertFalse(BlockerManager.acceptDownload(newLines = 500, previousLines = 0))
        assertFalse(BlockerManager.acceptDownload(newLines = 12, previousLines = 90))
        assertTrue(BlockerManager.acceptDownload(newLines = 5_000, previousLines = 0))
    }

    @Test
    fun timeoutsSaySoPlainly() {
        assertEquals(
            "The list server took too long to respond",
            BlockerManager.userErrorFor(SocketTimeoutException("failed to connect to /192.168.31.7 (port 443) after 20000ms")),
        )
    }

    @Test
    fun dnsFailuresNeverLeakAddresses() {
        val message = BlockerManager.userErrorFor(UnknownHostException("Unable to resolve host \"easylist.to\": No address associated with hostname"))
        assertEquals("Couldn't reach the list server", message)
        assertFalse(message.contains("easylist"))
    }

    @Test
    fun connectionFailuresNeverLeakLocalIps() {
        val message = BlockerManager.userErrorFor(
            ConnectException("failed to connect to /192.168.31.7 (port 443) from /10.0.0.2 (port 51234) after 20000ms"),
        )
        assertEquals("Couldn't connect to the list server", message)
        assertFalse(message.contains("192."))
        assertFalse(message.contains("port"))
    }

    @Test
    fun certificateFailuresAreAboutTheSecureConnection() {
        assertEquals(
            "The secure connection to the list server failed",
            BlockerManager.userErrorFor(SSLHandshakeException("chain validation failed for 203.0.113.9")),
        )
    }

    @Test
    fun interruptedConnectionsGetAGenericReason() {
        assertEquals(
            "The connection to the list server was interrupted",
            BlockerManager.userErrorFor(SocketException("Connection reset by peer")),
        )
    }

    @Test
    fun unknownFailuresFallBackSafely() {
        val message = BlockerManager.userErrorFor(RuntimeException("boom at 192.168.1.1:443"))
        assertEquals("Couldn't download this list. Check your connection and try again", message)
        assertFalse(message.contains("192."))
        assertFalse(message.contains("boom"))
    }

    @Test
    fun oversizedListsAreNamedPlainly() {
        assertEquals(
            "That list is too large to download on this device",
            BlockerManager.userErrorFor(java.io.IOException("The list is too large")),
        )
    }
}
