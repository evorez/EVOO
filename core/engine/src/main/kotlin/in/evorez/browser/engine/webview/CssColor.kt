package `in`.evorez.browser.engine.webview

/** Parses the CSS colour forms returned by theme-color and computed styles. */
object CssColor {
    private val RGB = Regex("""rgba?\(\s*(\d+)[,\s]+(\d+)[,\s]+(\d+)(?:\s*[,/]\s*([\d.]+%?))?\s*\)""")
    private val named = mapOf("white" to 0xFFFFFFFF.toInt(), "black" to 0xFF000000.toInt())

    fun parse(value: String?): Int? {
        val v = value?.trim()?.lowercase()?.removeSurrounding("\"") ?: return null
        named[v]?.let { return it }
        if (v.startsWith("#")) {
            val hex = v.substring(1)
            val full = when (hex.length) {
                3 -> hex.map { "$it$it" }.joinToString("")
                6, 8 -> hex
                else -> return null
            }
            val rgb = full.take(6).toLongOrNull(16) ?: return null
            return (0xFF000000 or rgb).toInt()
        }
        val m = RGB.matchEntire(v) ?: return null
        val (r, g, b) = (1..3).map { m.groupValues[it].toInt().coerceIn(0, 255) }
        val alpha = m.groupValues[4]
        if (alpha.isNotEmpty()) {
            val a = if (alpha.endsWith("%")) alpha.dropLast(1).toFloat() / 100 else alpha.toFloat()
            if (a < 0.5f) return null
        }
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
