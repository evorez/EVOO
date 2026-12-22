package `in`.evorez.browser.dns

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** Sends one DNS message to a resolver and returns its reply. Blocking. */
fun interface DnsExchange {
    @Throws(IOException::class)
    fun exchange(query: ByteArray): ByteArray
}

/** DNS over HTTPS (RFC 8484), POST form. HttpURLConnection pools the TLS connection. */
class DohExchange(
    private val url: String,
    private val timeoutMillis: Int = 5000,
    private val opener: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) : DnsExchange {
    override fun exchange(query: ByteArray): ByteArray {
        val connection = opener(URL(url))
        connection.requestMethod = "POST"
        connection.connectTimeout = timeoutMillis
        connection.readTimeout = timeoutMillis
        connection.instanceFollowRedirects = false
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/dns-message")
        connection.setRequestProperty("Accept", "application/dns-message")
        connection.outputStream.use { it.write(query) }
        val code = connection.responseCode
        if (code != 200) {
            connection.disconnect()
            throw IOException("Server returned HTTP $code")
        }
        // Reading to the end and closing returns the connection to the pool.
        return connection.inputStream.use { input ->
            input.readBytes().also { if (it.size > 65_535) throw IOException("Oversized response") }
        }
    }
}

/**
 * DNS over TLS (RFC 7858), keeping up to two connections open for reuse. With
 * [bootstrap] addresses the resolver's own name is never looked up; the certificate
 * is still checked against [host].
 */
class DotExchange(
    private val host: String,
    private val bootstrap: List<String> = emptyList(),
    private val port: Int = 853,
    private val timeoutMillis: Int = 5000,
    private val connect: (address: String, host: String, port: Int, timeoutMillis: Int) -> Socket = ::openTlsSocket,
) : DnsExchange, AutoCloseable {
    private val idle = ArrayDeque<Socket>()

    override fun exchange(query: ByteArray): ByteArray {
        val reused = synchronized(idle) { idle.removeFirstOrNull() }
        if (reused != null) {
            // The server may have closed an idle connection; fall back to a new one.
            try {
                return send(reused, query)
            } catch (_: IOException) {
                runCatching { reused.close() }
            }
        }
        var failure: IOException = IOException("No address for $host")
        for (address in bootstrap.ifEmpty { listOf(host) }) {
            try {
                return send(connect(address, host, port, timeoutMillis), query)
            } catch (e: IOException) {
                failure = e
            }
        }
        throw failure
    }

    private fun send(socket: Socket, query: ByteArray): ByteArray {
        try {
            socket.soTimeout = timeoutMillis
            val output = DataOutputStream(socket.getOutputStream())
            output.write(byteArrayOf((query.size shr 8).toByte(), query.size.toByte()) + query)
            output.flush()
            val input = DataInputStream(socket.getInputStream())
            val response = ByteArray(input.readUnsignedShort())
            input.readFully(response)
            val keep = synchronized(idle) { (idle.size < 2).also { if (it) idle.addLast(socket) } }
            if (!keep) socket.close()
            return response
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw e
        }
    }

    override fun close() {
        synchronized(idle) {
            idle.forEach { runCatching { it.close() } }
            idle.clear()
        }
    }
}

/** A TLS connection to [address] with certificate and host-name verification against [host]. */
internal fun openTlsSocket(address: String, host: String, port: Int, timeoutMillis: Int): Socket {
    val plain = Socket()
    try {
        plain.connect(InetSocketAddress(address, port), timeoutMillis)
        val socket = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(plain, host, port, true) as SSLSocket
        socket.sslParameters = socket.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
        socket.soTimeout = timeoutMillis
        socket.startHandshake()
        return socket
    } catch (e: Exception) {
        plain.close()
        throw e
    }
}
