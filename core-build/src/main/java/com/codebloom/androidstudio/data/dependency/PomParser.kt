package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.dependency.ArtifactType
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import com.codebloom.androidstudio.domain.dependency.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

class PomParser(
    private val cache: DependencyCache,
    private val fetcher: HttpFetcher,
    private val repositories: RepositoryManager,
    private val moduleParser: GradleModuleParser = GradleModuleParser()
) {
    // FIX-FEATURE10-VARIANT-AWARE: project minSdk used for variant selection.
    // Set by BuildService before running the pipeline.
    @Volatile
    var targetMinSdk: Int = 24
    data class ParsedPom(
        val request: DependencyRequest,
        val packaging: ArtifactType,
        val dependencies: List<DependencyRequest>,
        val dependencyManagement: List<DependencyRequest>,
        val properties: Map<String, String>,
        val parent: DependencyRequest? = null,
        val pomFile: File? = null,
        val moduleFile: File? = null,
        val fromModule: Boolean = false,
        val constraints: List<DependencyRequest> = emptyList()
    )

    suspend fun resolvePom(req: DependencyRequest): ParsedPom? = withContext(Dispatchers.IO) {
        // ⭐ module variant-aware)
        val moduleResult = tryFetchModule(req)
        if (moduleResult != null) return@withContext moduleResult

        val chain = mutableListOf<ParsedPom>()
        var current: DependencyRequest? = req
        val visited = mutableSetOf<String>()
        while (current != null && current.classifierKey !in visited) {
            visited.add(current.classifierKey)
            val parsed = fetchAndParseRaw(current) ?: break
            chain.add(parsed)
            current = parsed.parent
        }
        if (chain.isEmpty()) return@withContext null

        val mergedProps = mutableMapOf<String, String>()
        for (p in chain.reversed()) p.properties.forEach { (k, v) ->
            mergedProps[k] = substitute(v, mergedProps)
        }

        val allMgmt = mutableListOf<DependencyRequest>()
        val boms = mutableListOf<DependencyRequest>()
        // FIX-BUG01: use ONLY the packaging of the requested artifact (chain[0]).
        // Parent POMs use packaging=pom for BOM/aggregator declarations — that
        // value must NOT overwrite the actual artifact's packaging. Otherwise
        // GraphResolver sees packaging=POM for AARs, ArtifactDownloader picks
        // .jar instead of .aar, and the whole dependency download fails.
        val packaging: ArtifactType = chain.firstOrNull()?.packaging
            ?.takeIf { it != ArtifactType.UNKNOWN }
            ?: ArtifactType.JAR
        for (p in chain) {
            p.dependencyManagement.forEach { dm ->
                if (dm.scope == Scope.POM_IMPORT) boms.add(dm) else allMgmt.add(dm)
            }
        }

        val importedMgmt = mutableListOf<DependencyRequest>()
        for (bom in boms) {
            try {
                importedMgmt.addAll(processBomSafely(bom, mergedProps, mutableSetOf()))
            } catch (e: Exception) {
                FileLogger.logError("BOM import failed: " + bom.coordinate, e)
            }
        }

        val finalMgmt = mutableListOf<DependencyRequest>()
        (allMgmt + importedMgmt).forEach { dm ->
            if (finalMgmt.none { it.classifierKey == dm.classifierKey }) finalMgmt.add(dm)
        }

        val mergedDeps = mutableListOf<DependencyRequest>()
        for (p in chain) p.dependencies.forEach { dep ->
            val versioned = if (dep.version.isBlank()) {
                val m = finalMgmt.find { it.classifierKey == dep.classifierKey }
                if (m != null) dep.copy(version = m.version) else dep
            } else dep
            if (mergedDeps.none { it.classifierKey == versioned.classifierKey })
                mergedDeps.add(versioned)
        }

        // FIX-FEATURE9-PROVIDED-SCOPE: include PROVIDED in the resolved set.
        // Downstream, BuildPipelineV2 will route PROVIDED to a separate
        // "providedJars" list (compile-only, not packaged in APK).
        val runtime = mergedDeps
            .filter { (it.scope.isIncludedInBuild || it.scope == Scope.PROVIDED) && !it.optional }
            .filter { it.version.isNotBlank() }

        val allConstraints = chain.flatMap { it.constraints }
        ParsedPom(req, packaging, runtime, finalMgmt, mergedProps,
                  chain.firstOrNull()?.parent, chain.firstOrNull()?.pomFile,
                  constraints = allConstraints)
    }

    // ⭐ module
    private suspend fun tryFetchModule(req: DependencyRequest): ParsedPom? {
        // FIX-BUG12: use ModuleCacheManager to skip the network round-trip
        // for artifacts whose .module file has already been fetched (positive
        // cache) or confirmed absent (negative cache with 7-day TTL).
        // Most Maven Central artifacts have no .module at all — without the
        // negative cache, every build fires one HTTP request per dependency,
        // which dominated build time on cold caches.
        val mc = com.codebloom.androidstudio.di.ServiceLocator.moduleCache

        // 1. positive cache
        mc.get(req)?.let { cachedJson ->
            return buildParsedModule(req, cachedJson)
        }

        // 2. negative cache
        if (mc.isKnownMissing(req)) return null

        // 3. network — try each active repo, track whether ALL returned 404
        val rel = "${req.groupId.replace('.', '/')}/${req.artifactId}/${req.version}/" +
                  "${req.artifactId}-${req.version}.module"
        val urls = repositories.active().map { "${it.url}$rel" }
        if (urls.isEmpty()) return null

        var all404 = true
        for (url in urls) {
            val r = fetcher.fetchBytes(url, maxRetries = 1)
            if (r.success && r.data?.isNotEmpty() == true) {
                val json = r.data.toString(Charsets.UTF_8)
                mc.put(req, json)
                return buildParsedModule(req, json)
            }
            // Only count it as "missing" when the server explicitly said 404.
            // A network error must NOT poison the 7-day negative cache.
            if (r.httpCode != 404) all404 = false
        }
        if (all404) mc.markMissing(req)
        return null
    }

    private fun buildParsedModule(req: DependencyRequest, json: String): ParsedPom? {
        val parsed = moduleParser.parse(json) ?: return null
        // FIX-FEATURE10-VARIANT-AWARE: prefer variant matching project minSdk, fallback to best
        val best = parsed.bestVariantForSdk(targetMinSdk)
            ?: parsed.bestAndroidRuntime()
            ?: return null
        val packaging = if (best.isAndroidRuntime() || best.isAndroidApi())
            ArtifactType.AAR else ArtifactType.JAR
        FileLogger.log("Module used for ${req.coordinate}")
        return ParsedPom(req, packaging, best.dependencies, emptyList(), emptyMap(),
                         constraints = best.constraints)
    }

    private suspend fun processBomSafely(
        bom: DependencyRequest,
        extraProps: Map<String, String>,
        visited: MutableSet<String>
    ): List<DependencyRequest> {
        return try {
            processBom(bom, extraProps, visited)
        } catch (e: Exception) {
            FileLogger.logError("BOM process failed: " + bom.coordinate, e)
            emptyList()
        }
    }

    private suspend fun processBom(
        bom: DependencyRequest, extraProps: Map<String, String>, visited: MutableSet<String>
    ): List<DependencyRequest> {
        if (bom.classifierKey in visited) return emptyList()
        visited.add(bom.classifierKey)

        // Fix #5: follow parent chain to collect all properties
        val chain = mutableListOf<ParsedPom>()
        var current: DependencyRequest? = bom.copy(version = substitute(bom.version, extraProps))
        val localVisited = mutableSetOf<String>()
        while (current != null && current.classifierKey !in localVisited) {
            localVisited.add(current.classifierKey)
            val parsed = fetchAndParseRaw(current) ?: break
            chain.add(parsed)
            current = parsed.parent
        }
        if (chain.isEmpty()) return emptyList()

        val bomProps = mutableMapOf<String, String>()
        for (p in chain.reversed()) {
            p.properties.forEach { (k, v) ->
                bomProps[k] = substitute(v, bomProps)
            }
        }
        val effectiveProps = bomProps + extraProps

        val result = mutableListOf<DependencyRequest>()
        for (p in chain) {
            p.dependencyManagement.forEach { dm ->
                val resolvedVersion = substitute(dm.version, effectiveProps)
                val resolved = dm.copy(version = resolvedVersion)
                if (resolved.scope == Scope.POM_IMPORT) {
                    result.addAll(processBom(resolved, effectiveProps, visited))
                } else if (resolved.version.isNotBlank() &&
                           !resolved.version.contains("\${")) {
                    result.add(resolved)
                }
            }
        }
        return result
    }

    private suspend fun fetchAndParseRaw(req: DependencyRequest): ParsedPom? {
        val pomFile = getOrFetchPom(req) ?: return null
        val doc = parseXml(pomFile.readText()) ?: return null
        return parsePomDocument(doc, req, pomFile)
    }

    private suspend fun getOrFetchPom(req: DependencyRequest): File? {
        cache.getPomFile(req)?.let { return it }
        val rel = "${req.groupId.replace('.', '/')}/${req.artifactId}/" +
                  "${req.version}/${req.artifactId}-${req.version}.pom"
        val urls = repositories.active().map { "${it.url}$rel" }
        if (urls.isEmpty()) return null
        val r = fetcher.fetchBytesFromAny(urls)
        if (!r.success || r.data == null) {
            FileLogger.log("POM not found: $req")
            return null
        }
        return cache.store(req, ArtifactType.POM, r.data)
    }

    private fun parseXml(xml: String): Document? = try {
        val f = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isIgnoringElementContentWhitespace = true
        }
        val b = f.newDocumentBuilder()
        b.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        b.parse(InputSource(StringReader(xml)))
    } catch (e: Exception) { FileLogger.log("POM parse err: ${e.message}"); null }

    private fun parsePomDocument(doc: Document, req: DependencyRequest, file: File): ParsedPom {
        val root = doc.documentElement
        val packaging = when (getTag(root, "packaging")?.lowercase()) {
            "aar" -> ArtifactType.AAR
            "pom" -> ArtifactType.POM
            else -> ArtifactType.JAR
        }
        val props = mutableMapOf<String, String>()
        findChild(root, "properties")?.let { p ->
            val c = p.childNodes
            for (i in 0 until c.length) {
                val n = c.item(i)
                if (n is Element) props[n.tagName] = n.textContent?.trim() ?: ""
            }
        }
        getTag(root, "version")?.let { props["project.version"] = it }
        getTag(root, "groupId")?.let { props["project.groupId"] = it }
        getTag(root, "artifactId")?.let { props["project.artifactId"] = it }

        val parent = findChild(root, "parent")?.let { p ->
            val g = getTag(p, "groupId") ?: return@let null
            val a = getTag(p, "artifactId") ?: return@let null
            val v = getTag(p, "version") ?: return@let null
            // relativePath
            getTag(p, "relativePath")?.let { FileLogger.log("relativePath: $it") }
            DependencyRequest(g, a, v)
        }

        val mgmt = findChild(root, "dependencyManagement")
            ?.let { findChild(it, "dependencies") }
            ?.let { parseDeps(it, req, props) } ?: emptyList()
        val deps = findChild(root, "dependencies")
            ?.let { parseDeps(it, req, props) } ?: emptyList()
        return ParsedPom(req, packaging, deps, mgmt, props, parent, file,
                         constraints = mgmt.filter { it.scope != Scope.POM_IMPORT })
    }

    private fun parseDeps(
        node: Element, parentReq: DependencyRequest, props: Map<String, String>
    ): List<DependencyRequest> {
        val result = mutableListOf<DependencyRequest>()
        val c = node.childNodes
        for (i in 0 until c.length) {
            val n = c.item(i)
            if (n !is Element || n.tagName != "dependency") continue
            val g = getTag(n, "groupId")?.let { substitute(it, props) } ?: continue
            val a = getTag(n, "artifactId")?.let { substitute(it, props) } ?: continue
            val vRaw = getTag(n, "version")?.let { substitute(it, props) }
            val v = vRaw?.takeIf { !it.contains("\${") } ?: ""
            val cls = getTag(n, "classifier")?.let { substitute(it, props) }?.takeIf { it.isNotBlank() }
            val type = getTag(n, "type")?.let { substitute(it, props) }?.takeIf { it.isNotBlank() }
            val scopeStr = getTag(n, "scope")?.let { substitute(it, props) }
            val scope = if (scopeStr == "import" && type == "pom") Scope.POM_IMPORT else Scope.parse(scopeStr)
            val optional = getTag(n, "optional")?.equals("true", true) == true
            val ex = mutableListOf<Pair<String, String>>()
            findChild(n, "exclusions")?.let { excl ->
                val ec = excl.childNodes
                for (j in 0 until ec.length) {
                    val e = ec.item(j)
                    if (e is Element && e.tagName == "exclusion") {
                        ex.add((getTag(e, "groupId") ?: "*") to (getTag(e, "artifactId") ?: "*"))
                    }
                }
            }
            result.add(DependencyRequest(
                g, a, v, cls, type, scope, optional, parentReq.exclusions + ex
            ))
        }
        return result
    }

    private fun getTag(parent: Element, name: String): String? =
        findChild(parent, name)?.textContent?.trim()?.takeIf { it.isNotBlank() }

    private fun findChild(parent: Element, name: String): Element? {
        val c = parent.childNodes
        for (i in 0 until c.length) {
            val n = c.item(i)
            if (n is Element && n.tagName == name) return n
        }
        return null
    }

    private fun substitute(text: String, props: Map<String, String>): String {
        if (!text.contains("\${")) return text
        var r = text
        repeat(3) {
            r = Regex("\\$\\{([^}]+)\\}").replace(r) { m -> props[m.groupValues[1]] ?: m.value }
        }
        return r
    }
}
