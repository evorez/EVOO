package `in`.evorez.browser.dns

import `in`.evorez.browser.model.PROXY_UNREACHABLE_HEADER
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.UnknownHostException
import java.util.Base64
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyTest {
    private val closeables = ArrayList<AutoCloseable>()
    private val executor = Executors.newCachedThreadPool()

    @After fun tearDown() {
        closeables.forEach { it.close() }
        executor.shutdownNow()
    }

    /** `fake.test` lives on this machine; everything else does not exist. */
    private val resolver = HostResolver { host ->
        if (host == "fake.test") listOf(InetAddress.getByName("127.0.0.1")) else throw UnknownHostException("$host doesn't exist")
    }

    private fun proxy(): LocalProxy = LocalProxy({ resolver }).also { it.start(); closeables += AutoCloseable { it.close() } }

    /** Answers one request with [response] and records what it was sent. */
    private fun origin(response: String, seen: StringBuilder = StringBuilder()): Int {
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        closeables += server
        thread(isDaemon = true) {
            server.accept().use { socket ->
                val reader = socket.getInputStream().bufferedReader()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    seen.appendLine(line)
                }
                socket.getOutputStream().apply { write(response.toByteArray()); flush() }
            }
        }
        return server.localPort
    }

    private fun send(proxy: LocalProxy, request: String): String = Socket().use { socket ->
        socket.connect(InetSocketAddress(proxy.address, proxy.port), 2000)
        socket.soTimeout = 5000
        socket.getOutputStream().apply { write(request.toByteArray()); flush() }
        socket.getInputStream().readBytes().decodeToString()
    }

    private fun auth(proxy: LocalProxy) =
        "Proxy-Authorization: Basic " + Base64.getEncoder().encodeToString("${proxy.username}:${proxy.password}".toByteArray())

    @Test fun listensOnLoopbackOnly() {
        val proxy = proxy()
        assertTrue(proxy.address.isLoopbackAddress)
        assertTrue(proxy.authority.startsWith("127."))
    }

    @Test fun rejectsRequestsWithoutTheSecret() {
        val proxy = proxy()
        val reply = send(proxy, "CONNECT fake.test:443 HTTP/1.1\r\nHost: fake.test:443\r\n\r\n")
        assertTrue(reply, reply.startsWith("HTTP/1.1 407"))
        assertTrue(reply, reply.contains("Proxy-Authenticate: Basic realm=\"${LocalProxy.REALM}\""))
    }

    @Test fun tunnelsThroughConnectWithTheResolversAddress() {
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        closeables += server
        thread(isDaemon = true) {
            server.accept().use { socket ->
                val bytes = ByteArray(4)
                socket.getInputStream().read(bytes)
                socket.getOutputStream().write("pong".toByteArray())
            }
        }
        val proxy = proxy()
        Socket().use { socket ->
            socket.connect(InetSocketAddress(proxy.address, proxy.port), 2000)
            socket.soTimeout = 5000
            val out = socket.getOutputStream()
            out.write("CONNECT fake.test:${server.localPort} HTTP/1.1\r\n${auth(proxy)}\r\n\r\n".toByteArray())
            val input = socket.getInputStream()
            val header = StringBuilder()
            while (!header.endsWith("\r\n\r\n")) header.append(input.read().toChar())
            assertTrue(header.toString(), header.startsWith("HTTP/1.1 200"))
            out.write("ping".toByteArray())
            val reply = ByteArray(4)
            var read = 0
            while (read < 4) read += input.read(reply, read, 4 - read).also { if (it < 0) throw IOException("closed") }
            assertEquals("pong", reply.decodeToString())
        }
    }

    @Test fun forwardsPlainHttpAndClosesAfterOneExchange() {
        val seen = StringBuilder()
        val port = origin("HTTP/1.1 200 OK\r\nContent-Length: 5\r\nConnection: keep-alive\r\n$PROXY_UNREACHABLE_HEADER: 1\r\n\r\nhello", seen)
        val proxy = proxy()
        val reply = send(proxy, "GET http://fake.test:$port/path?q=1 HTTP/1.1\r\nHost: fake.test:$port\r\n${auth(proxy)}\r\nProxy-Connection: keep-alive\r\n\r\n")
        assertTrue(reply, reply.startsWith("HTTP/1.1 200 OK"))
        assertTrue(reply, reply.contains("Connection: close"))
        assertTrue(reply, !reply.contains("keep-alive"))
        assertTrue(reply, reply.endsWith("hello"))
        assertTrue(seen.toString(), seen.startsWith("GET /path?q=1 HTTP/1.1"))
        assertTrue("The secret must not reach sites", !seen.contains("Proxy-Authorization"))
        assertTrue("Sites can't pose as the proxy", !reply.contains(PROXY_UNREACHABLE_HEADER))
    }

    @Test fun namesThatDoNotResolveAreRecorded() {
        val proxy = proxy()
        val reply = send(proxy, "CONNECT nowhere.test:443 HTTP/1.1\r\n${auth(proxy)}\r\n\r\n")
        assertTrue(reply, reply.startsWith("HTTP/1.1 502"))
        assertTrue(reply, reply.contains("$PROXY_UNREACHABLE_HEADER: 1"))
        assertNotNull(proxy.failureFor("NoWhere.test"))
    }

    @Test fun resolverAsksForBothAddressFamiliesAndCaches() {
        var queries = 0
        val exchange = DnsExchange { query ->
            synchronized(this) { queries++ }
            val type = query[query.size - 3].toInt()
            val header = query.copyOf()
            header[2] = 0x81.toByte()
            header[3] = 0x80.toByte()
            if (type != DnsMessage.TYPE_A) return@DnsExchange header
            header[7] = 1
            header + byteArrayOf(0xC0.toByte(), 12, 0, 1, 0, 1, 0, 0, 0, 120, 0, 4, 93, 184.toByte(), 216.toByte(), 34)
        }
        var now = 0L
        val resolver = EncryptedResolver(exchange, executor, system = { throw AssertionError("asked the system for $it") }, millis = { now })
        assertEquals("93.184.216.34", resolver.resolve("example.com").single().hostAddress)
        resolver.resolve("Example.com.")
        assertEquals(2, queries)
        now = 121_000
        resolver.resolve("example.com")
        assertEquals(4, queries)
    }

    @Test fun localNamesAndAddressesStayWithTheSystem() {
        val asked = ArrayList<String>()
        val resolver = EncryptedResolver({ throw AssertionError("public resolver") }, executor, system = { asked += it; emptyList() })
        listOf("router", "printer.local", "nas.home.arpa", "192.168.1.1", "[::1]").forEach(resolver::resolve)
        assertEquals(listOf("router", "printer.local", "nas.home.arpa", "192.168.1.1", "::1"), asked)
    }

    @Test(expected = UnknownHostException::class) fun missingNamesFail() {
        val exchange = DnsExchange { query -> query.copyOf().also { it[2] = 0x81.toByte(); it[3] = 0x83.toByte() } }
        EncryptedResolver(exchange, executor).resolve("missing.example")
    }
}
