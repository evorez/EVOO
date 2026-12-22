package `in`.evorez.browser

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** A minimal HTTP server on localhost, so the tests need no network. */
class TestServer : Closeable {
    private class Reply(val body: String, val type: String = "text/html; charset=utf-8", val headers: List<String> = emptyList())

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val executor = Executors.newCachedThreadPool()

    /** Paths requested so far, including queries. */
    val requests = CopyOnWriteArrayList<String>()

    fun url(path: String) = "http://127.0.0.1:${socket.localPort}$path"

    init {
        executor.execute {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                executor.execute { runCatching { serve(client) } }
            }
        }
    }

    private fun serve(client: Socket) = client.use { connection ->
        connection.soTimeout = 10_000
        val input = connection.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val requestLine = input.readLine() ?: return@use
        var cookie = ""
        while (true) {
            val header = input.readLine()
            if (header.isNullOrEmpty()) break
            if (header.startsWith("Cookie:", ignoreCase = true)) cookie = header.substringAfter(':').trim()
        }
        val target = requestLine.split(' ').getOrNull(1) ?: return@use
        requests += target
        val reply = reply(target.substringBefore('?'), cookie)
        val body = (reply?.body ?: "Not found").toByteArray()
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

    private fun reply(path: String, cookie: String): Reply? = when (path) {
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
        "/favicon.ico" -> null
        else -> null
    }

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
