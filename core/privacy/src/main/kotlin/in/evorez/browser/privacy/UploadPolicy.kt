package `in`.evorez.browser.privacy

/**
 * What a file picker may hand to a web page. Any app can answer the picker, and
 * a `file:` result is read with EVO's own permissions, so one pointing into
 * EVO's private storage would upload its history or settings.
 */
object UploadPolicy {
    /** [path] is the canonical path of a `file:` result; [privateDirs] are EVO's, canonical too. */
    fun allows(scheme: String?, path: String?, privateDirs: List<String>): Boolean = when (scheme?.lowercase()) {
        "content" -> true
        "file" -> path != null && privateDirs.none { path == it || path.startsWith("$it/") }
        else -> false
    }
}
