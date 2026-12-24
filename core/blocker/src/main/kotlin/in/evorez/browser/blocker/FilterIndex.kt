package `in`.evorez.browser.blocker

import `in`.evorez.browser.model.hostMatches

/** A lower-cased request prepared once for matching. */
internal class PreparedRequest(
    val url: String,
    val originalUrl: String,
    val host: String,
    val hostStart: Int,
    val pageHost: String?,
    val types: Int,
    val thirdParty: Boolean,
) {
    val tokens: List<String> by lazy { tokenize(url) }
}

internal fun isTokenChar(c: Char) = c in 'a'..'z' || c in '0'..'9' || c == '%'

internal fun tokenize(text: String): List<String> {
    val tokens = ArrayList<String>(16)
    var start = -1
    for (i in 0..text.length) {
        val inToken = i < text.length && isTokenChar(text[i])
        if (inToken && start < 0) start = i
        if (!inToken && start >= 0) {
            if (i - start >= 2) tokens.add(text.substring(start, i))
            start = -1
        }
    }
    return tokens
}

internal object PatternMatcher {
    private fun isSeparator(c: Char) = !(c.isLetterOrDigit() || c == '_' || c == '-' || c == '.' || c == '%')

    /** Matches [segment] at [position]; returns the end offset or -1. `^` matches a separator or the end. */
    private fun matchAt(url: String, position: Int, segment: String): Int {
        var i = position
        for (k in segment.indices) {
            val c = segment[k]
            if (c == '^') {
                if (i >= url.length) continue
                if (!isSeparator(url[i])) return -1
                i++
            } else {
                if (i >= url.length || url[i] != c) return -1
                i++
            }
        }
        return i
    }

    private fun find(url: String, from: Int, segment: String): Int {
        var position = from
        while (position <= url.length) {
            val end = matchAt(url, position, segment)
            if (end >= 0) return end
            position++
        }
        return -1
    }

    fun matches(url: String, hostStart: Int, hostLength: Int, filter: NetworkFilter): Boolean {
        val segments = filter.segments
        if (segments.isEmpty()) return true
        var position = 0
        val last = segments.lastIndex
        for (index in segments.indices) {
            val segment = segments[index]
            val mustEnd = index == last && filter.anchors and ANCHOR_END != 0
            val end: Int = when {
                index == 0 && filter.anchors and ANCHOR_START != 0 -> matchAt(url, 0, segment)
                index == 0 && filter.anchors and ANCHOR_HOST != 0 -> {
                    var found = -1
                    var p = hostStart
                    while (p < hostStart + hostLength) {
                        if (p == hostStart || url[p - 1] == '.') {
                            val e = matchAt(url, p, segment)
                            if (e >= 0 && (!mustEnd || e == url.length)) {
                                found = e
                                break
                            }
                        }
                        p++
                    }
                    found
                }
                mustEnd -> {
                    var found = -1
                    var p = url.length
                    while (p >= position) {
                        if (matchAt(url, p, segment) == url.length) {
                            found = url.length
                            break
                        }
                        p--
                    }
                    found
                }
                else -> find(url, position, segment)
            }
            if (end < 0 || (mustEnd && end != url.length)) return false
            position = end
        }
        return true
    }
}

/**
 * Host names and their categories, by 64-bit hash. The published lists name a couple of hundred
 * thousand, which as strings in a map would take tens of megabytes. Two of them sharing a hash
 * is about as likely as a hardware fault.
 */
internal class HostTable {
    private var keys = LongArray(1024)
    private var categories = ByteArray(1024)
    var size = 0
        private set

    /** False when the host was there already; the first list to name one decides its category. */
    fun add(host: String, category: BlockCategory): Boolean {
        if (size * 2 >= keys.size) grow()
        return insert(hash(host), (category.ordinal + 1).toByte())
    }

    operator fun get(host: String): BlockCategory? {
        val key = hash(host)
        var slot = slotFor(key, keys.size)
        while (categories[slot] != EMPTY) {
            if (keys[slot] == key) return BlockCategory.entries[categories[slot] - 1]
            slot = (slot + 1) and (keys.size - 1)
        }
        return null
    }

    private fun insert(key: Long, category: Byte): Boolean {
        var slot = slotFor(key, keys.size)
        while (categories[slot] != EMPTY) {
            if (keys[slot] == key) return false
            slot = (slot + 1) and (keys.size - 1)
        }
        keys[slot] = key
        categories[slot] = category
        size++
        return true
    }

    private fun grow() {
        val oldKeys = keys
        val oldCategories = categories
        keys = LongArray(oldKeys.size * 2)
        categories = ByteArray(oldKeys.size * 2)
        size = 0
        for (i in oldKeys.indices) if (oldCategories[i] != EMPTY) insert(oldKeys[i], oldCategories[i])
    }

    private fun slotFor(key: Long, capacity: Int) = (key xor (key ushr 32)).toInt() and (capacity - 1)

