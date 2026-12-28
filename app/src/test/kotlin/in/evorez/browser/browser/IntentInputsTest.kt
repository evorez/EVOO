package `in`.evorez.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IntentInputsTest {

    @Test
    fun viewAcceptsHttpAndHttpsOnly() {
        assertEquals("https://example.com", IntentInputs.fromView("https://example.com"))
        assertEquals("http://example.com", IntentInputs.fromView("http://example.com"))
        assertEquals("HTTP://example.com", IntentInputs.fromView("HTTP://example.com"))
        assertNull(IntentInputs.fromView("ftp://example.com"))
        assertNull(IntentInputs.fromView("intent://example.com"))
        assertNull(IntentInputs.fromView(null))
    }

    @Test
    fun sendExtractsFirstLinkOrFallsBackToText() {
        assertEquals("https://example.com/x", IntentInputs.fromSend("look at https://example.com/x please"))
        assertEquals("plain shared text", IntentInputs.fromSend("plain shared text"))
        assertNull(IntentInputs.fromSend(null))
    }

    @Test
    fun searchIsShapedAsOmniboxQuery() {
        assertEquals("? cats", IntentInputs.fromSearch("cats"))
        assertNull(IntentInputs.fromSearch(null))
    }

    @Test
    fun inputsAreCapped() {
        val big = "x".repeat(9_000)
        assertEquals(8_000, IntentInputs.fromView("https://e/$big")?.length)
        assertEquals(8_000, IntentInputs.fromSend(big)?.length)
        val search = IntentInputs.fromSearch(big)
        assertEquals(8_000, search?.length)
        assertEquals("? ", search?.take(2))
    }
}
