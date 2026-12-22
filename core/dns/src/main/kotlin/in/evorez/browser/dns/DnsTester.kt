package `in`.evorez.browser.dns

import java.io.IOException
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import kotlin.random.Random

sealed interface DnsTestResult {
    data class Success(val millis: Long, val addresses: List<String>) : DnsTestResult
    data class Failure(val reason: String) : DnsTestResult
}

/** Sends a real lookup to a resolver over DoH or DoT. Blocking; call off the main thread. */
class DnsTester(
    private val httpOpener: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
    private val tlsSocket: (String, Int, Int) -> Socket = { host, port, timeout -> openTlsSocket(host, host, port, timeout) },
) {
    fun testDoh(url: String, name: String = TEST_NAME, timeoutMillis: Int = 5000): DnsTestResult =
        measure(name, DohExchange(url, timeoutMillis, httpOpener))

    fun testDot(host: String, name: String = TEST_NAME, port: Int = 853, timeoutMillis: Int = 5000): DnsTestResult =
        DotExchange(host, port = port, timeoutMillis = timeoutMillis, connect = { _, _, p, t -> tlsSocket(host, p, t) })
            .use { measure(name, it) }

    private fun measure(name: String, exchange: DnsExchange): DnsTestResult = try {
        val id = Random.nextInt(1, 0xFFFF)
        val start = System.nanoTime()
        val response = DnsMessage.parse(exchange.exchange(DnsMessage.query(name, id)))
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
