package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.build.cache.BuildCacheStore
import java.io.File

class GraphCacheStore : BuildCacheStore<GraphResolver.Graph> {
    override val id: String = "graph"
    override val schema: String = GraphCacheKey.SCHEMA

    override fun serialize(value: GraphResolver.Graph, outputDir: File): File {
        val file = File(outputDir, "graph.json")
        file.writeText(SerializableGraph.toJson(value))
        return file
    }

    override fun deserialize(outputDir: File): GraphResolver.Graph? {
        val file = File(outputDir, "graph.json")
        if (!file.exists()) return null
        return try { SerializableGraph.fromJson(file.readText()) }
        catch (e: Exception) {
            FileLogger.logError("GraphCacheStore.deserialize", e); null
        }
    }

    override fun validate(outputDir: File): Boolean {
        if (!outputDir.exists() || !outputDir.isDirectory) return false
        val schemaFile = File(outputDir, ".schema")
        if (!schemaFile.exists()) return false
        val stored = try { schemaFile.readText().trim() }
                    catch (_: Exception) { return false }
        if (stored != schema) return false
        if (!File(outputDir, ".complete").exists()) return false
        val g = File(outputDir, "graph.json")
        if (!g.exists() || g.length() == 0L) return false
        return true
    }
}
