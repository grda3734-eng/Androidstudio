package com.codebloom.androidstudio.domain.dependency

/**
 * Maven-compliant version comparison.
 * alpha < beta < milestone < rc < snapshot < release < sp
 * ─── Fix #4 ───
 * false assumption
 * "shorter = smaller"
 * 1.0.0 vs 1.0.0-SNAPSHOT → 1.0.0 < 1.0.0-SNAPSHOT (
 * Maven
 *    1.0.0 > 1.0.0-SNAPSHOT
 *    1.0.0 > 1.0.0-alpha
 *    2.0.0 > 2.0.0-rc1
 * = "" "release" (rank 6)
 */
object MavenVersion {
    private val QUALIFIERS = mapOf(
        "alpha" to 1, "a" to 1,
        "beta" to 2, "b" to 2,
        "milestone" to 3, "m" to 3,
        "rc" to 4, "cr" to 4,
        "snapshot" to 5,
        "" to 6, "final" to 6, "ga" to 6, "release" to 6,
        "sp" to 7
    )

    fun compare(a: String, b: String): Int {
        if (a == b) return 0
        val ap = tokenize(a); val bp = tokenize(b)
        val max = maxOf(ap.size, bp.size)
        for (i in 0 until max) {
            val at = ap.getOrNull(i) ?: ""
            val bt = bp.getOrNull(i) ?: ""
            val c = compareToken(at, bt)
            if (c != 0) return c
        }
        return 0
    }

    private fun compareToken(a: String, b: String): Int {
        if (a == b) return 0
        val ai = a.toIntOrNull(); val bi = b.toIntOrNull()
        if (ai != null && bi != null) return ai.compareTo(bi)
        if (ai != null) return 1
        if (bi != null) return -1

        // FIX-BUG02: split "rc1" → ("rc", 1) so the qualifier rank is applied
        // correctly. Previously "rc1" fell through to the default rank 100 and
        // was considered HIGHER than "release" (rank 6), which broke
        // `1.0.0-rc1 > 1.0.0` and let pre-release builds win conflict
        // resolution against the final release.
        val (aQual, aNum) = splitQualifier(a)
        val (bQual, bNum) = splitQualifier(b)

        val ar = QUALIFIERS[aQual.lowercase()] ?: 100
        val br = QUALIFIERS[bQual.lowercase()] ?: 100
        if (ar != br) return ar.compareTo(br)
        // BUG-#7-FIX: "" / "final" / "ga" / "release" all have rank 6
        // and are semantically equivalent per Maven spec.
        if (ar == 6) return 0

        // Same qualifier rank — use numeric suffix as tie-breaker
        // (rc1 < rc2, beta1 < beta2, …).
        if (aNum != null && bNum != null) return aNum.compareTo(bNum)
        if (aNum != null) return 1
        if (bNum != null) return -1
        return 0
    }

    /**
     * FIX-BUG02: split "rc1" → ("rc", 1); "snapshot" → ("snapshot", null);
     * "SNAPSHOT" → ("SNAPSHOT", null). The caller lowercases the qualifier
     * before looking it up in QUALIFIERS, so casing is preserved here.
     */
    private fun splitQualifier(token: String): Pair<String, Int?> {
        val m = Regex("^([a-zA-Z]+)(\\d+)?$").matchEntire(token) ?: return token to null
        return m.groupValues[1] to m.groupValues[2].toIntOrNull()
    }

    private fun tokenize(v: String): List<String> {
        // FIX-24: strip build metadata (SemVer: everything after +)
        val noBuild = v.substringBefore('+')
        return noBuild.split('.', '-', '_').filter { it.isNotEmpty() }
    }

    fun isSnapshot(v: String): Boolean =
        v.endsWith("-SNAPSHOT", ignoreCase = true) ||
        v.contains("SNAPSHOT")
}
