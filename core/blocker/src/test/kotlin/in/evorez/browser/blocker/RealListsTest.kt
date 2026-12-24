package `in`.evorez.browser.blocker

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The default lists as their publishers serve them, against requests a site needs
 * and requests it can do without. Types are inferred as the app infers them.
 *
 * Needs EVO_FILTER_LISTS, a folder with easylist.txt and easyprivacy.txt, and optionally
 * HaGeZi's pro.mini.txt and AdAway's hosts.txt; CI downloads them. Skipped otherwise.
 */
class RealListsTest {
    private class Request(val url: String, val page: String, val accept: String = ANY, val method: String = "GET")

    @Test fun sitesKeepWorkingAndAdsAreBlocked() {
        val directory = File(System.getenv("EVO_FILTER_LISTS").orEmpty())
        val easylist = File(directory, "easylist.txt")
        val easyprivacy = File(directory, "easyprivacy.txt")
        // Without the lists (not set, or a publisher was down) there is nothing to check.
        assumeTrue("No filter lists in EVO_FILTER_LISTS", easylist.isFile && easyprivacy.isFile)
        val engine = FilterEngine.build(
            FilterListCatalog.bundledSources() + listOf(
                FilterSource("easylist", BlockCategory.ADS, easylist.readLines().asSequence()),
                FilterSource("easyprivacy", BlockCategory.TRACKERS, easyprivacy.readLines().asSequence()),
            ) + listOf("hagezi-pro-mini" to "pro.mini.txt", "adaway" to "hosts.txt").mapNotNull { (id, name) ->
                File(directory, name).takeIf { it.isFile }?.let { FilterSource(id, BlockCategory.ADS, it.readLines().asSequence()) }
            },
        )
        fun blocked(request: Request): Boolean {
            val headers = mutableMapOf("Accept" to request.accept, "Referer" to request.page)
            if (request.method == "POST") headers["Content-Type"] = "application/json"
            val types = RequestTypes.infer(request.url, headers, false)
            return engine.match(request.url, request.page, types) != null
        }

        val broken = needed.filter(::blocked).map { it.url }
        assertEquals("Requests sites need were blocked", emptyList<String>(), broken)

        val missed = unwanted.filterNot(::blocked).map { it.url }
        val start = System.nanoTime()
        repeat(100) { (needed + unwanted).forEach(::blocked) }
        val micros = (System.nanoTime() - start) / 1_000 / (100 * (needed.size + unwanted.size))
        println(
            "REPORT: default lists: ${engine.networkRuleCount} network rules; ${unwanted.size - missed.size} of ${unwanted.size} " +
                "ad and tracker requests blocked; 0 of ${needed.size} needed requests blocked; $micros µs a request",
        )
        // Lists change daily; a few misses are theirs, many would be a matching bug.
        assertTrue("Ads and trackers not blocked: $missed", missed.size <= unwanted.size / 8)
    }

