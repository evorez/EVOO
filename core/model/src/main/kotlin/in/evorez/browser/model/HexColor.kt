package `in`.evorez.browser.model

/** Colours the way people write them: "#2560D8", "2560d8" or "#26d". */
object HexColor {
    /** An opaque ARGB value, or null when [text] isn't a colour. */
    fun parse(text: String): Long? {
        val digits = text.trim().removePrefix("#")
        val full = when (digits.length) {
            3 -> digits.map { "$it$it" }.joinToString("")
            6 -> digits
            else -> return null
        }
        if (full.any { it !in '0'..'9' && it.lowercaseChar() !in 'a'..'f' }) return null
        return 0xFF000000L or full.toLong(16)
    }

    fun format(argb: Long): String = "#%06X".format(argb and 0xFFFFFF)
}
