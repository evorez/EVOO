package `in`.evorez.browser.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadFrameTest {
    @Test fun cachedFaviconShowsInsideFrameForNormalDownloads() {
        assertEquals(DownloadFrameContent.Favicon, downloadFrameContent(isPrivate = false, hasCachedFavicon = true))
    }

    @Test fun noCacheFallsBackToFileGlyph() {
        assertEquals(DownloadFrameContent.Glyph, downloadFrameContent(isPrivate = false, hasCachedFavicon = false))
    }

    @Test fun privateDownloadsNeverShowSourceMark() {
        assertEquals(DownloadFrameContent.Glyph, downloadFrameContent(isPrivate = true, hasCachedFavicon = true))
        assertEquals(DownloadFrameContent.Glyph, downloadFrameContent(isPrivate = true, hasCachedFavicon = false))
    }
}
