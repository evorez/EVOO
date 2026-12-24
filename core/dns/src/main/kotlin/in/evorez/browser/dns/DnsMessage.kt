package `in`.evorez.browser.dns

import java.io.ByteArrayOutputStream
import java.net.InetAddress

/** Just enough of RFC 1035 to build a lookup and validate the answer. */
object DnsMessage {
    const val TYPE_A = 1
    const val TYPE_AAAA = 28

    data class Response(
        val id: Int,
        val rcode: Int,
        val addresses: List<String>,
        val answerCount: Int,
        /** Smallest time to live of the address records, in seconds; 0 when there are none. */
        val ttlSeconds: Long,
    )

    fun query(name: String, id: Int, type: Int = TYPE_A): ByteArray {
        val out = ByteArrayOutputStream()
        fun u16(value: Int) {
            out.write(value shr 8 and 0xFF)
            out.write(value and 0xFF)
        }
        u16(id)
        u16(0x0100) // recursion desired
        u16(1) // one question
        u16(0)
        u16(0)
        u16(0)
        name.trimEnd('.').split('.').forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            require(bytes.size in 1..63) { "Invalid DNS label" }
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0)
        u16(type)
        u16(1) // class IN
        return out.toByteArray()
    }

    fun parse(data: ByteArray): Response {
        require(data.size >= 12) { "Truncated DNS response" }
        fun u16(at: Int): Int {
            require(at + 1 < data.size) { "Truncated DNS response" }
            return (data[at].toInt() and 0xFF shl 8) or (data[at + 1].toInt() and 0xFF)
        }
        fun skipName(start: Int): Int {
            var i = start
            while (true) {
                require(i < data.size) { "Truncated DNS name" }
                val length = data[i].toInt() and 0xFF
                when {
                    length == 0 -> return i + 1
                    length and 0xC0 == 0xC0 -> return i + 2
                    else -> i += length + 1
                }
            }
        }
        val id = u16(0)
        val flags = u16(2)
        require(flags and 0x8000 != 0) { "Not a DNS response" }
        val questions = u16(4)
        val answers = u16(6)
        var position = 12
        repeat(questions) { position = skipName(position) + 4 }
        val addresses = ArrayList<String>()
        var ttl = Long.MAX_VALUE
        repeat(answers) {
            position = skipName(position)
            val type = u16(position)
            val length = u16(position + 8)
            position += 10
            require(position + length <= data.size) { "Truncated DNS record" }
            if ((type == TYPE_A && length == 4) || (type == TYPE_AAAA && length == 16)) {
                addresses.add(InetAddress.getByAddress(data.copyOfRange(position, position + length)).hostAddress.orEmpty())
                ttl = minOf(ttl, (u16(position - 6).toLong() shl 16) or u16(position - 4).toLong())
            }
            position += length
        }
        return Response(id, flags and 0x000F, addresses, answers, if (addresses.isEmpty()) 0 else ttl)
    }
}
