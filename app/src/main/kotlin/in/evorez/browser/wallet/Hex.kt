package `in`.evorez.browser.wallet

/** Hex helpers shared by the wallet code. `0x` prefixes are accepted on input, produced on request. */
internal object Hex {
    fun decode(text: String): ByteArray {
        val clean = text.trim().removePrefix("0x").removePrefix("0X")
        require(clean.length % 2 == 0) { "Odd-length hex string" }
        return ByteArray(clean.length / 2) { i ->
            val hi = Character.digit(clean[2 * i], 16)
            val lo = Character.digit(clean[2 * i + 1], 16)
            require(hi >= 0 && lo >= 0) { "Invalid hex string" }
            ((hi shl 4) or lo).toByte()
        }
    }

    fun encode(bytes: ByteArray, prefix: Boolean = true): String {
        val builder = StringBuilder(bytes.size * 2 + 2)
        if (prefix) builder.append("0x")
        for (byte in bytes) {
            val value = byte.toInt() and 0xff
            builder.append(Character.forDigit(value ushr 4, 16))
            builder.append(Character.forDigit(value and 0x0f, 16))
        }
        return builder.toString()
    }
}
