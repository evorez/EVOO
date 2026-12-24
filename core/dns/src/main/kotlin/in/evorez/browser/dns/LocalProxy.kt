package `in`.evorez.browser.dns

import `in`.evorez.browser.model.PROXY_UNREACHABLE_HEADER
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * A small HTTP proxy on a random loopback address that resolves names with [resolver].
 * WebView sends HTTPS through CONNECT tunnels, so pages stay encrypted end to end:
 * the proxy sees host names and ports, never page contents.
 *
 * Every request must authenticate with [username] and [password], which only this
 * process knows, so other apps can't borrow the connection.
 */
class LocalProxy(
    private val resolver: () -> HostResolver,
    private val connectTimeoutMillis: Int = 15_000,
) : Closeable {
    val username = "evo"
    val password: String = randomToken()

    /** A random address in 127.0.0.0/8, so the proxy is not at a guessable place. */
    val address: InetAddress = SecureRandom().let { random ->
        InetAddress.getByAddress(byteArrayOf(127, (1 + random.nextInt(254)).toByte(), random.nextInt(256).toByte(), (1 + random.nextInt(254)).toByte()))
    }

    private var server: ServerSocket? = null
    private var executor: ExecutorService? = null

    /** Open connections, closed with the proxy so no tunnel outlives a change of DNS. */
    private val connections = ConcurrentHashMap.newKeySet<Socket>()

    /** Why a host recently failed, so the error page can say something useful. */
    private val failures = ConcurrentHashMap<String, String>()

    val port: Int get() = server?.localPort ?: 0

    /** `host:port`, as ProxyConfig wants it. */
    val authority: String get() = "${address.hostAddress}:$port"

    val isRunning: Boolean get() = server?.isClosed == false

    @Synchronized
    fun start() {
        if (isRunning) return
        val socket = ServerSocket()
        socket.bind(InetSocketAddress(address, 0), 128)
        val workers = Executors.newCachedThreadPool { task -> thread(start = false, isDaemon = true, name = "evo-proxy") { task.run() } }
        server = socket
        executor = workers
        thread(isDaemon = true, name = "evo-proxy-accept") {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: IOException) {
                    break
                }
                workers.execute { handle(client, workers) }
            }
        }
    }

    @Synchronized
    override fun close() {
        runCatching { server?.close() }
        connections.forEach { runCatching { it.close() } }
        connections.clear()
        executor?.shutdownNow()
        server = null
        executor = null
        failures.clear()
    }

    fun failureFor(host: String): String? = failures[host.lowercase()]

    private fun handle(client: Socket, workers: ExecutorService) {
        connections += client
        client.use {
            try {
                client.soTimeout = HEADER_TIMEOUT
                client.tcpNoDelay = true
                val input = client.getInputStream()
                val head = readHead(input) ?: return
                val lines = head.split("\r\n")
                val parts = lines.first().split(' ')
                if (parts.size != 3) return reply(client, 400, "Bad Request")
                val headers = lines.drop(1).filter { it.isNotEmpty() }
                if (!authorized(headers)) return reply(client, 407, "Proxy Authentication Required", "Proxy-Authenticate: Basic realm=\"$REALM\"\r\n")
                val (method, target) = parts
                if (method == "CONNECT") {
                    tunnel(client, target, workers)
                } else {
                    forward(client, method, target, parts[2], headers, workers)
                }
            } catch (_: IOException) {
                // The page gave up, or the far end went away.
            } finally {
                connections -= client
            }
        }
    }

    private fun authorized(headers: List<String>): Boolean {
        val expected = "Basic " + Base64.getEncoder().encodeToString("$username:$password".toByteArray())
        return headers.any {
            it.substringBefore(':').equals("Proxy-Authorization", ignoreCase = true) && it.substringAfter(':').trim() == expected
        }
    }

    private fun tunnel(client: Socket, target: String, workers: ExecutorService) {
        val (host, port) = splitAuthority(target, 443) ?: return reply(client, 400, "Bad Request")
        val upstream = connect(client, host, port) ?: return
        upstream.use {
            connections += upstream
            client.getOutputStream().apply {
                write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                flush()
            }
            client.soTimeout = 0
            try {
                pipeBoth(client, upstream, workers)
            } finally {
                connections -= upstream
            }
        }
    }

    /** Plain `http://` requests arrive in absolute form; rewrite them and close after one exchange. */
    private fun forward(client: Socket, method: String, target: String, version: String, headers: List<String>, workers: ExecutorService) {
        if (!target.startsWith("http://", ignoreCase = true)) return reply(client, 400, "Bad Request")
        val rest = target.substring("http://".length)
        val authority = rest.takeWhile { it != '/' && it != '?' }
        val path = rest.substring(authority.length).let { if (it.startsWith("/")) it else "/$it" }
        val (host, port) = splitAuthority(authority, 80) ?: return reply(client, 400, "Bad Request")
        val upstream = connect(client, host, port) ?: return
        upstream.use {
            val kept = headers.filterNot { it.substringBefore(':').trim().lowercase() in HOP_BY_HOP }
            val request = buildString {
                append("$method $path $version\r\n")
                kept.forEach { append(it).append("\r\n") }
                append("Connection: close\r\n\r\n")
            }
            val output = upstream.getOutputStream()
            output.write(request.toByteArray(Charsets.ISO_8859_1))
            output.flush()
            client.soTimeout = 0
            // Request body (if any) flows one way while the response flows back.
            val body = workers.submit { runCatching { copy(client.getInputStream(), output) } }
            try {
                relayResponse(upstream.getInputStream(), client.getOutputStream())
            } finally {
                body.cancel(true)
            }
        }
    }

    private fun relayResponse(from: InputStream, to: OutputStream) {
        while (true) {
            val head = readHead(from) ?: return
            val lines = head.split("\r\n")
            val status = lines.first().split(' ').getOrNull(1)?.toIntOrNull() ?: 0
            if (status in 100..199) {
                to.write("$head\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                continue
            }
            // Sites can't send the marker EVO's browser trusts.
            val kept = lines.drop(1).filter {
                val name = it.substringBefore(':').trim().lowercase()
                it.isNotEmpty() && name !in HOP_BY_HOP && !name.equals(PROXY_UNREACHABLE_HEADER, ignoreCase = true)
            }
            val rewritten = buildString {
                append(lines.first()).append("\r\n")
                kept.forEach { append(it).append("\r\n") }
                append("Connection: close\r\n\r\n")
            }
            to.write(rewritten.toByteArray(Charsets.ISO_8859_1))
            copy(from, to)
            return
        }
    }

    private fun connect(client: Socket, host: String, port: Int): Socket? {
        val name = host.lowercase()
        val addresses = try {
            resolver().resolve(name)
        } catch (e: IOException) {
            failures[name] = e.message ?: "The name couldn't be looked up"
            trimFailures()
            unreachable(client, name, failures.getValue(name))
            return null
        }
        var failure = "No address"
        // IPv4 first: an unreachable IPv6 route would otherwise cost a timeout.
        for (address in addresses.sortedBy { it.address.size }) {
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(address, port), connectTimeoutMillis)
                socket.tcpNoDelay = true
                failures.remove(name)
                return socket
            } catch (e: IOException) {
                failure = e.message ?: "Connection failed"
                socket.close()
            }
        }
        failures.remove(name)
        unreachable(client, name, failure)
        return null
    }

    private fun trimFailures() {
        if (failures.size > 200) failures.clear()
    }

    private fun unreachable(client: Socket, host: String, reason: String) {
        val safe = "$host: $reason".replace("&", "&amp;").replace("<", "&lt;")
        val body = "<!doctype html><meta name=viewport content=\"width=device-width\"><title>Can't reach this site</title>" +
            "<body style=\"font:16px sans-serif;padding:2em\"><h2>Can't reach this site</h2><p>$safe</p>"
        reply(client, 502, "Bad Gateway", "Content-Type: text/html; charset=utf-8\r\n$PROXY_UNREACHABLE_HEADER: 1\r\n", body)
    }

    private fun reply(client: Socket, code: Int, reason: String, extra: String = "", body: String = "") {
        val bytes = body.toByteArray()
        client.getOutputStream().apply {
            write("HTTP/1.1 $code $reason\r\n${extra}Content-Length: ${bytes.size}\r\nConnection: close\r\nProxy-Connection: close\r\n\r\n".toByteArray())
            write(bytes)
            flush()
        }
    }

    private fun pipeBoth(client: Socket, upstream: Socket, workers: ExecutorService) {
        val up = workers.submit {
            runCatching { copy(client.getInputStream(), upstream.getOutputStream()) }
            runCatching { upstream.shutdownOutput() }
        }
        runCatching { copy(upstream.getInputStream(), client.getOutputStream()) }
        runCatching { client.shutdownOutput() }
        // Give the other direction a moment to finish, then let the sockets close it.
        runCatching { up.get(LINGER_MILLIS, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }

    private fun copy(from: InputStream, to: OutputStream) {
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = from.read(buffer)
            if (count < 0) return
            to.write(buffer, 0, count)
            to.flush()
        }
    }

    /** Reads up to the blank line that ends an HTTP header block, without consuming the body. */
    private fun readHead(input: InputStream): String? {
        val bytes = ByteArrayOutputStream()
        var matched = 0
        while (matched < 4) {
            val next = input.read()
            if (next < 0) return null
            bytes.write(next)
            matched = when {
                next == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                next == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                next == '\r'.code -> 1
                else -> 0
            }
            if (bytes.size() > MAX_HEAD) throw IOException("Headers too large")
        }
        return String(bytes.toByteArray(), Charsets.ISO_8859_1).removeSuffix("\r\n\r\n")
    }

    private fun splitAuthority(authority: String, defaultPort: Int): Pair<String, Int>? {
        val host: String
        val portText: String
        if (authority.startsWith("[")) {
            val end = authority.indexOf(']')
            if (end < 0) return null
            host = authority.substring(1, end)
            portText = authority.substring(end + 1).removePrefix(":")
        } else {
            host = authority.substringBefore(':')
            portText = authority.substringAfter(':', "")
        }
        val port = if (portText.isEmpty()) defaultPort else portText.toIntOrNull() ?: return null
        return if (host.isEmpty() || port !in 1..65535) null else host to port
    }

    private fun randomToken(): String =
        ByteArray(18).also { SecureRandom().nextBytes(it) }.let { Base64.getUrlEncoder().encodeToString(it) }

    companion object {
        const val REALM = "evo-dns"

        private const val HEADER_TIMEOUT = 30_000
        private const val MAX_HEAD = 64 * 1024
        private const val LINGER_MILLIS = 5_000L
        private val HOP_BY_HOP = setOf("connection", "proxy-connection", "keep-alive", "proxy-authorization", "proxy-authenticate")
    }
}
