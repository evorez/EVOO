package `in`.evorez.browser.privacy

import `in`.evorez.browser.model.asciiHost
import `in`.evorez.browser.model.isIpAddress

/** Registrable-domain ("eTLD+1") lookup following the publicsuffix.org algorithm. */
class PublicSuffixList private constructor(
    private val exact: Set<String>,
    private val wildcards: Set<String>,
    private val exceptions: Set<String>,
) {
    /** Number of labels in the public suffix of [host]. */
    private fun suffixLabelCount(labels: List<String>): Int {
        for (i in labels.indices) {
            val candidate = labels.subList(i, labels.size).joinToString(".")
            if (candidate in exceptions) return labels.size - i - 1
            if (candidate in exact) return labels.size - i
            val parent = labels.subList(i + 1, labels.size).joinToString(".")
            if (parent.isNotEmpty() && parent in wildcards) return labels.size - i
        }
        return 1
    }

    /**
     * The registrable domain of [host], e.g. `news.bbc.co.uk` → `bbc.co.uk`.
     * IP addresses and hosts that are themselves public suffixes are returned unchanged.
     */
    fun registrableDomain(host: String): String {
        if (isIpAddress(host)) return host
        val labels = asciiHost(host.trimEnd('.')).split('.')
        val suffix = suffixLabelCount(labels)
        if (labels.size <= suffix) return labels.joinToString(".")
        return labels.subList(labels.size - suffix - 1, labels.size).joinToString(".")
    }

    /** The public suffix part of [host]. */
    fun publicSuffix(host: String): String {
        val labels = asciiHost(host.trimEnd('.')).split('.')
        return labels.takeLast(suffixLabelCount(labels)).joinToString(".")
    }

    /** Whether [host] ends in a suffix that is actually listed (used by the address bar). */
    fun hasKnownSuffix(host: String): Boolean {
        val labels = asciiHost(host.trimEnd('.')).split('.')
        return labels.indices.any { i ->
            val candidate = labels.subList(i, labels.size).joinToString(".")
            candidate in exact || candidate in wildcards || candidate in exceptions
        }
    }

    fun isThirdParty(requestHost: String, pageHost: String): Boolean {
        if (requestHost == pageHost) return false
        return registrableDomain(requestHost) != registrableDomain(pageHost)
    }

    companion object {
        private const val RESOURCE = "evo_public_suffix_list.dat"

        fun parse(lines: Sequence<String>): PublicSuffixList {
            val exact = HashSet<String>()
            val wildcards = HashSet<String>()
            val exceptions = HashSet<String>()
            for (raw in lines) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("//")) continue
                val rule = line.substringBefore(' ').substringBefore('\t')
                when {
                    rule.startsWith("!") -> exceptions.add(asciiHost(rule.substring(1)))
                    rule.startsWith("*.") -> wildcards.add(asciiHost(rule.substring(2)))
                    else -> exact.add(asciiHost(rule))
                }
            }
            return PublicSuffixList(exact, wildcards, exceptions)
        }

        /** The bundled list, parsed once on first use. */
        val bundled: PublicSuffixList by lazy {
            val stream = PublicSuffixList::class.java.classLoader!!.getResourceAsStream(RESOURCE)
                ?: error("Missing bundled public suffix list")
            stream.bufferedReader().useLines { parse(it) }
        }
    }
}
