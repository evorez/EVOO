package `in`.evorez.browser

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import `in`.evorez.browser.dns.EncryptedDns
import `in`.evorez.browser.model.DnsProfile
import `in`.evorez.browser.model.HttpsMode
import `in`.evorez.browser.model.PrivacyToggles
import `in`.evorez.browser.model.ProtectionLevel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * EVO's encrypted DNS, end to end: WebView reaches names that only a fake
 * resolver knows, so a page that loads proves the route went through EVO.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class DnsRoutingTest : BrowserTest() {
    @Test
    fun pagesResolveThroughTheChosenResolver() {
        assumeTrue("This WebView can't route pages through EVO", container.dns.supported)
        val profile = DnsProfile("test-resolver", "Test resolver", dohUrl = server.url("/dns-query"))
        ui {
            container.updateSettings {
                it.copy(
                    customDnsProfiles = listOf(profile),
                    encryptedDnsProfileId = profile.id,
                    protection = ProtectionLevel.CUSTOM,
                    customProtection = PrivacyToggles(httpsMode = HttpsMode.OFF),
                )
            }
        }
        try {
            waitFor("the setting") { container.settings.encryptedDnsProfileId == profile.id }
            runBlocking { withTimeout(10_000) { container.dns.awaitApplied(container.settings) } }
            assertTrue(container.dns.state.value is EncryptedDns.State.Active)

            ui { vm.load("http://pages.evo.test:${server.port}/article") }
            waitForTitle("The quiet science of tides")
            assertTrue(server.dnsQueries.toString(), "pages.evo.test" in server.dnsQueries)

            // An unknown name fails with EVO's explanation; Android's DNS isn't consulted instead.
            openNewTab()
            ui { vm.load("https://missing.evo.test/") }
            try {
                waitForText("EVO's DNS couldn't find this site")
            } catch (e: ComposeTimeoutException) {
                screenshot("20-evo-dns-error")
                throw AssertionError(
                    "Page: ${vm.session.value?.state?.value}; proxy: ${container.dns.failureFor("missing.evo.test")}; " +
                        "asked: ${server.dnsQueries}",
                    e,
                )
            }
            screenshot("20-evo-dns-error")

            // Plain HTTP too, where the proxy itself answers.
            openNewTab()
            ui { vm.load("http://missing.evo.test:${server.port}/") }
            waitForText("EVO's DNS couldn't find this site")

            openNewTab()
            openMenu()
            tap("Settings")
            // Secure DNS now lives at the end of Privacy and security; the
            // page scrolls, so bring its heading into reach before checking.
            tap("Privacy and security")
            compose.onNodeWithText("DNS for pages in EVO").performScrollTo()
            waitForText("Applied by EVO")
            screenshot("21-evo-dns-settings")
        } finally {
            ui {
                container.updateSettings {
                    it.copy(
                        customDnsProfiles = emptyList(),
                        encryptedDnsProfileId = null,
                        protection = ProtectionLevel.BALANCED,
                        customProtection = PrivacyToggles(),
                    )
                }
            }
            waitFor("Android's DNS again") { container.dns.state.value == EncryptedDns.State.System }
        }
    }
}
