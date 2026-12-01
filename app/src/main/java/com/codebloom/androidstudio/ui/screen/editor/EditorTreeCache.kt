package com.codebloom.androidstudio.ui.screen.editor

import com.codebloom.androidstudio.domain.model.FileNode
import java.util.concurrent.ConcurrentHashMap

/**
 * TTL = 15s)
 * EditorViewModel.kt
 * ConcurrentHashMap thread-safe
 */
internal object TreeCache {
    private const val TTL_MS = 15_000L

    private data class Entry(val nodes: List<FileNode>, val timestamp: Long)

    private val map = ConcurrentHashMap<String, Entry>()

    fun get(path: String): List<FileNode>? {
        val e = map[path] ?: return null
        if (System.currentTimeMillis() - e.timestamp > TTL_MS) {
            map.remove(path)
            return null
        }
        return e.nodes
    }

    // FIX29: cap cache size to prevent unbounded growth
    private const val MAX_ENTRIES = 32

    fun put(path: String, nodes: List<FileNode>) {
        // evict oldest if at capacity
        if (map.size >= MAX_ENTRIES && !map.containsKey(path)) {
            val oldest = map.entries.minByOrNull { it.value.timestamp }?.key
            if (oldest != null) map.remove(oldest)
        }
        map[path] = Entry(nodes, System.currentTimeMillis())
    }

    fun invalidate(path: String) {
        if (path.isNotBlank()) {
            map.remove(path)
        }
    }
}
