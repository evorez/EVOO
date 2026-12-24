package `in`.evorez.browser.blocking

import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.privacy.ProtectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class PageContextTest {
    private val page = PageContext(ProtectionPolicy.resolve(BrowserSettings(), null, "example.com"))

    private fun block(ads: Int = 0, trackers: Int = 0) {
        page.ads.addAndGet(ads)
        page.trackers.addAndGet(trackers)
    }

    private fun counts() = page.ads.get() to page.trackers.get()

    @Test
    fun keepsWhatWasBlockedBeforeTheStartWasReported() {
        page.documentRequested()
        page.documentStarted()
        block(ads = 3)
        page.documentFinished()

        // Newer WebViews report the start when the document commits.
        page.documentRequested()
        block(ads = 1, trackers = 2)
        page.documentStarted()
        block(trackers = 1)
        assertEquals(1 to 3, counts())
    }

    @Test
    fun startsAfreshWhenTheStartComesBeforeTheRequest() {
        // Older WebViews report the start when the navigation begins.
        page.documentStarted()
        page.documentRequested()
        block(ads = 2, trackers = 1)
        page.documentFinished()

        page.documentStarted()
        page.documentRequested()
        block(ads = 1)
        assertEquals(1 to 0, counts())
    }
}
