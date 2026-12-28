package `in`.evorez.browser.wallet

/**
 * Keccak-256 (the pre-standardisation padding Ethereum uses — domain byte 0x01,
 * not SHA3's 0x06). Implemented directly so the wallet needs no extra dependency;
 * validated against the known empty-string and "abc" digests in WalletCryptoTest.
 */
internal object Keccak256 {
    private val ROUND_CONSTANTS = ulongArrayOf(
        0x0000000000000001uL, 0x0000000000008082uL, 0x800000000000808auL, 0x8000000080008000uL,
        0x000000000000808buL, 0x0000000080000001uL, 0x8000000080008081uL, 0x8000000000008009uL,
        0x000000000000008auL, 0x0000000000000088uL, 0x0000000080008009uL, 0x000000008000000auL,
        0x000000008000808buL, 0x800000000000008buL, 0x8000000000008089uL, 0x8000000000008003uL,
        0x8000000000008002uL, 0x8000000000000080uL, 0x000000000000800auL, 0x800000008000000auL,
        0x8000000080008081uL, 0x8000000000008080uL, 0x0000000080000001uL, 0x8000000080008008uL,
    )

    /** Rotation offsets by lane index x + 5y. */
    private val ROTATION = intArrayOf(
        0, 1, 62, 28, 27,
        36, 44, 6, 55, 20,
        3, 10, 43, 25, 39,
        41, 45, 15, 21, 8,
        18, 2, 61, 56, 14,
    )

    private const val RATE = 136 // bytes: (1600 - 2*256) / 8

    fun hash(input: ByteArray): ByteArray {
        // pad10*1 with the Keccak domain byte 0x01. When exactly one byte of
        // block space remains, that byte carries both padding bits (0x81);
        // the previous loop spilled into an extra block and hashed such
        // inputs (length % RATE == RATE - 1) incorrectly.
        val padLength = RATE - (input.size % RATE)
        val padded = ByteArray(input.size + padLength)
        input.copyInto(padded)
        padded[input.size] = 0x01.toByte()
        if (padLength == 1) {
            padded[input.size] = (0x01 or 0x80).toByte()
        } else {
            padded[padded.lastIndex] = 0x80.toByte()
        }

        val state = LongArray(25)
        var offset = 0
        while (offset < padded.size) {
            for (lane in 0 until RATE / 8) {
                var value = 0L
                for (i in 0 until 8) {
                    value = value or ((padded[offset + lane * 8 + i].toLong() and 0xff) shl (8 * i))
                }
                state[lane] = state[lane] xor value
            }
            permute(state)
            offset += RATE
        }
        val out = ByteArray(32)
        for (lane in 0 until 4) {
            for (i in 0 until 8) out[lane * 8 + i] = (state[lane] ushr (8 * i)).toByte()
        }
        return out
    }

    private fun permute(state: LongArray) {
        val b = LongArray(25)
        for (round in 0 until 24) {
            // Theta
            val c = LongArray(5) { x -> state[x] xor state[x + 5] xor state[x + 10] xor state[x + 15] xor state[x + 20] }
            for (x in 0 until 5) {
                val d = c[(x + 4) % 5] xor c[(x + 1) % 5].rotateLeft(1)
                for (y in 0 until 5) state[x + 5 * y] = state[x + 5 * y] xor d
            }
            // Rho + Pi
            for (x in 0 until 5) {
                for (y in 0 until 5) {
                    b[y + 5 * ((2 * x + 3 * y) % 5)] = state[x + 5 * y].rotateLeft(ROTATION[x + 5 * y])
                }
            }
            // Chi
            for (x in 0 until 5) {
                for (y in 0 until 5) {
                    state[x + 5 * y] = b[x + 5 * y] xor (b[(x + 1) % 5 + 5 * y].inv() and b[(x + 2) % 5 + 5 * y])
                }
            }
            // Iota
            state[0] = state[0] xor ROUND_CONSTANTS[round].toLong()
        }
    }
}
