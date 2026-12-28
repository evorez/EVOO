package `in`.evorez.browser.blocking

import android.content.Context
import androidx.core.content.edit
import java.io.File
import java.util.ArrayDeque

/**
 * Phase-1 diagnostic request log: records every filtering decision with its
 * reason, so field logs from real sites can rank what to fix next. Off
 * unless the user enables it in Settings > EVO Ad Blocker > Diagnostics.
 * Recording observes decisions only — it never changes one.
 *
 * Line format (tab-separated): epochMs, transport, decision, reason,
 * category, inferredTypes, party, topHost, url.
 */
object RequestDiagnostics {
    private const val PREFS = "diagnostics"
    private const val KEY_ENABLED = "request_log_enabled"
    private const val CAPACITY = 5_000

    @Volatile
    var enabled: Boolean = false
        private set

    private val lock = Any()
    private val lines = ArrayDeque<String>(CAPACITY)

    fun init(context: Context) {
        enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)
    }

    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_ENABLED, on)
        }
    }

    fun record(
        transport: String,
        decision: String,
        reason: String,
        category: String?,
        types: Int,
        thirdParty: Boolean,
        topHost: String?,
        url: String,
    ) {
        val line = buildString {
            append(System.currentTimeMillis())
            append('\t').append(transport)
            append('\t').append(decision)
            append('\t').append(reason)
            append('\t').append(category ?: "-")
            append('\t').append(types)
            append('\t').append(if (thirdParty) "3p" else "1p")
            append('\t').append(topHost ?: "-")
            append('\t').append(url)
        }
        synchronized(lock) {
            if (lines.size >= CAPACITY) lines.removeFirst()
            lines.addLast(line)
        }
    }

    fun count(): Int = synchronized(lock) { lines.size }

    fun clear() = synchronized(lock) { lines.clear() }

    /** Writes the buffered log under cache/shared (the FileProvider share root). */
    fun exportFile(context: Context): File {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "evo-request-log.txt")
        val header = "# evo-request-log v1\n" +
            "# columns: epochMs\\ttransport\\tdecision\\treason\\tcategory\\tinferredTypes\\tparty\\ttopHost\\turl\n" +
            "# reasons: MATCHED (blocked) | MAIN_FRAME SITE_ALLOWED TOGGLE_OFF NO_MATCH POPUP_MATCHED\n"
        val body = synchronized(lock) { lines.joinToString("\n") }
        file.writeText(header + body + if (body.isEmpty()) "" else "\n")
        return file
    }
}
