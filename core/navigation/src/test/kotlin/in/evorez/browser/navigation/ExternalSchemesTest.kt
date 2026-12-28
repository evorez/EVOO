package `in`.evorez.browser.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class ExternalSchemesTest {
    @Test
    fun blocksDangerousSchemesEverywhere() {
        for (url in listOf("javascript:alert(1)", "file:///sdcard/a.txt", "content://media/1", "jar:http://x/y.jar!/", "vbscript:x", "res://x")) {
            assertEquals(url, SchemeAction.BLOCK, ExternalSchemes.classify(url, isMainFrame = true))
            assertEquals(url, SchemeAction.BLOCK, ExternalSchemes.classify(url, isMainFrame = false))
        }
    }

    @Test
    fun blocksTopLevelDataButLoadsSubresources() {
        assertEquals(SchemeAction.BLOCK, ExternalSchemes.classify("data:text/html,<h1>x</h1>", isMainFrame = true))
        assertEquals(SchemeAction.LOAD, ExternalSchemes.classify("data:image/png;base64,x", isMainFrame = false))
    }

    @Test
    fun blocksUnparseableSchemesAsTopLevelOnly() {
        for (url in listOf("just-a-path", "://broken", "http://[::1")) {
            assertEquals(url, SchemeAction.BLOCK, ExternalSchemes.classify(url, isMainFrame = true))
            assertEquals(url, SchemeAction.LOAD, ExternalSchemes.classify(url, isMainFrame = false))
        }
    }

    @Test
    fun loadsWebSchemes() {
        for (url in listOf("http://example.com/", "https://example.com/x?y=1", "about:blank", "blob:https://example.com/uuid")) {
            assertEquals(url, SchemeAction.LOAD, ExternalSchemes.classify(url, isMainFrame = true))
        }
    }

    @Test
    fun sendsAppSchemesExternal() {
        for (url in listOf("tel:+91194", "mailto:a@b.c", "intent://scan#Intent;scheme=zxing;end", "upi://pay?pa=x")) {
            assertEquals(url, SchemeAction.EXTERNAL, ExternalSchemes.classify(url, isMainFrame = true))
        }
    }
}
