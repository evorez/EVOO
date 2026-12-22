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
import kotlin.random.Random

sealed interface DnsTestResult {
    data class Success(val millis: Long, val addresses: List<String>) : DnsTestResult
    data class Failure(val reason: String) : DnsTestResult
}

/** Sends a real lookup to a resolver over DoH or DoT. Blocking; call off the main thread. */
class DnsTester(
    private val httpOpener: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
    private val tlsSocket: (String, Int, Int) -> Socket = ::openTlsSocket,
) {
    fun testDoh(url: String, name: String = TEST_NAME, timeoutMillis: Int = 5000): DnsTestResult = measure(name) { query ->
        val connection = httpOpener(URL(url))
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = timeoutMillis
            connection.readTimeout = timeoutMillis
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/dns-message")
            connection.setRequestProperty("Accept", "application/dns-message")
            connection.outputStream.use { it.write(query) }
            val code = connection.responseCode
            if (code != 200) throw IOException("Server returned HTTP $code")
            connection.inputStream.use { input -> input.readBytes().also { if (it.size > 65_535) throw IOException("Oversized response") } }
        } finally {
            connection.disconnect()
        }
    }

    fun testDot(host: String, name: String = TEST_NAME, port: Int = 853, timeoutMillis: Int = 5000): DnsTestResult = measure(name) { query ->
        tlsSocket(host, port, timeoutMillis).use { socket ->
            socket.soTimeout = timeoutMillis
            val output = DataOutputStream(socket.getOutputStream())
            output.writeShort(query.size)
            output.write(query)
            output.flush()
            val input = DataInputStream(socket.getInputStream())
            val response = ByteArray(input.readUnsignedShort())
            input.readFully(response)
            response
        }
    }

    private fun measure(name: String, exchange: (ByteArray) -> ByteArray): DnsTestResult = try {
        val id = Random.nextInt(1, 0xFFFF)
        val start = System.nanoTime()
        val response = DnsMessage.parse(exchange(DnsMessage.query(name, id)))
        val millis = (System.nanoTime() - start) / 1_000_000
        when {
            response.id != id -> DnsTestResult.Failure("The response did not match the query")
            response.rcode != 0 -> DnsTestResult.Failure("The resolver returned error code ${response.rcode}")
            else -> DnsTestResult.Success(millis, response.addresses)
        }
    } catch (e: javax.net.ssl.SSLException) {
        DnsTestResult.Failure("Certificate or TLS error: ${e.message}")
    } catch (e: IOException) {
        DnsTestResult.Failure(e.message ?: "Connection failed")
    } catch (e: IllegalArgumentException) {
        DnsTestResult.Failure(e.message ?: "Invalid response")
    }

    companion object {
        const val TEST_NAME = "example.com"
    }
}

/** A TLS connection with certificate and host-name verification (required for DoT). */
private fun openTlsSocket(host: String, port: Int, timeoutMillis: Int): Socket {
    val plain = Socket()
    try {
        plain.connect(InetSocketAddress(host, port), timeoutMillis)
        val socket = SSLSocketFactory.getDefault().let { it as SSLSocketFactory }.createSocket(plain, host, port, true) as SSLSocket
        socket.sslParameters = socket.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
        socket.soTimeout = timeoutMillis
        socket.startHandshake()
        return socket
    } catch (e: Exception) {
        plain.close()
        throw e
    }
}