    private companion object {
        const val ANY = "*/*"
        const val IMAGE = "image/avif,image/webp,image/apng,image/*,*/*;q=0.8"
        const val CSS = "text/css,*/*;q=0.1"
        const val HTML = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"

        const val SHOP = "https://shop.example.in/checkout"
        const val SITE = "https://example.org/article"

        // Payments, sign-in, challenges, libraries, fonts, embeds and first-party assets.
        val needed = listOf(
            Request("https://js.stripe.com/v3/", SHOP),
            Request("https://api.stripe.com/v1/payment_intents/pi_1/confirm", SHOP, method = "POST"),
            Request("https://checkout.razorpay.com/v1/checkout.js", SHOP),
            Request("https://api.razorpay.com/v1/standard_checkout/payments", SHOP, method = "POST"),
            Request("https://securegw.paytm.in/merchantpgpui/checkoutjs/merchants/ABC.js", SHOP),
            Request("https://www.paypal.com/sdk/js?client-id=abc", SHOP),
            Request("https://accounts.google.com/gsi/client", SITE),
            Request("https://www.googleapis.com/identitytoolkit/v3/relyingparty/verifyPassword?key=k", SITE, method = "POST"),
            Request("https://appleid.cdn-apple.com/appleauth/static/jsapi/appleid/1/en_US/appleid.auth.js", SITE),
            Request("https://www.google.com/recaptcha/api.js", SITE),
            Request("https://challenges.cloudflare.com/turnstile/v0/api.js", SITE),
            Request("https://js.hcaptcha.com/1/api.js", SITE),
            Request("https://cdnjs.cloudflare.com/ajax/libs/jquery/3.7.1/jquery.min.js", SITE),
            Request("https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/js/bootstrap.bundle.min.js", SITE),
            Request("https://unpkg.com/react@18/umd/react.production.min.js", SITE),
            Request("https://fonts.googleapis.com/css2?family=Roboto", SITE, CSS),
            Request("https://fonts.gstatic.com/s/roboto/v30/KFOmCnqEu92Fr1Mu4mxK.woff2", SITE),
            Request("https://www.youtube.com/embed/dQw4w9WgXcQ", SITE, HTML),
            Request("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", SITE, IMAGE),
            Request("https://player.vimeo.com/video/76979871", SITE, HTML),
            Request("https://www.google.com/maps/embed?pb=!1m18", SITE, HTML),
            Request("https://api.github.com/repos/evorez/EVOO", "https://github.com/"),
            Request("https://en.wikipedia.org/w/load.php?modules=startup", "https://en.wikipedia.org/wiki/Srinagar"),
            Request("https://m.media-amazon.com/images/I/71abc.jpg", "https://www.amazon.in/", IMAGE),
            Request("https://rukminim2.flixcart.com/image/416/416/xyz.jpeg", "https://www.flipkart.com/", IMAGE),
            Request("https://www.greaterkashmir.com/wp-content/uploads/2026/12/photo.jpg", "https://www.greaterkashmir.com/", IMAGE),
            Request("https://www.irctc.co.in/eticketing/protected/mapps1/tripsV2", "https://www.irctc.co.in/nget/train-search", method = "POST"),
            Request("https://soundcloud.com/resolve?url=a", "https://soundcloud.com/discover"),
        )

        val unwanted = listOf(
            Request("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js", SITE),
            Request("https://securepubads.g.doubleclick.net/tag/js/gpt.js", SITE),
            Request("https://googleads.g.doubleclick.net/pagead/id", SITE),
            Request("https://www.googletagservices.com/tag/js/gpt.js", SITE),
            Request("https://www.google-analytics.com/analytics.js", SITE),
            Request("https://www.google-analytics.com/g/collect?v=2", SITE, method = "POST"),
            Request("https://www.googletagmanager.com/gtag/js?id=G-ABC", SITE),
            Request("https://static.criteo.net/js/ld/ld.js", SITE),
            Request("https://cdn.taboola.com/libtrc/site/loader.js", SITE),
            Request("https://widgets.outbrain.com/outbrain.js", SITE),
            Request("https://c.amazon-adsystem.com/aax2/apstag.js", SITE),
            Request("https://connect.facebook.net/en_US/fbevents.js", SITE),
            Request("https://static.hotjar.com/c/hotjar-123.js?sv=6", SITE),
            Request("https://sb.scorecardresearch.com/beacon.js", SITE),
            Request("https://secure.quantserve.com/quant.js", SITE),
            Request("https://bat.bing.com/bat.js", SITE),
            Request("https://analytics.tiktok.com/i18n/pixel/events.js", SITE),
            Request("https://ib.adnxs.com/ut/v3", SITE, method = "POST"),
            Request("https://fastlane.rubiconproject.com/a/api/fastlane.json", SITE),
            Request("https://static.ads-twitter.com/uwt.js", SITE),
            Request("https://snap.licdn.com/li.lms-analytics/insight.min.js", SITE),
        )
    }
}
