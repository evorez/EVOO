package `in`.evorez.browser.dns

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsTest {
    /** Turns a query into a response with one A record for 93.184.216.34. */
    private fun answer(query: ByteArray, rcode: Int = 0): ByteArray {
        val header = query.copyOf()
        header[2] = 0x81.toByte()
        header[3] = (0x80 or rcode).toByte()
        header[7] = 1 // one answer
        val record = byteArrayOf(0xC0.toByte(), 12, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 93, 184.toByte(), 216.toByte(), 34)
        return header + record
    }

    private fun dotServer(respond: (ByteArray) -> ByteArray): ServerSocket {
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            server.accept().use { socket ->
                val input = DataInputStream(socket.getInputStream())
                val query = ByteArray(input.readUnsignedShort()).also { input.readFully(it) }
                val reply = respond(query)
                DataOutputStream(socket.getOutputStream()).apply { writeShort(reply.size); write(reply); flush() }
            }
        }
        return server
    }

    @Test fun messageRoundTrip() {
        val query = DnsMessage.query("example.com", 0x1234)
        val response = DnsMessage.parse(answer(query))
        assertEquals(0x1234, response.id)
        assertEquals(0, response.rcode)
        assertEquals(listOf("93.184.216.34"), response.addresses)
    }

    @Test(expected = IllegalArgumentException::class) fun queriesAreNotResponses() {
        DnsMessage.parse(DnsMessage.query("example.com", 1))
    }

    @Test(expected = IllegalArgumentException::class) fun truncatedResponsesAreRejected() {
        val response = answer(DnsMessage.query("example.com", 1))
        DnsMessage.parse(response.copyOf(response.size - 2))
    }

    @Test fun dotExchangeOverASocket() {
        dotServer { answer(it) }.use { server ->
            val tester = DnsTester(tlsSocket = { _, _, _ -> Socket("127.0.0.1", server.localPort) })
            val result = tester.testDot("dns.test")
            assertTrue(result.toString(), result is DnsTestResult.Success)
        }
    }

    @Test fun resolverErrorsAreReported() {
        dotServer { answer(it, rcode = 2) }.use { server ->
            val result = DnsTester(tlsSocket = { _, _, _ -> Socket("127.0.0.1", server.localPort) }).testDot("dns.test")
            assertTrue(result is DnsTestResult.Failure)
        }
    }

    @Test fun unreachableResolversFail() {
        val port = ServerSocket(0).use { it.localPort }
        val result = DnsTester(tlsSocket = { _, _, t -> Socket().apply { connect(java.net.InetSocketAddress("127.0.0.1", port), t) } }).testDot("dns.test")
        assertTrue(result is DnsTestResult.Failure)
    }

    @Test fun profilesAreValid() {
        DnsProfiles.builtIn.forEach {
            assertNull(it.name, DnsProfiles.validateDohUrl(it.dohUrl!!))
            assertNull(it.name, DnsProfiles.validateDotHost(it.dotHost!!))
        }
    }

    @Test fun validation() {
        assertNotNull(DnsProfiles.validateDohUrl("http://dns.example/dns-query"))
        assertNotNull(DnsProfiles.validateDohUrl("https://dns.example/dns-query{?dns}"))
        assertNotNull(DnsProfiles.validateDotHost("1.1.1.1"))
        assertNotNull(DnsProfiles.validateDotHost("localhost"))
        assertNotNull(DnsProfiles.validateDotHost("bad host.com"))
        assertNull(DnsProfiles.validateDotHost("abc123.dns.nextdns.io"))
    }

    @Test fun matchesSystemPrivateDns() {
        assertEquals("cloudflare", DnsProfiles.forDotHost("one.one.one.one", emptyList())?.id)
        assertEquals("nextdns", DnsProfiles.forDotHost("abc.dns.nextdns.io", emptyList())?.id)
        assertNull(DnsProfiles.forDotHost("resolver.isp.net", emptyList()))
        assertNull(DnsProfiles.forDotHost(null, emptyList()))
    }
}
