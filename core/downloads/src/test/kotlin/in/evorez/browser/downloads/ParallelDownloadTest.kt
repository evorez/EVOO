package `in`.evorez.browser.downloads

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FileSink(val file: File) : DownloadSink {
    override fun existingLength() = file.length()
    override fun open(append: Boolean): OutputStream = FileOutputStream(file, append)
    override fun openAt(): PositionedOutput = object : PositionedOutput {
        private val access = RandomAccessFile(file, "rw")
        private val channel = access.channel
        override fun write(buffer: ByteArray, count: Int, position: Long) {
            val bytes = java.nio.ByteBuffer.wrap(buffer, 0, count)
            while (bytes.hasRemaining()) channel.write(bytes, position + bytes.position())
        }
        override fun truncate(size: Long) { channel.truncate(size) }
        override fun sync() = Unit
        override fun close() = access.close()
    }
}

private class MemoryParts : PartsStore {
    var text: String? = null
    override fun load() = text
    override fun save(parts: String) { text = parts }
    override fun clear() { text = null }
}

/** A file server that can answer ranges, at a limited speed for each connection, and misbehave. */
private class FileServer(
    private val content: ByteArray,
    private val bytesPerSecond: Int = 0,
    private val ranges: Boolean = true,
    /** How many requests are answered before the link stops working. */
    private val uses: Int = Int.MAX_VALUE,
    private val atOnce: Int = Int.MAX_VALUE,
    /** Cuts the first responses short after this many bytes. */
    private val cutAfter: Int = 0,
    private val cuts: Int = 0,
) {
    private val socket = ServerSocket(0)
    val url = "http://127.0.0.1:${socket.localPort}/file.bin"
    val requests = AtomicInteger()
    val busiest = AtomicInteger()
    private val now = AtomicInteger()
    private val cut = AtomicInteger()
    @Volatile var etag = "\"v1\""

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { client.use { runCatching { serve(it) } } }
            }
        }
    }

    private fun serve(client: Socket) {
        val reader = client.getInputStream().bufferedReader()
        val out = client.getOutputStream()
        while (true) {
            reader.readLine() ?: return
            val headers = generateSequence { reader.readLine()?.takeIf(String::isNotEmpty) }
                .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
            val number = requests.incrementAndGet()
            val busy = now.incrementAndGet()
            try {
                if (number > uses || busy > atOnce) {
                    out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    continue
                }
                busiest.accumulateAndGet(busy, ::maxOf)
                val wanted = headers["range"]?.removePrefix("bytes=")
                    ?.takeIf { ranges && headers["if-range"].let { tag -> tag == null || tag == etag } }
                val from = wanted?.substringBefore('-')?.toInt() ?: 0
                val to = wanted?.substringAfter('-')?.toIntOrNull()?.plus(1)?.coerceAtMost(content.size) ?: content.size
                val status = if (wanted != null) "206 Partial Content\r\nContent-Range: bytes $from-${to - 1}/${content.size}" else "200 OK"
                out.write("HTTP/1.1 $status\r\nETag: $etag\r\nContent-Length: ${to - from}\r\n\r\n".toByteArray())
                var at = from
                while (at < to) {
                    if (cutAfter > 0 && at - from >= cutAfter && cut.get() < cuts) {
                        cut.incrementAndGet()
                        return
                    }
                    val count = minOf(16 * 1024, to - at)
                    out.write(content, at, count)
                    at += count
                    if (bytesPerSecond > 0) Thread.sleep(count * 1000L / bytesPerSecond)
                }
                out.flush()
            } finally {
                now.decrementAndGet()
            }
        }
    }

    fun close() = socket.close()
}

class ParallelDownloadTest {
    private val file = File.createTempFile("evo", ".bin")
    private val content = Random(7).nextBytes(12 * 1024 * 1024)
    private val parts = MemoryParts()
    private var server: FileServer? = null

    @After fun tearDown() {
        server?.close()
        file.delete()
    }

    private fun serve(made: FileServer) = made.also { server = it }

    private fun get(url: String, connections: Int = 16, validator: String? = null, cancelled: () -> Boolean = { false }, progress: (Long) -> Unit = {}) =
        HttpDownloader().download(
            TransferRequest(url, "EVO-test", null, validator, connections), FileSink(file), cancelled, parts,
            onProgress = { bytes, _ -> progress(bytes) },
        )

    private fun assertDownloaded(result: TransferResult) {
        assertEquals(TransferResult.Completed(content.size.toLong()), result)
        assertArrayEquals(content, file.readBytes())
        assertNull("The list of parts outlived the download", parts.text)
    }

