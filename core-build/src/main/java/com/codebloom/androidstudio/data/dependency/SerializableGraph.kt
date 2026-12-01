package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.dependency.ArtifactType
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import com.codebloom.androidstudio.domain.dependency.Scope
import com.codebloom.androidstudio.domain.dependency.VersionConflict
import org.json.JSONArray
import org.json.JSONObject

object SerializableGraph {
    private const val FORMAT_VERSION = 1

    fun toJson(graph: GraphResolver.Graph): String {
        val root = JSONObject()
        root.put("version", FORMAT_VERSION)
        val nodes = JSONArray()
        graph.nodes.forEach { n ->
            nodes.put(JSONObject().apply {
                put("request", serializeRequest(n.request))
                put("packaging", n.packaging.name)
                put("depth", n.depth)
                val rb = JSONArray(); n.requestedBy.forEach { rb.put(it) }
                put("requestedBy", rb)
                val dd = JSONArray(); n.directDeps.forEach { dd.put(serializeRequest(it)) }
                put("directDeps", dd)
            })
        }
        root.put("nodes", nodes)
        val conflicts = JSONArray()
        graph.conflicts.forEach { c -> conflicts.put(JSONObject().apply {
            put("artifactKey", c.artifactKey)
            put("requestedVersion", c.requestedVersion)
            put("selectedVersion", c.selectedVersion)
            put("winnerReason", c.winnerReason)
        }) }
        root.put("conflicts", conflicts)
        val warnings = JSONArray(); graph.warnings.forEach { warnings.put(it) }
        root.put("warnings", warnings)
        val dyn = JSONObject(); graph.dynamicResolutions.forEach { (k,v) -> dyn.put(k,v) }
        root.put("dynamicResolutions", dyn)
        return root.toString(2)
    }

    fun fromJson(json: String): GraphResolver.Graph? = try {
        val root = JSONObject(json)
        val v = root.optInt("version", 0)
        if (v != FORMAT_VERSION) {
            FileLogger.log("SerializableGraph: unsupported version $v"); null
        } else {
            val nodes = mutableListOf<GraphResolver.GraphNode>()
            root.optJSONArray("nodes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val n = arr.getJSONObject(i)
                    val req = deserializeRequest(n.getJSONObject("request"))
                    val pkg = try { ArtifactType.valueOf(n.optString("packaging","JAR")) }
                              catch (_: Exception) { ArtifactType.JAR }
                    val rb = mutableListOf<String>()
                    n.optJSONArray("requestedBy")?.let { a ->
                        for (j in 0 until a.length()) rb.add(a.optString(j))
                    }
                    val dd = mutableListOf<DependencyRequest>()
                    n.optJSONArray("directDeps")?.let { a ->
                        for (j in 0 until a.length()) dd.add(deserializeRequest(a.getJSONObject(j)))
                    }
                    nodes.add(GraphResolver.GraphNode(req, pkg, n.optInt("depth",0), rb, dd))
                }
            }
            val conflicts = mutableListOf<VersionConflict>()
            root.optJSONArray("conflicts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val c = arr.getJSONObject(i)
                    conflicts.add(VersionConflict(
                        c.optString("artifactKey"),
                        c.optString("requestedVersion"),
                        c.optString("selectedVersion"),
                        c.optString("winnerReason","highest-wins")))
                }
            }
            val warnings = mutableListOf<String>()
            root.optJSONArray("warnings")?.let { a ->
                for (i in 0 until a.length()) warnings.add(a.optString(i))
            }
            val dyn = mutableMapOf<String, String>()
            root.optJSONObject("dynamicResolutions")?.let { o ->
                o.keys().forEach { k -> dyn[k] = o.optString(k) }
            }
            GraphResolver.Graph(nodes, conflicts, warnings, dyn)
        }
    } catch (e: Exception) {
        FileLogger.logError("SerializableGraph.fromJson", e); null
    }

    private fun serializeRequest(r: DependencyRequest): JSONObject = JSONObject().apply {
        put("groupId", r.groupId); put("artifactId", r.artifactId); put("version", r.version)
        put("classifier", r.classifier ?: ""); put("type", r.type ?: "")
        put("scope", r.scope.name); put("optional", r.optional)
        val ex = JSONArray()
        r.exclusions.forEach { (g,a) -> ex.put(JSONArray().apply { put(g); put(a) }) }
        put("exclusions", ex)
        put("strictly", r.strictly ?: ""); put("prefer", r.prefer ?: "")
        val rej = JSONArray(); r.reject.forEach { rej.put(it) }; put("reject", rej)
    }

    private fun deserializeRequest(o: JSONObject): DependencyRequest {
        val ex = mutableListOf<Pair<String,String>>()
        o.optJSONArray("exclusions")?.let { a ->
            for (i in 0 until a.length()) {
                val pr = a.optJSONArray(i) ?: continue
                ex.add(pr.optString(0) to pr.optString(1))
            }
        }
        val rej = mutableListOf<String>()
        o.optJSONArray("reject")?.let { a -> for (i in 0 until a.length()) rej.add(a.optString(i)) }
        return DependencyRequest(
            groupId = o.optString("groupId"),
            artifactId = o.optString("artifactId"),
            version = o.optString("version"),
            classifier = o.optString("classifier").takeIf { it.isNotBlank() },
            type = o.optString("type").takeIf { it.isNotBlank() },
            scope = try { Scope.valueOf(o.optString("scope","COMPILE")) }
                    catch (_: Exception) { Scope.COMPILE },
            optional = o.optBoolean("optional"),
            exclusions = ex,
            strictly = o.optString("strictly").takeIf { it.isNotBlank() },
            prefer = o.optString("prefer").takeIf { it.isNotBlank() },
            reject = rej)
    }
}
