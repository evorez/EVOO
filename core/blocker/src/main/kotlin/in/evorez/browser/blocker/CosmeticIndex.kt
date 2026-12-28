package `in`.evorez.browser.blocker

import `in`.evorez.browser.model.hostMatches

/** Element-hiding rules split into a global stylesheet and per-host additions. */
class CosmeticIndex internal constructor(
    private val generic: List<String>,
    private val specific: Map<String, List<String>>,
    private val exceptions: Map<String, Set<String>>,
    /** Generic rules with `~domain` exclusions, applied per page. */
    private val conditional: List<Pair<String, List<String>>>,
    private val entityMatch: (String, String) -> Boolean,
) {
    val genericCount: Int get() = generic.size

    /** Unique cosmetic rules actually enforced (hide + exception selectors). */
    val size: Int get() = generic.size +
        specific.values.sumOf { it.toSet().size } +
        conditional.size +
        exceptions.values.sumOf { it.size }

    /** One rule per selector, so a selector the engine cannot parse only drops itself. */
    val genericStylesheet: String by lazy {
        buildString { generic.forEach { append(it).append("{display:none!important}\n") } }
    }

    private fun matchesDomain(host: String, domain: String): Boolean =
        if (domain.endsWith(".*")) entityMatch(host, domain) else hostMatches(host, domain)

    private fun <T> forHost(host: String, map: Map<String, T>): List<T> {
        val result = ArrayList<T>()
        var suffix = host
        while (suffix.isNotEmpty()) {
            map[suffix]?.let(result::add)
            val dot = suffix.indexOf('.')
            if (dot < 0) break
            suffix = suffix.substring(dot + 1)
        }
        map.entries.filter { it.key.endsWith(".*") && entityMatch(host, it.key) }.forEach { result.add(it.value) }
        return result
    }

    /** Selectors that exception rules re-enable on [host]. */
    fun exceptionsFor(host: String): Set<String> = forHost(host, exceptions).flatten().toSet()

    /** Selectors to add for [host] on top of the generic stylesheet. */
    fun selectorsFor(host: String): List<String> {
        val excluded = exceptionsFor(host)
        val result = LinkedHashSet<String>()
        forHost(host, specific).forEach { result.addAll(it) }
        conditional.forEach { (selector, hosts) -> if (hosts.none { matchesDomain(host, it) }) result.add(selector) }
        return result.filterNot { it in excluded }
    }

    /** Generic selectors that must be re-shown on [host] because of `#@#` exceptions. */
    fun genericExceptionsFor(host: String): List<String> {
        val excluded = exceptionsFor(host)
        return if (excluded.isEmpty()) emptyList() else generic.filter { it in excluded }
    }

    /** Domains that have any exception, so the injected script can skip the generic sheet lookup elsewhere. */
    val exceptionDomains: Set<String> get() = exceptions.keys

    internal companion object {
        fun build(rules: List<CosmeticRule>, entityMatch: (String, String) -> Boolean): CosmeticIndex {
            val generic = LinkedHashSet<String>()
            val specific = HashMap<String, MutableList<String>>()
            val exceptions = HashMap<String, MutableSet<String>>()
            val globalExceptions = HashSet<String>()
            val conditional = ArrayList<Pair<String, List<String>>>()
            for (rule in rules) {
                if (rule.exception) {
                    if (rule.domains.isEmpty()) globalExceptions.add(rule.selector)
                    else rule.domains.forEach { exceptions.getOrPut(it) { HashSet() }.add(rule.selector) }
                    continue
                }
                when {
                    rule.domains.isNotEmpty() -> {
                        rule.domains.forEach { specific.getOrPut(it) { ArrayList() }.add(rule.selector) }
                        rule.excludedDomains.forEach { exceptions.getOrPut(it) { HashSet() }.add(rule.selector) }
                    }
                    rule.excludedDomains.isNotEmpty() -> conditional.add(rule.selector to rule.excludedDomains)
                    else -> generic.add(rule.selector)
                }
            }
            generic.removeAll(globalExceptions)
            specific.values.forEach { it.removeAll(globalExceptions) }
            return CosmeticIndex(
                generic.toList(), specific, exceptions,
                conditional.filterNot { it.first in globalExceptions }, entityMatch,
            )
        }
    }
}