    @Test fun severalConnectionsBeatAServerThatLimitsEach() {
        // One connection would need 12 seconds.
        val s = serve(FileServer(content, bytesPerSecond = 1024 * 1024))
        val start = System.nanoTime()
        assertDownloaded(get(s.url))
        val seconds = (System.nanoTime() - start) / 1e9
        println("REPORT: 12 MB from a server limiting each connection to 1 MB/s: ${"%.1f".format(seconds)} s with up to ${s.busiest.get()} connections, 12 s with one")
        assertTrue("Took $seconds s", seconds < 6)
        assertTrue(s.busiest.get() > 4)
    }

    @Test fun oneConnectionWhenOnlyOneIsAllowed() {
        val s = serve(FileServer(content))
        assertDownloaded(get(s.url, connections = 1))
        assertEquals(1, s.requests.get())
    }

    @Test fun linksThatWorkOnceStillDownload() {
        assertDownloaded(get(serve(FileServer(content, bytesPerSecond = 8 * 1024 * 1024, uses = 1)).url))
    }

    @Test fun serversWithoutRangesStillDownload() {
        assertDownloaded(get(serve(FileServer(content, bytesPerSecond = 8 * 1024 * 1024, ranges = false)).url))
    }

    @Test fun serversThatAllowFewConnectionsAreRespected() {
        val s = serve(FileServer(content, bytesPerSecond = 2 * 1024 * 1024, atOnce = 3))
        assertDownloaded(get(s.url))
        assertTrue(s.busiest.get() <= 3)
    }

    @Test fun droppedConnectionsAreMadeGood() {
        assertDownloaded(get(serve(FileServer(content, bytesPerSecond = 4 * 1024 * 1024, cutAfter = 600_000, cuts = 4)).url))
    }

    @Test fun aPausedDownloadContinuesWithTheRest() {
        val s = serve(FileServer(content, bytesPerSecond = 1024 * 1024))
        val stop = AtomicBoolean()
        val paused = get(s.url, cancelled = stop::get) { if (it > 5_000_000) stop.set(true) }
        assertTrue("$paused", paused is TransferResult.Cancelled && paused.bytes > 5_000_000)
        val checkpoint = Checkpoint.decode(parts.text!!)!!
        assertEquals((paused as TransferResult.Cancelled).bytes, checkpoint.stored.sumOf { it.last - it.first + 1 })
        for (range in checkpoint.stored) {
            val piece = RandomAccessFile(file, "r").use { f -> ByteArray((range.last - range.first + 1).toInt()).also { f.seek(range.first); f.readFully(it) } }
            assertArrayEquals(content.copyOfRange(range.first.toInt(), range.last.toInt() + 1), piece)
        }
        var least = Long.MAX_VALUE
        assertDownloaded(get(s.url, validator = "\"v1\"") { least = minOf(least, it) })
        assertTrue("Started over from $least", least >= paused.bytes)
    }

    @Test fun aFileThatChangedStartsOver() {
        val s = serve(FileServer(content))
        file.writeBytes(ByteArray(13 * 1024 * 1024) { 1 })
        parts.text = Checkpoint(content.size.toLong(), "\"v0\"", listOf(0L..999_999L, 5_000_000L..6_000_000L)).encode()
        assertDownloaded(get(s.url, validator = "\"v0\""))
    }

    @Test fun partsWithoutTheirListAreNotTrusted() {
        file.writeBytes(ByteArray(9_000_000) { 1 })
        parts.text = "damaged"
        assertDownloaded(get(serve(FileServer(content)).url, validator = "\"v1\""))
    }

    @Test fun checkpointsSurviveTheirText() {
        val checkpoint = Checkpoint(100, "\"tag-1\"", listOf(0L..9L, 20L..29L))
        assertEquals(checkpoint, Checkpoint.decode(checkpoint.encode()))
        assertEquals(Checkpoint(5, null, emptyList()), Checkpoint.decode(Checkpoint(5, null, emptyList()).encode()))
        assertNull(Checkpoint.decode("1-2"))
        assertNull(Checkpoint.decode(checkpoint.encode() + "\nx"))
    }

    @Test fun plansCoverEveryByteOnce() {
        val total = 40L * 1024 * 1024
        val plan = SegmentPlan(total, listOf(5_000_000L until 7_000_000L))
        val random = Random(3)
        val written = ArrayList<LongRange>()
        val active = ArrayList<Segment>()
        plan.first()?.let(active::add)
        while (!plan.isComplete) {
            if (active.isEmpty() || random.nextInt(4) == 0) plan.next()?.let(active::add)
            val piece = active.random(random)
            val count = minOf(60_000L, piece.end - piece.position)
            if (count > 0) written.add(piece.position until piece.position + count)
            piece.position += count
            if (piece.position >= piece.end || random.nextInt(200) == 0) {
                plan.release(piece)
                active.remove(piece)
            }
        }
        assertEquals(total - 2_000_000, written.sumOf { it.last - it.first + 1 })
        assertEquals(listOf(0L until total), plan.stored())
    }
}
