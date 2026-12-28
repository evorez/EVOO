package `in`.evorez.browser.wallet

import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** ERC-20 ABI helpers: call-data encoding and result decoding. */
class Erc20AbiTest {
    private val owner = "0x9858EfFD232B4033E47d90003D41EC34EcaEda94"

    @Test
    fun `balanceOf call data pads the address word`() {
        assertEquals(
            "0x70a082310000000000000000000000009858effd232b4033e47d90003d41ec34ecaeda94",
            erc20BalanceOfData(owner),
        )
    }

    @Test
    fun `transfer call data encodes recipient and amount`() {
        assertEquals(
            "0xa9059cbb" +
                "0000000000000000000000009858effd232b4033e47d90003d41ec34ecaeda94" +
                "0000000000000000000000000000000000000000000000000de0b6b3a7640000",
            erc20TransferData(owner, BigInteger.TEN.pow(18)),
        )
    }

    @Test
    fun `approve call data uses the approve selector`() {
        val data = erc20ApproveData(owner, BigInteger.TEN.pow(18))
        assertEquals("0x095ea7b3", data.take(10))
        assertEquals(2 + 8 + 64 + 64, data.length)
    }

    @Test
    fun `uint decoding handles values and rejects junk`() {
        assertEquals(
            BigInteger("250000000000000000"),
            abiDecodeUint("0x00000000000000000000000000000000000000000000000003782dace9d90000"),
        )
        assertNull(abiDecodeUint("0x"))
        assertNull(abiDecodeUint("not hex"))
    }

    @Test
    fun `string decoding reads an ABI symbol`() {
        // offset 0x20, length 4, "USDC" + zero padding to a 32-byte word.
        val encoded = "0x" +
            "0".repeat(62) + "20" +
            "0".repeat(63) + "4" +
            "55534443" + "0".repeat(56)
        assertEquals("USDC", abiDecodeString(encoded))
    }

    @Test
    fun `string decoding rejects truncated results`() {
        assertNull(abiDecodeString("0x1234"))
        // Length claims 64 bytes but the body is absent.
        val truncated = "0x" + "0".repeat(62) + "20" + "0".repeat(62) + "40"
        assertNull(abiDecodeString(truncated))
    }
}
