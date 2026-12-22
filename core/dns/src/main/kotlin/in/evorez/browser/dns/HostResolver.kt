package `in`.evorez.browser.dns

import `in`.evorez.browser.model.asciiHost
import `in`.evorez.browser.model.isIpAddress
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import kotlin.random.Random

/** Turns a host name into addresses. */
fun interface HostResolver {
    @Throws(IOException::class)
    fun resolve(host: String): List<InetAddress>
}

/** Android's own resolver (and therefore the system's Private DNS setting). */
val SystemResolver = HostResolver { InetAddress.getAllByName(it).toList() }

/**
 * Resolves public names over an encrypted [exchange], asking for IPv4 and IPv6 at
 * once and caching answers for their time to live. Local names, which public
 * resolvers can't know, still go to [system].
 */
class EncryptedResolver(
    private val exchange: DnsExchange,
    private val executor: ExecutorService,
    private val system: HostResolver = SystemResolver,
    private val millis: () -> Long = { System.nanoTime() / 1_000_000 },
) : HostResolver {
    private class Answer(val addresses: List<InetAddress>, val expires: Long)

    private class Lookup(val addresses: List<InetAddress>, val rcode: Int, val ttlSeconds: Long)

    private val cache = ConcurrentHashMap<String, Answer>()

    override fun resolve(host: String): List<InetAddress> {
        val name = host.trimEnd('.').lowercase().removePrefix("[").removeSuffix("]")
        // Literals and local names never reach the public resolver.
        if (isIpAddress(name) || isLocalName(name)) return system.resolve(name)
        cache[name]?.let { if (millis() < it.expires) return it.addresses }
        val ascii = asciiHost(name)
        val ipv6 = executor.submit<Lookup> { lookup(ascii, DnsMessage.TYPE_AAAA) }
        var failure: IOException? = null
        val answers = ArrayList<Lookup>(2)
        try {
            answers += lookup(ascii, DnsMessage.TYPE_A)
        } catch (e: IOException) {
            failure = e
        }
        try {
            answers += ipv6.get()
        } catch (e: ExecutionException) {
            failure = failure ?: (e.cause as? IOException ?: IOException(e.cause?.message ?: "Lookup failed"))
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("Interrupted")
        }
        val addresses = answers.flatMap { it.addresses }
        if (addresses.isEmpty()) {
            if (failure != null) throw failure
            val rcode = answers.firstOrNull { it.rcode != 0 }?.rcode
            throw UnknownHostException(
                when (rcode) {
                    null -> "$name has no address"
                    3 -> "$name doesn't exist"
                    else -> "The resolver refused $name (error $rcode)"
                },
            )
        }
        val ttl = answers.filter { it.addresses.isNotEmpty() }.minOf { it.ttlSeconds }.coerceIn(MIN_TTL, MAX_TTL)
        if (cache.size >= MAX_ENTRIES) cache.clear()
        cache[name] = Answer(addresses, millis() + ttl * 1000)
        return addresses
    }

    fun clearCache() = cache.clear()

    private fun lookup(name: String, type: Int): Lookup {
        val id = Random.nextInt(1, 0xFFFF)
        val response = try {
            DnsMessage.parse(exchange.exchange(DnsMessage.query(name, id, type)))
        } catch (e: IllegalArgumentException) {
            throw IOException("The resolver sent an invalid reply")
        }
        if (response.id != id) throw IOException("The resolver's reply didn't match the question")
        return Lookup(response.addresses.map(InetAddress::getByName), response.rcode, response.ttlSeconds)
    }

    private companion object {
        const val MIN_TTL = 10L
        const val MAX_TTL = 600L
        const val MAX_ENTRIES = 1_000

        /** Names that only the local network can resolve (RFC 6762, RFC 8375 and common router suffixes). */
        fun isLocalName(name: String): Boolean =
            '.' !in name || LOCAL_SUFFIXES.any { name.endsWith(it) }

        val LOCAL_SUFFIXES = listOf(".local", ".localhost", ".lan", ".home", ".home.arpa", ".internal", ".intranet")
    }
}
