package com.codebloom.androidstudio.domain.dependency

/**
 * Version Range Resolver — Maven-compliant
 * 1.+, [1.0,2.0), (,2.0], [1.0], LATEST, RELEASE
 */
object VersionRangeResolver {
    private val RANGE_REGEX = Regex("""^([\[\(])\s*([^,\]]*)\s*,\s*([^\]\)]*)\s*([\]\)])$""")
    private val EXACT_REGEX = Regex("""^\[([^\],]+)\]$""")

    fun isDynamic(version: String): Boolean =
        version.contains('+') || version.startsWith('[') || version.startsWith('(') ||
        version == "LATEST" || version == "RELEASE"

    fun resolve(
        range: String,
        available: List<String>,
        latest: String? = null,
        release: String? = null
    ): String? {
        if (available.isEmpty() && latest == null && release == null) return null
        return when {
            range == "LATEST" -> latest ?: available.maxWithOrNull(::compare)
            range == "RELEASE" -> release ?: latest ?: available.maxWithOrNull(::compare)
            range.endsWith('+') && !range.startsWith('[') && !range.startsWith('(') -> {
                val prefix = range.removeSuffix("+")
                available.filter { it.startsWith(prefix) }.maxWithOrNull(::compare)
            }
            range.startsWith('[') || range.startsWith('(') -> resolveRange(range, available)
            else -> range
        }
    }

    private fun resolveRange(range: String, available: List<String>): String? {
        EXACT_REGEX.find(range)?.let { m ->
            val target = m.groupValues[1].trim()
            return available.firstOrNull { it == target }
        }
        val m = RANGE_REGEX.find(range) ?: return null
        val (lowBr, low, high, highBr) = m.destructured
        val candidates = available.filter { v ->
            val geLow = when {
                low.isBlank() -> true
                lowBr == "[" -> compare(v, low.trim()) >= 0
                else -> compare(v, low.trim()) > 0
            }
            val leHigh = when {
                high.isBlank() -> true
                highBr == "]" -> compare(v, high.trim()) <= 0
                else -> compare(v, high.trim()) < 0
            }
            geLow && leHigh
        }
        return candidates.maxWithOrNull(::compare)
    }

    fun compare(a: String, b: String): Int = MavenVersion.compare(a, b)
}

/**
 * RichVersionConstraint — strictly / prefer / reject / requires
 * module files (Gradle Metadata)
 */
object RichVersionConstraint {

    data class Constraint(
        val requires: String? = null,
        val strictly: String? = null,
        val prefer: String? = null,
        val reject: List<String> = emptyList()
    )

    /**
     *   1) strictly wins (deterministic)
     * 2) reject
     * 3) prefer available
     *   4) requires range
     * 5) available
     */
    fun selectVersion(
        c: Constraint,
        available: List<String>,
        latest: String? = null,
        release: String? = null
    ): String? {
        if (!c.strictly.isNullOrBlank()) return c.strictly
        val pool = if (c.reject.isEmpty()) available
                   else available.filter { it !in c.reject }
        if (pool.isEmpty()) return null

        if (!c.prefer.isNullOrBlank() && c.prefer in pool) return c.prefer

        if (!c.requires.isNullOrBlank()) {
            VersionRangeResolver.resolve(c.requires, pool, latest, release)?.let { return it }
        }

        // FIX-BUG11: removed `if (!c.prefer.isNullOrBlank()) return c.prefer`.
        // prefer MUST only be returned when it exists in the pool — otherwise
        // a version that is not available in any repository would be chosen
        // and the download would fail. `prefer` is a soft hint, not a force.
        return pool.maxWithOrNull(VersionRangeResolver::compare)
    }
}
