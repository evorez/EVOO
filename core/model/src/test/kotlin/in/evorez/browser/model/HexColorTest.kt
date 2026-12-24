package `in`.evorez.browser.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HexColorTest {
    @Test
    fun readsTheUsualSpellings() {
        assertEquals(0xFF2560D8L, HexColor.parse("#2560D8"))
        assertEquals(0xFF2560D8L, HexColor.parse(" 2560d8 "))
        assertEquals(0xFF2266DDL, HexColor.parse("#26d"))
        assertEquals("#2560D8", HexColor.format(0xFF2560D8L))
    }

    @Test
    fun refusesEverythingElse() {
        for (text in listOf("", "#", "blue", "#12", "#12345", "#GG0000", "#-12345", "#1234567")) assertNull(text, HexColor.parse(text))
    }
}
