package `in`.evorez.browser.downloads

import java.io.IOException
import java.net.HttpURLConnection
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Fetches one file over several connections. Many servers limit each connection rather than
 * each visitor, and on long or lossy routes one connection never fills the line, so parts
 * fetched side by side finish sooner. It can't exceed what the network itself carries.
 *
 * The connection that is already open carries on alone until a second one has been answered:
 * links that work only once, and servers without ranges, then download as they always did.
 * After that, connections are added for as long as they make the transfer faster.
 */
internal class ParallelTransfer(
    private val plan: SegmentPlan,
    private val output: PositionedOutput,
    private val parts: PartsStore,
    private val validator: String?,
    private val allowed: Int,
    private val isCancelled: () -> Boolean,
    private val onConnections: (Int) -> Unit,
    private val onProgress: (Long, Long) -> Unit,
    /** Opens the file from a position up to, but not including, another. */
    private val request: (url: String, start: Long, end: Long) -> HttpURLConnection,
) {
    private val threads = Executors.newCachedThreadPool { work -> Thread(work, "download-part").apply { isDaemon = true } }
    private val open = ConcurrentHashMap.newKeySet<HttpURLConnection>()
    private val running = AtomicInteger()

    @Volatile private var stopping = false

    /** The server answered a request for the middle of the file. */
    @Volatile private var shares = false

    /** Set once the server turns a connection away. */
    @Volatile private var refused = false
    @Volatile private var failure: IOException? = null

    fun run(first: HttpURLConnection): TransferResult {
        // From here on the file's length says nothing about what it holds.
        save()
        val address = first.url.toString()
        val piece = plan.first() ?: return finish()
        start { carryOn(first, piece, address) }
        if (allowed > 1) start { lookAhead(piece, address) }
        try {
            supervise(address)
        } finally {
            stopping = true
            open.forEach { runCatching { it.disconnect() } }
            threads.shutdown()
            threads.awaitTermination(5, TimeUnit.SECONDS)
        }
        if (plan.isComplete) return finish()
        save()
        val received = plan.received
        if (isCancelled()) return TransferResult.Cancelled(received)
        return TransferResult.Failed(failure?.message ?: "The connection ended early", received)
    }

    private fun finish(): TransferResult {
        output.truncate(plan.total)
        output.sync()
        parts.clear()
        return TransferResult.Completed(plan.total)
    }

    /** Reports progress, keeps the list of parts current, and adds connections while that helps. */
    private fun supervise(address: String) {
        val clock = { System.nanoTime() / 1_000_000 }
        var saved = clock()
        var measured = clock()
        var measuredBytes = plan.received
        var best = 0L
        var flat = 0
        var shown = 0
        var idle = 0
        while (!plan.isComplete && !isCancelled()) {
            Thread.sleep(TICK)
            val now = clock()
            val bytes = plan.received
            onProgress(bytes, plan.total)
            running.get().let { count -> if (count != shown) onConnections(count).also { shown = count } }
            if (now - saved >= SAVE_EVERY) {
                saved = now
                save()
            }
            if (running.get() == 0) {
                // Every connection gave up. Wait a little longer each time before giving up too.
                if (plan.isComplete || idle >= RETRIES || (refused && !shares)) return
                sleep(RETRY_AFTER shl idle)
                idle++
                measuredBytes = plan.received
                measured = clock()
                start { work(address) }
                continue
            }
            if (now - measured < MEASURE) continue
            val speed = (bytes - measuredBytes) * 1000 / (now - measured)
            if (speed > 0) idle = 0
            if (shares && flat < ROUNDS && !refused) {
                if (speed > best * WORTHWHILE) {
                    val more = running.get().coerceAtLeast(2).coerceAtMost(allowed - running.get())
                    repeat(more) { start { work(address) } }
                    flat = 0
                } else {
                    flat++
                }
                best = maxOf(best, speed)
            }
            measured = now
            measuredBytes = bytes
        }
    }

    private fun sleep(millis: Long) {
        var left = millis
        while (left > 0 && !stopping && !isCancelled()) {
            Thread.sleep(minOf(left, TICK))
            left -= TICK
        }
    }

    private fun start(work: () -> Unit) {
        running.incrementAndGet()
        threads.execute {
            try {
                work()
            } catch (e: IOException) {
                if (!stopping) failure = e
            } finally {
                running.decrementAndGet()
            }
        }
    }

    /** The first connection: its response runs to the end of the file, so it can always go on. */
    private fun carryOn(connection: HttpURLConnection, piece: Segment, address: String) {
        open.add(connection)
        try {
            read(connection, piece)
        } catch (e: IOException) {
            if (stopping) return
            failure = e
        } finally {
            plan.release(piece)
            open.remove(connection)
            connection.disconnect()
        }
        if (shares || !plan.isComplete) work(address)
    }

    /** Asks for a part well ahead of the first connection, and shares the file if that is answered. */
    private fun lookAhead(first: Segment, address: String) {
        var lead = plan.block
        repeat(LOOKS) {
            val start = plan.ahead(first, lead) ?: return
            val end = minOf(start + plan.block, first.end)
            val connection = try {
                ask(address, start, end) ?: return
            } catch (_: IOException) {
                sleep(RETRY_AFTER)
                return@repeat
            }
            try {
                val piece = plan.share(first, start)
                if (piece != null) {
                    shares = true
                    try {
                        read(connection, piece)
                    } finally {
                        plan.release(piece)
                    }
                }
            } finally {
                open.remove(connection)
                if (!shares) connection.disconnect()
            }
            if (shares) return work(address)
            lead *= 4
        }
    }

    /** Takes one piece after another until none is left. */
    private fun work(address: String) {
        var failures = 0
        while (!stopping) {
            val piece = plan.next() ?: return
            var connection: HttpURLConnection? = null
            try {
                connection = ask(address, piece.start, piece.end)
                if (connection == null) {
                    refused = true
                    if (failure == null) failure = IOException("The server refused to continue the download")
                    return
                }
                read(connection, piece)
                failures = 0
            } catch (e: IOException) {
                connection?.disconnect()
                if (stopping) return
                failure = e
                if (piece.position > piece.start) failures = 0
                if (++failures > WORKER_RETRIES) return
                sleep(RETRY_AFTER * failures)
            } finally {
                plan.release(piece)
                connection?.let(open::remove)
            }
        }
    }

    /** A response carrying exactly the bytes asked for, or null when the server won't send them. */
    private fun ask(address: String, start: Long, end: Long): HttpURLConnection? {
        val connection = request(address, start, end)
        open.add(connection)
        val range = ContentRange.of(connection)
        if (connection.responseCode == HttpURLConnection.HTTP_PARTIAL && range?.start == start && range.total == plan.total) return connection
        open.remove(connection)
        connection.disconnect()
        return null
    }

    private fun read(connection: HttpURLConnection, piece: Segment) {
        val input = connection.inputStream
        val buffer = ByteArray(HttpDownloader.BUFFER)
        while (!stopping) {
            val left = piece.end - piece.position
            // Another connection may have taken over the rest; what this one still has coming is dropped.
            if (left <= 0) {
                if (input.read() != -1) connection.disconnect() else input.close()
                return
            }
            val count = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (count < 0) throw IOException("The connection ended early")
            output.write(buffer, count, piece.position)
            piece.position += count
        }
    }

    private fun save() {
        val stored = plan.stored()
        output.sync()
        parts.save(Checkpoint(plan.total, validator, stored).encode())
    }

    private companion object {
        const val TICK = 200L
        const val SAVE_EVERY = 3_000L
        const val MEASURE = 1_000L

        /** More connections stay worth adding while each round makes the transfer this much faster. */
        const val WORTHWHILE = 1.1

        /** New connections take a moment to reach their speed, so one flat round isn't the end. */
        const val ROUNDS = 3
        const val LOOKS = 3
        const val RETRIES = 4
        const val WORKER_RETRIES = 3
        const val RETRY_AFTER = 1_000L
    }
}
