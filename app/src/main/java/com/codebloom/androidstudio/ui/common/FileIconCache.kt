package com.codebloom.androidstudio.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import java.util.concurrent.ConcurrentHashMap

/**
 * FileIconCache — memoizes FileIconResolver lookups by filename.
 *
 * FIX-ICON-CACHE: FileTree re-invokes iconFor()/colorFor() for every
 * visible row on every recompose. Each call does ~15 string.contains
 * checks on a lowercased filename. For a 200-file tree at 60fps that
 * is ~24 000 calls/sec.
 *
 * This cache computes once per unique lowercase filename.
 * Bounded to 256 entries (real-world trees use <100 unique names).
 */
object FileIconCache {

    private const val MAX_ENTRIES = 256

    data class IconSpec(val icon: ImageVector, val tint: Color)

    private val cache = ConcurrentHashMap<String, IconSpec>()

    fun get(fileName: String): IconSpec {
        val key = fileName.lowercase()
        cache[key]?.let { return it }
        val spec = IconSpec(
            icon = FileIconResolver.iconFor(fileName),
            tint = FileIconResolver.colorFor(fileName)
        )
        // FIX-BUG22: corrected comment — this is bulk eviction, NOT LRU.
        // When the cache fills, we drop the first half of iteration order
        // (arbitrary for ConcurrentHashMap) to make room. Simple and effective
        // for the typical workload where the same ~30-100 icons dominate.
        if (cache.size >= MAX_ENTRIES) {
            cache.keys.take(cache.size / 2).forEach { cache.remove(it) }
        }
        cache[key] = spec
        return spec
    }
}
