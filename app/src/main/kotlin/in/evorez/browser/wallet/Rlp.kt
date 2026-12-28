package `in`.evorez.browser.wallet

import java.math.BigInteger

/** Minimal RLP encoding for the transaction shapes the signer emits. */
internal object Rlp {
    fun encode(item: Any?): ByteArray = when (item) {
        null -> encodeBytes(ByteArray(0))
        is ByteArray -> encodeBytes(item)
        is BigInteger -> encodeBytes(bigEndian(item))
        is Long -> encodeBytes(bigEndian(BigInteger.valueOf(item)))
        is Int -> encodeBytes(bigEndian(BigInteger.valueOf(item.toLong())))
        is List<*> -> encodeList(item)
        else -> throw IllegalArgumentException("Cannot RLP-encode ${item.javaClass}")
    }

    private fun bigEndian(value: BigInteger): ByteArray {
        require(value.signum() >= 0) { "RLP cannot encode a negative integer" }
        if (value.signum() == 0) return ByteArray(0)
        val raw = value.toByteArray()
        // BigInteger.toByteArray is two's-complement and may carry a leading zero.
        var start = 0
        while (start < raw.size - 1 && raw[start] == 0.toByte()) start++
        return raw.copyOfRange(start, raw.size)
    }

    private fun encodeBytes(bytes: ByteArray): ByteArray {
        if (bytes.size == 1 && (bytes[0].toInt() and 0xff) < 0x80) return bytes
        return header(bytes.size, 0x80) + bytes
    }

    private fun encodeList(items: List<*>): ByteArray {
        val payload = items.fold(ByteArray(0)) { acc, item -> acc + encode(item) }
        return header(payload.size, 0xc0) + payload
    }

    private fun header(length: Int, offset: Int): ByteArray {
        if (length <= 55) return byteArrayOf((offset + length).toByte())
        val lengthBytes = bigEndian(BigInteger.valueOf(length.toLong()))
        return byteArrayOf((offset + 55 + lengthBytes.size).toByte()) + lengthBytes
    }
}