    /** FNV-1a. */
    private fun hash(host: String): Long {
        var hash = -0x340d631b7bdddcdbL
        for (c in host) hash = (hash xor c.code.toLong()) * 0x100000001b3L
        return hash
    }

    private companion object {
        const val EMPTY: Byte = 0
    }
}

/**
 * Filters grouped so that only plausible candidates are tested for a request:
 * pure host rules by domain suffix, the rest by a token that must appear in the URL.
 */
internal class FilterIndex {
    private val hosts = HostTable()
    private val hostFilters = HashMap<String, MutableList<NetworkFilter>>()
    private val tokenFilters = HashMap<String, MutableList<NetworkFilter>>()
    private val untokenized = ArrayList<NetworkFilter>()
    var size = 0
        private set

    fun addHost(host: String, category: BlockCategory) {
        if (hosts.add(host, category)) size++
    }

    fun add(filter: NetworkFilter) {
        size++
        val host = hostKey(filter)
        if (host != null) {
            hostFilters.getOrPut(host) { ArrayList(1) }.add(filter)
            return
        }
        val token = bestToken(filter)
        if (token != null) tokenFilters.getOrPut(token) { ArrayList(1) }.add(filter) else untokenized.add(filter)
    }

    /** Host of a `||host^` filter that only has type/party/domain options. */
    private fun hostKey(filter: NetworkFilter): String? {
        if (filter.anchors != ANCHOR_HOST || filter.segments.size != 1 || filter.matchCase) return null
        val segment = filter.segments[0]
        if (!segment.endsWith("^")) return null
        val host = segment.dropLast(1)
        return host.takeIf { '.' in host && host.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' || it == '_' } }
    }

    private fun bestToken(filter: NetworkFilter): String? {
        if (filter.regex != null) return null
        var best: String? = null
        var bestScore = Int.MIN_VALUE
        filter.segments.forEachIndexed { segmentIndex, raw ->
            val segment = if (filter.matchCase) raw.lowercase() else raw
            var start = -1
            for (i in 0..segment.length) {
                val inToken = i < segment.length && isTokenChar(segment[i])
                if (inToken && start < 0) start = i
                if (!inToken && start >= 0) {
                    // A token is only reliable if the URL cannot extend it on either side.
                    val leftBounded = start > 0 ||
                        (segmentIndex == 0 && filter.anchors and (ANCHOR_START or ANCHOR_HOST) != 0)
                    val rightBounded = i < segment.length ||
                        (segmentIndex == filter.segments.lastIndex && filter.anchors and ANCHOR_END != 0)
                    if (leftBounded && rightBounded && i - start >= 2) {
                        val token = segment.substring(start, i)
                        val score = token.length - (if (token in COMMON) 100 else 0) - (tokenFilters[token]?.size ?: 0) / 8
                        if (score > bestScore) {
                            best = token
                            bestScore = score
                        }
                    }
                    start = -1
                }
            }
        }
        return best
    }

    /** Returns the first matching category, or the matching filter for option checks. */
    fun match(request: PreparedRequest, accepts: (NetworkFilter) -> Boolean): Match? {
        var suffix = request.host
        var found: Match? = null
        while (suffix.isNotEmpty()) {
            // Plain host rules never block the page the user navigated to, nor its own files:
            // host lists name whole sites, and one opened on purpose has to work.
            if (request.types and (ResourceTypes.DEFAULT or ResourceTypes.POPUP) != 0) {
                val category = hosts[suffix]
                if (category != null && request.pageHost?.let { page -> hostMatches(page, suffix) } != true) found = Match(category, false)
            }
            hostFilters[suffix]?.firstNotNullOfOrNull { test(it, request, accepts) }?.let {
                if (it.important) return it
                found = it
            }
            val dot = suffix.indexOf('.')
            if (dot < 0) break
            suffix = suffix.substring(dot + 1)
        }
        // Of several, the broadest: lists of single hosts don't sort adverts from trackers as well
        // as the rules for a whole network do.
        found?.let { return it }
        for (token in request.tokens) {
            val bucket = tokenFilters[token] ?: continue
            for (filter in bucket) test(filter, request, accepts)?.let { return it }
        }
        for (filter in untokenized) test(filter, request, accepts)?.let { return it }
        return null
    }

    private fun test(filter: NetworkFilter, request: PreparedRequest, accepts: (NetworkFilter) -> Boolean): Match? {
        if (filter.types and request.types == 0) return null
        if (filter.party == PARTY_THIRD && !request.thirdParty) return null
        if (filter.party == PARTY_FIRST && request.thirdParty) return null
        if (!accepts(filter)) return null
        val matched = filter.regex?.containsMatchIn(request.originalUrl)
            ?: PatternMatcher.matches(if (filter.matchCase) request.originalUrl else request.url, request.hostStart, request.host.length, filter)
        return if (matched) Match(filter.category, filter.important) else null
    }

    internal data class Match(val category: BlockCategory, val important: Boolean)

    private companion object {
        val COMMON = setOf("http", "https", "www", "com", "net", "org", "js", "css", "png", "jpg", "gif", "html", "php", "cdn", "static")
    }
}
