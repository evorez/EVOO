package `in`.evorez.browser.browser

import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.ProtectionLevel
import `in`.evorez.browser.privacy.ProtectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CosmeticsPolicyTest {
    private val base = ProtectionPolicy.resolve(
        BrowserSettings(protection = ProtectionLevel.BALANCED),
        null,
        "example.com",
    )

    private fun policy(
        javaScript: Boolean = true,
        blockingEnabled: Boolean = true,
        cosmeticFiltering: Boolean = true,
    ) = base.copy(
        javaScript = javaScript,
        blockingEnabled = blockingEnabled,
        toggles = base.toggles.copy(cosmeticFiltering = cosmeticFiltering),
    )

    @Test
    fun enabledWhenPolicyAllows() {
        assertEquals(true, cosmeticEnabled(policy(), "https://example.com/"))
    }

    @Test
    fun disabledWhenBlockingOff() {
        assertEquals(false, cosmeticEnabled(policy(blockingEnabled = false), "https://example.com/"))
    }

    @Test
    fun disabledWhenCosmeticToggleOff() {
        assertEquals(false, cosmeticEnabled(policy(cosmeticFiltering = false), "http://example.com/"))
    }

    @Test
    fun untouchedWhenJavaScriptOff() {
        assertNull(cosmeticEnabled(policy(javaScript = false), "https://example.com/"))
    }

    @Test
    fun untouchedForNonHttpPages() {
        assertNull(cosmeticEnabled(policy(), "about:blank"))
        assertNull(cosmeticEnabled(policy(), "file:///sdcard/page.html"))
    }
}
