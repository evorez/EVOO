package `in`.evorez.browser.engine

import `in`.evorez.browser.engine.webview.CssColor
import `in`.evorez.browser.engine.webview.UserAgents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineHelpersTest {
    private val webViewUa = "Mozilla/5.0 (Linux; Android 10; K; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/143.0.0.0 Mobile Safari/537.36"

    @Test fun userAgents() {
        val mobile = UserAgents.mobile(webViewUa)
        assertFalse(mobile.contains("; wv"))
        assertFalse(mobile.contains("Version/4.0"))
        assertTrue(mobile.contains("Mobile Safari"))
        val desktop = UserAgents.desktop(webViewUa)
        assertTrue(desktop.contains("Chrome/143.0.0.0"))
        assertFalse(desktop.contains("Android"))
        assertFalse(desktop.contains("Mobile"))
    }

    @Test fun cssColours() {
        assertEquals(0xFFFFFFFF.toInt(), CssColor.parse("\"#fff\""))
        assertEquals(0xFF112233.toInt(), CssColor.parse("#112233"))
        assertEquals(0xFF010203.toInt(), CssColor.parse("rgb(1, 2, 3)"))
        assertNull(CssColor.parse("rgba(0, 0, 0, 0)"))
        assertNull(CssColor.parse("var(--x)"))
        assertNull(CssColor.parse(null))
    }

    @Test fun googleSignInHosts() {
        assertTrue(isGoogleSignInHost("accounts.google.com"))
        assertTrue(isGoogleSignInHost("accounts.google.co.uk"))
        assertTrue(isGoogleSignInHost("accounts.google.de"))
        assertTrue(isGoogleSignInHost("accounts.youtube.com"))
        assertTrue(isGoogleSignInHost("ACCOUNTS.GOOGLE.COM"))
        assertFalse(isGoogleSignInHost("accounts.google.com.evil.com"))
        assertFalse(isGoogleSignInHost("accounts.google.evil.com"))
        assertFalse(isGoogleSignInHost("evilaccounts.google.com"))
        assertFalse(isGoogleSignInHost("google.com"))
        assertFalse(isGoogleSignInHost("accounts.google"))
        assertFalse(isGoogleSignInHost(""))
        assertFalse(isGoogleSignInHost(null))
    }
}
