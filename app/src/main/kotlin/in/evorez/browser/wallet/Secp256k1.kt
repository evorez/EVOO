package `in`.evorez.browser.wallet

import java.math.BigInteger
import java.security.SecureRandom

/**
 * secp256k1 ECDSA over BigInteger (affine coordinates). Signing matters far more
 * than speed here — a handful of signatures per user action — so clarity wins
 * over Jacobian arithmetic. Low-s is enforced (EIP-2).
 */
internal object Secp256k1 {
    val P: BigInteger = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16)
    val N: BigInteger = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16)
    private val GX: BigInteger = BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16)
    private val GY: BigInteger = BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16)
    private val HALF_N: BigInteger = N.shiftRight(1)

    data class Point(val x: BigInteger, val y: BigInteger)

    data class Signature(val r: BigInteger, val s: BigInteger, val recoveryId: Int)

    private val random = SecureRandom()

    fun publicKey(privateKey: BigInteger): Point = multiply(privateKey, Point(GX, GY))

    fun privateKeyOrNull(bytes: ByteArray): BigInteger? {
        if (bytes.size != 32) return null
        val value = BigInteger(1, bytes)
        return value.takeIf { it.signum() > 0 && it < N }
    }

    fun isValidPrivateKey(bytes: ByteArray): Boolean = privateKeyOrNull(bytes) != null

    /** Compressed SEC encoding (33 bytes), the form BIP-32 child derivation uses. */
    fun compressed(point: Point): ByteArray =
        byteArrayOf((if (point.y.testBit(0)) 0x03 else 0x02).toByte()) + toBytes32(point.x)

    fun uncompressed(point: Point): ByteArray = toBytes32(point.x) + toBytes32(point.y)

    fun sign(privateKey: BigInteger, digest: ByteArray): Signature {
        val z = BigInteger(1, digest).mod(N)
        while (true) {
            var k = BigInteger(N.bitLength(), random)
            while (k.signum() == 0 || k >= N) k = BigInteger(N.bitLength(), random)
            val point = multiply(k, Point(GX, GY))
            val r = point.x.mod(N)
            if (r.signum() == 0) continue
            var s = k.modInverse(N).multiply(z.add(r.multiply(privateKey))).mod(N)
            if (s.signum() == 0) continue
            var recovery = (if (point.y.testBit(0)) 1 else 0) or (if (point.x >= N) 2 else 0)
            if (s > HALF_N) {
                s = N.subtract(s)
                recovery = recovery xor 1
            }
            return Signature(r, s, recovery)
        }
    }

    /** Recovers the signer's public key; used by tests to prove signatures verify. */
    fun recover(digest: ByteArray, signature: Signature): Point {
        val z = BigInteger(1, digest).mod(N)
        val x = signature.r.add(N.multiply(BigInteger.valueOf((signature.recoveryId / 2).toLong())))
        require(x < P) { "Recovery point out of range" }
        val alpha = x.modPow(BigInteger.valueOf(3), P).add(BigInteger.valueOf(7)).mod(P)
        var y = alpha.modPow(P.add(BigInteger.ONE).shiftRight(2), P)
        require(y.multiply(y).mod(P) == alpha) { "No curve point for recovery id" }
        if (y.testBit(0) != (signature.recoveryId % 2 == 1)) y = P.subtract(y)
        val inverse = signature.r.modInverse(N)
        val left = multiply(signature.s.multiply(inverse).mod(N), Point(x, y))
        val right = multiply(z.multiply(inverse).mod(N).negate().mod(N), Point(GX, GY))
        return add(left, right) ?: throw IllegalArgumentException("Recovery produced infinity")
    }

    private fun add(first: Point?, second: Point?): Point? {
        if (first == null) return second
        if (second == null) return first
        if (first.x == second.x && first.y.add(second.y).mod(P).signum() == 0) return null
        val slope = if (first == second) {
            first.x.multiply(first.x).multiply(BigInteger.valueOf(3))
                .multiply(first.y.multiply(BigInteger.valueOf(2)).mod(P).modInverse(P)).mod(P)
        } else {
            second.y.subtract(first.y)
                .multiply(second.x.subtract(first.x).mod(P).modInverse(P)).mod(P)
        }
        val x = slope.multiply(slope).subtract(first.x).subtract(second.x).mod(P)
        val y = slope.multiply(first.x.subtract(x)).subtract(first.y).mod(P)
        return Point(x, y)
    }

    private fun multiply(scalar: BigInteger, point: Point): Point {
        var result: Point? = null
        var addend: Point? = point
        var k = scalar
        while (k.signum() > 0) {
            if (k.testBit(0)) result = add(result, addend)
            addend = addend?.let { add(it, it) }
            k = k.shiftRight(1)
        }
        return result ?: throw IllegalArgumentException("Scalar multiplication produced infinity")
    }

    internal fun toBytes32(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(32)
        val copy = if (raw.size > 32) raw.copyOfRange(raw.size - 32, raw.size) else raw
        copy.copyInto(out, 32 - copy.size)
        return out
    }
}
