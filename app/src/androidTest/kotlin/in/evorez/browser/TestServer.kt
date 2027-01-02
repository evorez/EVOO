package `in`.evorez.browser

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.math.PI
import kotlin.math.sin

/** A minimal HTTP server on localhost, so the tests need no network. */
class TestServer : Closeable {
    private class Reply(val body: ByteArray, val type: String = "text/html; charset=utf-8", val headers: List<String> = emptyList()) {
        constructor(body: String, type: String = "text/html; charset=utf-8", headers: List<String> = emptyList()) :
            this(body.toByteArray(), type, headers)
    }

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val executor = Executors.newCachedThreadPool()

    /** Paths requested so far, including queries. */
    val requests = CopyOnWriteArrayList<String>()

    /** Names asked of the fake DNS-over-HTTPS resolver at `/dns-query`. */
    val dnsQueries = CopyOnWriteArrayList<String>()

    val port: Int get() = socket.localPort

    fun url(path: String) = "http://127.0.0.1:${socket.localPort}$path"

    init {
        executor.execute {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                // close() may shut the pool down between accept() and here;
                // a rejected serve task must never crash the test process.
                try {
                    executor.execute { runCatching { serve(client) } }
                } catch (rejected: RejectedExecutionException) {
                    runCatching { client.close() }
                    break
                }
            }
        }
    }

    private fun serve(client: Socket) = client.use { connection ->
        connection.soTimeout = 10_000
        val input = connection.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val requestLine = input.readLine() ?: return@use
        var cookie = ""
        var length = 0
        while (true) {
            val header = input.readLine()
            if (header.isNullOrEmpty()) break
            if (header.startsWith("Cookie:", ignoreCase = true)) cookie = header.substringAfter(':').trim()
            if (header.startsWith("Content-Length:", ignoreCase = true)) length = header.substringAfter(':').trim().toInt()
        }
        val target = requestLine.split(' ').getOrNull(1) ?: return@use
        requests += target
        val reply = if (target == "/dns-query") {
            val query = CharArray(length)
            var read = 0
            while (read < length) read += input.read(query, read, length - read).takeIf { it >= 0 } ?: return@use
            Reply(resolve(ByteArray(length) { query[it].code.toByte() }), type = "application/dns-message")
        } else {
            reply(target.substringBefore('?'), cookie, target.substringAfter('?', ""))
        }
        val body = reply?.body ?: "Not found".toByteArray()
        val head = buildString {
            append(if (reply == null) "HTTP/1.1 404 Not Found\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: ${reply?.type ?: "text/plain"}\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            reply?.headers?.forEach { append("$it\r\n") }
            append("Connection: close\r\n\r\n")
        }
        connection.getOutputStream().apply {
            write(head.toByteArray())
            write(body)
            flush()
        }
    }

    private fun reply(path: String, cookie: String, query: String = ""): Reply? = when (path) {
        "/home" -> page("EVO test home", "<h1>Home</h1><p><a id=\"next\" href=\"/second\">Next page</a></p>")
        "/second" -> page("Second page", "<h1>Second page</h1><p>You followed a link.</p>")
        "/article" -> page("The quiet science of tides", ARTICLE)
        "/files" -> page(
            "Files",
            "<p><a id=\"popup\" target=\"_blank\" href=\"/report.txt\">Report in a new tab</a></p>" +
                "<p style=\"margin-top:48px\"><a id=\"direct\" href=\"/report.txt\">Report here</a></p>",
        )
        "/ads" -> page(
            "Ads page",
            "<h1>Ads</h1><img src=\"https://doubleclick.net/pixel.gif\">" +
                "<script src=\"https://www.google-analytics.com/analytics.js\"></script>",
        )
        "/card-a" -> page("Card A", "<p>First card.</p>")
        "/card-b" -> page("Card B", "<p>Second card.</p>")
        // Blocking fixtures; `localhost` is a third party to a page on 127.0.0.1.
        "/fixtures" -> page(
            "Blocking fixtures",
            "<div class=\"evo-sponsored\" id=\"sponsored\">Sponsored</div><div id=\"content\">Content</div>" +
                "<img src=\"/fixtures/evo-banner.png\">" +
                "<script src=\"/fixtures/evo-first.js\"></script>" +
                "<script src=\"http://localhost:$port/fixtures/evo-partner.js\"></script>" +
                "<script src=\"http://localhost:$port/fixtures/evo-spy.js\"></script>",
        )
        "/fixtures/evo-first.js" -> Reply("window.firstParty = true", type = "text/javascript")
        "/fixtures/evo-partner.js" -> Reply("window.partner = true", type = "text/javascript")
        "/fixtures/evo-spy.js" -> Reply("window.spy = true", type = "text/javascript")
        // Fine red and blue stripes: sharp through plain translucency, purple when blurred.
        "/stripes" -> page(
            "Stripes",
            "<style>body{margin:0;background:repeating-linear-gradient(90deg,#f00 0 4px,#00f 4px 8px)}</style>" +
                "<div style=\"height:3000px\"></div>",
        )
        "/fixedbar" -> page(
            "Fixed bar",
            "<div style=\"height:3000px\">Scroll me</div>" +
                "<div style=\"position:fixed;left:0;right:0;bottom:0;height:56px;background:#2a7;color:#fff\">Accept cookies</div>",
        )
        "/fixedheader" -> page(
            "Fixed header",
            "<div style=\"position:fixed;left:0;right:0;top:0;height:56px;background:#27a;color:#fff\">Site header</div>" +
                "<div style=\"height:3000px;padding-top:56px\">Scroll me</div>",
        )
        "/login" -> Reply(
            html("Signed in", "<p>Cookie stored.</p>"),
            headers = listOf("Set-Cookie: session=evo-test; Path=/; Max-Age=3600; SameSite=Lax"),
        )
        "/whoami" -> page("cookie: ${cookie.ifEmpty { "none" }}", "<p>Checked cookies.</p>")
        "/report.txt" -> Reply(
            "EVO test report\n".repeat(64),
            type = "text/plain",
            headers = listOf("Content-Disposition: attachment; filename=\"evo-report.txt\""),
        )
        "/secret.txt" -> Reply(
            "For private tabs only\n",
            type = "text/plain",
            headers = listOf("Content-Disposition: attachment; filename=\"evo-secret.txt\""),
        )
        "/media" -> page(
            "Tone",
            "<audio id=\"tone\" src=\"/tone.wav\" loop></audio><p><button id=\"play\" style=\"font-size:32px;padding:16px\" " +
                "onclick=\"document.getElementById('tone').play()\">Play tone</button></p>",
        )
        "/video" -> page(
            "Video",
            // The tone stands in for a film; only its element matters.
            "<video id=\"clip\" src=\"/tone.wav\" loop style=\"width:100%;height:200px;background:#000\"></video>" +
                "<p><button id=\"play\" style=\"font-size:32px;padding:16px\" onclick=\"var v=document.getElementById('clip');v.play();" +
                "(v.requestFullscreen||v.webkitRequestFullscreen).call(v)\">Play video</button></p>",
        )
        // EVO4-10 end-to-end fixtures: real EasyList rules that match localhost
        // paths (/ads/cbr.js$script, /ads/spacer.$image, /ads/rectangle_$subdocument),
        // so the production WebViewClient path can be proven against the request log.
        "/adtest" -> page(
            "Ad test",
            "<script src=\"/ads/cbr.js\"></script>" +
                "<img src=\"/ads/spacer.gif\" width=\"1\" height=\"1\">" +
                "<iframe src=\"/ads/rectangle_300x250\"></iframe>" +
                "<script src=\"/keep.js\"></script>",
        )
        "/ads/cbr.js" -> Reply("window.adScript = true", type = "text/javascript")
        "/ads/spacer.gif" -> Reply(GIF_1X1, type = "image/gif")
        "/ads/rectangle_300x250" -> page("Ad frame", "<p>advert</p>")
        "/keep.js" -> Reply("window.keepScript = true", type = "text/javascript")
        // Fetch-semantics diagnostic: no-cors fetch to a downloaded-list
        // host (absent from every bundled list, so the JS guard cannot
        // see it). The outcome distinguishes a true network failure
        // (rejected) from a delivered 403 response (resolved:opaque).
        "/fetchdiag" -> page(
            "Fetch diag",
            "<script>window.__diag = {};</script>" +
                "<script>" +
                "(function(){" +
                "fetch('https://adsrvr.org/evo-diag-probe', {mode: 'no-cors'}).then(function(r){window.__diag.fetch='resolved:'+r.type}).catch(function(e){window.__diag.fetch='rejected'});" +
                "var x=new XMLHttpRequest(); x.open('GET','https://adsrvr.org/evo-diag-probe');" +
                "x.onerror=function(){window.__diag.xhr='error'};" +
                "x.onload=function(){window.__diag.xhr='load:'+x.status};" +
                "x.send();" +
                "})();" +
                "</script>",
        )
        // Worker-fetch diagnostic: document-start scripts do not run in
        // dedicated workers, so this channel can only be covered by the
        // network layer. The fetch outcome (resolved vs rejected) is
        // recorded, but the gated property is the privacy one: the
        // blocked probe must never reach this server, while the
        // control probe must.
        "/ads/workerprobe" -> Reply("ad-worker-probe", type = "text/plain")
        "/keep-workerprobe" -> Reply("keep-worker-probe", type = "text/plain")
        "/workerdiag" -> page(
            "Worker diag",
            "<script>window.__workerDiag = '';</script>" +
                "<script>" +
                "(function(){" +
                "try {" +
                "var ad = location.origin + '/ads/workerprobe';" +
                "var keep = location.origin + '/keep-workerprobe';" +
                "var src = \"fetch('\" + ad + \"',{mode:'no-cors'}).then(function(r){return fetch('\" + keep + \"',{mode:'no-cors'})}).then(function(r){postMessage('resolved:'+r.type)}).catch(function(e){postMessage('rejected')})\";" +
                "var w = new Worker(URL.createObjectURL(new Blob([src], {type: 'text/javascript'})));" +
                "w.onmessage = function(e){ window.__workerDiag = e.data; };" +
                "w.onerror = function(){ window.__workerDiag = 'worker-error'; };" +
                "} catch (e) { window.__workerDiag = 'worker-threw'; }" +
                "})();" +
                "</script>",
        )
        // CSP fixture: strict script-src 'self' silently blocks the
        // guard's DOM-injected page-world copy (inline script element).
        // The probe script is external (allowed) and runs at load time,
        // after the onPageStarted evaluateJavascript reinstall.
        "/csp-probe.js" -> Reply(
            "window.__csp = {};" +
                "addEventListener('load', function(){" +
                "fetch('/ads/fetchprobe').then(function(r){window.__csp.fetch='resolved:'+r.status}).catch(function(e){window.__csp.fetch='rejected'});" +
                "var x=new XMLHttpRequest(); x.open('GET','/ads/xhrprobe');" +
                "x.onerror=function(){window.__csp.xhr='error'};" +
                "x.onload=function(){window.__csp.xhr='load:'+x.status};" +
                "x.send();" +
                "});",
            type = "text/javascript",
        )
        "/cspcheck" -> Reply(
            html("CSP check", "<script src=\"/csp-probe.js\"></script><p>csp guard check</p>"),
            headers = listOf("Content-Security-Policy: script-src 'self'"),
        )
        "/ads/fetchprobe" -> Reply("ad-fetch-probe", type = "text/plain")
        "/ads/xhrprobe" -> Reply("ad-xhr-probe", type = "text/plain")
        "/ads/beaconprobe" -> Reply("ok", type = "text/plain")
        "/keep-fetch" -> Reply("keep-fetch", type = "text/plain")
        "/keep.gif" -> Reply(GIF_1X1, type = "image/gif")
        // Shield 2.0 fixture: one probe per interception path. Flags land
        // on window.__shield; the test asserts both the JS-visible outcome
        // and that blocked probes never reach this server.
        "/shieldcheck" -> page(
            "Shield check",
            "<script>window.__shield = {};</script>" +
                "<script src=\"/ads/cbr.js\" onerror=\"window.__shield.scriptError=true\"></script>" +
                "<script src=\"/keep.js\" onload=\"window.__shield.keepLoaded=true\"></script>" +
                "<img src=\"/ads/spacer.gif\" onerror=\"window.__shield.imgError=true\" onload=\"window.__shield.imgLoad=true\">" +
                "<img src=\"/keep.gif\" onload=\"window.__shield.keepImg=true\" onerror=\"window.__shield.keepImgError=true\">" +
                "<iframe src=\"/ads/rectangle_300x250\"></iframe>" +
                "<script>" +
                "(function(){" +
                "fetch('/ads/fetchprobe').then(function(r){window.__shield.fetch='resolved:'+r.status}).catch(function(e){window.__shield.fetch='rejected'});" +
                "fetch('/keep-fetch').then(function(r){window.__shield.keepFetch='resolved:'+r.status}).catch(function(e){window.__shield.keepFetch='rejected'});" +
                "var x=new XMLHttpRequest(); x.open('GET','/ads/xhrprobe');" +
                "x.onerror=function(){window.__shield.xhr='error'};" +
                "x.onload=function(){window.__shield.xhr='load:'+x.status};" +
                "x.send();" +
                "var kx=new XMLHttpRequest(); kx.open('GET','/keep-fetch');" +
                "kx.onerror=function(){window.__shield.keepXhr='error'};" +
                "kx.onload=function(){window.__shield.keepXhr='load:'+kx.status};" +
                "kx.send();" +
                "try{window.__shield.beacon=navigator.sendBeacon('/ads/beaconprobe','x')?'queued':'refused'}catch(e){window.__shield.beacon='threw'}" +
                "var d=document.createElement('script'); d.src='/ads/cbr.js';" +
                "d.onerror=function(){window.__shield.dynError=true};" +
                "(document.head||document.documentElement).appendChild(d);" +
                "})();" +
                "</script>",
        )
        "/counter" -> page(
            counterTitle(query),
            "<div id=\"n\">0</div>" +
                "<script>var n=0;setInterval(function(){n++;document.getElementById('n').textContent=n;},200);</script>",
        )
        "/tone.wav" -> Reply(TONE, type = "audio/wav")
        "/favicon.ico" -> null
        else -> null
    }

    /** Names under `.evo.test` live on this machine, except `missing.evo.test`; others don't exist. */
    private fun resolve(query: ByteArray): ByteArray {
        val labels = mutableListOf<String>()
        var offset = 12
        while (query[offset].toInt() != 0) {
            val size = query[offset].toInt()
            labels += String(query, offset + 1, size, Charsets.US_ASCII)
            offset += size + 1
        }
        val name = labels.joinToString(".")
        val type = query[offset + 2].toInt()
        dnsQueries += name
        val found = name.endsWith(".evo.test") && !name.startsWith("missing")
        val response = query.copyOfRange(0, offset + 5)
        response[2] = 0x81.toByte()
        response[3] = (if (found) 0x80 else 0x83).toByte()
        response[10] = 0
        response[11] = 0
        if (!found || type != 1) return response
        response[7] = 1
        return response + byteArrayOf(0xC0.toByte(), 12, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 127, 0, 0, 1)
    }

    /** /counter?t=HoldTab serves the counter script under that title. */
    private fun counterTitle(query: String): String =
        query.split('&').firstOrNull { it.startsWith("t=") }?.substring(2)
            ?.replace(Regex("[^A-Za-z0-9 _-]"), "")?.takeIf { it.isNotBlank() } ?: "Counter"

    private fun page(title: String, body: String) = Reply(html(title, body))

    private fun html(title: String, body: String) =
        "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>$title</title>" +
            "<style>body{font:18px/1.6 serif;margin:24px}</style></head><body>$body</body></html>"

    override fun close() {
        socket.close()
        executor.shutdownNow()
    }

    private companion object {
        /** Five seconds of a quiet 440 Hz tone, as 8 kHz 16-bit mono PCM. */
        /** Smallest valid transparent GIF (1x1). */
        val GIF_1X1: ByteArray = java.util.Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==")

        val TONE: ByteArray = run {
            val samples = 8_000 * 5
            val wav = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
            wav.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVE".toByteArray())
            wav.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
                .putInt(8_000).putInt(16_000).putShort(2).putShort(16)
            wav.put("data".toByteArray()).putInt(samples * 2)
            repeat(samples) { wav.putShort((sin(it * 2 * PI * 440 / 8_000) * 1_000).toInt().toShort()) }
            wav.array()
        }

        val ARTICLE = buildString {
            append("<nav><a href=\"/home\">Home</a> <a href=\"/second\">News</a></nav><article><h1>The quiet science of tides</h1>")
            val paragraphs = listOf(
                "Twice a day, along most coasts, the sea climbs the shore and then withdraws, so regularly that " +
                    "fishing villages planned their work around it long before anyone could explain the cause.",
                "The explanation begins with gravity. The Moon pulls a little harder on the side of the Earth " +
                    "that faces it than on the centre, and a little less on the far side, stretching the oceans.",
                "Those two bulges of water sweep around the planet as it turns. A harbour passes through both " +
                    "of them in about a day, which is why many places see two high tides and two low tides.",
                "The Sun joins in as well. When the Sun and Moon line up, at new and full moon, their effects " +
                    "add together and produce spring tides, which have the widest range of the month.",
                "Coastlines complicate the picture. In long, narrowing bays the water can slosh and build, " +
                    "raising the range to many metres, while enclosed seas may barely notice the tide at all.",
                "Modern tide tables combine decades of measurements with dozens of astronomical cycles, and " +
                    "they remain one of the most reliable forecasts that science offers anywhere on Earth.",
            )
            paragraphs.forEach { append("<p>").append(it).append("</p>") }
            append("</article><footer>Footer links and notices</footer>")
        }
    }
}
