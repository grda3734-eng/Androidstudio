package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import org.w3c.dom.Attr
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.File
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * ResourceQualifierMerger v4 — DOM-BASED REWRITE
 * ═══ ═══
 * v3 regex + state-machine splitting
 * 1. `<attr name="x" />` ("/>") opening tag
 * 2. declare-styleable merge wins)
 * 3. style parent
 * 4. tag `<tools:xxx>` output
 * ═══ v4 ═══
 * - javax.xml.parsers.DocumentBuilder regex)
 * - declare-styleable MERGE union of attrs by name)
 * - style MERGE union of items, first parent wins + warning)
 * - attr dedup wins + conflict log format
 * - `<tools:*>`
 * - namespaceoutput
 * ═══ ═══
 * - Public API `merge`, `MergeResult`, `Conflict`)
 * BuildPipelineV2
 */
class ResourceQualifierMerger(
    private val workDir: File
) {

    companion object {
        private const val TAG = "RQM v4"
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        private const val RES_AUTO_NS = "http://schemas.android.com/apk/res-auto"
        private const val MERGED_FILENAME = "values_merged_v2.xml"
        private const val MAX_NAME_LOG = 5
    }

    data class MergeResult(
        val mergedDir: File,
        val totalFiles: Int,
        val conflicts: List<Conflict>,
        val warnings: List<String>
    ) {
        data class Conflict(
            val path: String,
            val winner: String,
            val loser: String,
            val reason: String
        )
    }

    // ═════════════════════════════════════════════════════════
    //  Public entry point
    // ═════════════════════════════════════════════════════════

    fun merge(
        appResDir: File,
        extractedAars: List<AarExtractor.ExtractedAar>
    ): MergeResult {
        val mergedDir = File(workDir, "merged-res-v2")
        if (mergedDir.exists()) mergedDir.deleteRecursively()
        mergedDir.mkdirs()

        val conflicts = mutableListOf<MergeResult.Conflict>()
        val warnings = mutableListOf<String>()
        var totalFiles = 0

        // ─── Phase 1: copy all resources (AARs first, then app overlays) ───
        for (aar in extractedAars.sortedBy { it.key }) {
            val libRes = aar.resDir ?: continue
            if (!libRes.exists()) continue
            try {
                totalFiles += copyWithQualifierAwareness(
                    src = libRes, dst = mergedDir, isApp = false,
                    sourceLabel = "lib_${aar.key}", conflicts = conflicts
                )
            } catch (e: Exception) {
                warnings.add("Failed merging res of ${aar.key}: ${e.message}")
                FileLogger.logError("$TAG: copy fail ${aar.key}", e)
            }
        }

        if (appResDir.exists()) {
            try {
                totalFiles += copyWithQualifierAwareness(
                    src = appResDir, dst = mergedDir, isApp = true,
                    sourceLabel = "app", conflicts = conflicts
                )
            } catch (e: Exception) {
                warnings.add("Failed merging app res: ${e.message}")
                FileLogger.logError("$TAG: copy fail app", e)
            }
        }

        // ─── Phase 2: merge values-* XML files ───
        try {
            val stats = mergeAllValuesDirs(mergedDir)
            FileLogger.log(
                "$TAG: XML-merged ${stats.filesMerged} files → " +
                "${stats.resourcesOut} resources (${stats.conflicts} conflicts)"
            )
        } catch (e: Exception) {
            warnings.add("XML merge failed: ${e.message}")
            FileLogger.logError("$TAG: XML merge failed", e)
        }

        return MergeResult(mergedDir, totalFiles, conflicts, warnings)
    }

    // ═════════════════════════════════════════════════════════
    //  Phase 1 — copy files
    // ═════════════════════════════════════════════════════════

    private fun copyWithQualifierAwareness(
        src: File, dst: File, isApp: Boolean,
        sourceLabel: String, conflicts: MutableList<MergeResult.Conflict>
    ): Int {
        var count = 0
        val prefix = if (isApp) "00" else "50"
        val sha = java.security.MessageDigest.getInstance("SHA-1")
            .digest(sourceLabel.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val hash = prefix + sha.take(12)

        src.walkTopDown().forEach { file ->
            if (!file.isFile) return@forEach
            val rel = file.absolutePath.removePrefix(src.absolutePath)
                .removePrefix(File.separator).replace('\\', '/')
            val topDir = rel.substringBefore('/')
            val rest = rel.substringAfter('/', "")

            val isValuesXml = file.extension == "xml" &&
                    (topDir == "values" || topDir.startsWith("values-"))

            val targetRel = if (isValuesXml) {
                val base = rest.substringAfterLast('/').removeSuffix(".xml")
                if (rest.contains('/')) {
                    val sub = rest.substringBeforeLast('/')
                    "$topDir/$sub/${base}_$hash.xml"
                } else {
                    "$topDir/${base}_$hash.xml"
                }
            } else {
                rel
            }

            val target = File(dst, targetRel)
            if (target.exists()) {
                if (isApp) {
                    try { target.delete() } catch (_: Exception) { }
                    target.parentFile?.mkdirs()
                    file.copyTo(target, overwrite = true)
                    conflicts.add(MergeResult.Conflict(targetRel, "app", sourceLabel, "app override"))
                } else {
                    conflicts.add(MergeResult.Conflict(targetRel, "first-lib", sourceLabel, "dup resource"))
                }
            } else {
                target.parentFile?.mkdirs()
                file.copyTo(target, overwrite = true)
            }
            count++
        }
        return count
    }

    // ═════════════════════════════════════════════════════════
    //  Phase 2 — XML merge per values-* dir
    // ═════════════════════════════════════════════════════════

    private data class XmlStats(
        val filesMerged: Int,
        val resourcesOut: Int,
        val conflicts: Int
    )

    private fun mergeAllValuesDirs(root: File): XmlStats {
        var filesMerged = 0
        var resources = 0
        var conflicts = 0
        root.listFiles()?.filter {
            it.isDirectory && (it.name == "values" || it.name.startsWith("values-"))
        }?.forEach { sub ->
            val s = mergeValuesDir(sub)
            filesMerged += s.filesMerged
            resources += s.resourcesOut
            conflicts += s.conflicts
        }
        return XmlStats(filesMerged, resources, conflicts)
    }

    private fun mergeValuesDir(dir: File): XmlStats {
        val files = dir.listFiles { f ->
            f.isFile && f.extension == "xml" &&
            f.name != MERGED_FILENAME && f.name != "merged_styles.xml"
        }?.sortedBy { it.name } ?: return XmlStats(0, 0, 0)

        // Single file → nothing to merge, leave as-is
        if (files.size <= 1) return XmlStats(0, 0, 0)

        // ─── Parse every file with a real XML parser ───
        val parsed = mutableListOf<Pair<File, Document>>()
        for (f in files) {
            try {
                val doc = parseXml(f.readText())
                if (doc != null) parsed.add(f to doc)
                else FileLogger.log("$TAG: parse returned null for ${f.name}")
            } catch (e: Exception) {
                FileLogger.log("$TAG: parse fail ${f.name}: ${e.message}")
            }
        }
        if (parsed.isEmpty()) return XmlStats(0, 0, 0)

        // ─── Collect namespaces ───
        val namespaces = linkedMapOf<String, String>()
        namespaces["android"] = ANDROID_NS
        for ((_, doc) in parsed) {
            val rootEl = doc.documentElement ?: continue
            val attrs = rootEl.attributes
            for (i in 0 until attrs.length) {
                val a = attrs.item(i) as? Attr ?: continue
                val name = a.name ?: continue
                if (name.startsWith("xmlns:")) {
                    val prefix = name.substringAfter("xmlns:")
                    if (prefix != "tools") {
                        val v = a.value ?: continue
                        namespaces.putIfAbsent(prefix, v)
                    }
                }
            }
        }

        // ─── Bucket elements by tag ───
        val buckets = linkedMapOf<String, MutableList<Element>>()
        for ((_, doc) in parsed) {
            val rootEl = doc.documentElement ?: continue
            val children = rootEl.childNodes
            for (i in 0 until children.length) {
                val c = children.item(i)
                if (c is Element) {
                    val tag = c.tagName ?: continue
                    if (tag.startsWith("tools:")) continue  // strip tools tags
                    buckets.getOrPut(tag) { mutableListOf() }.add(c)
                }
            }
        }

        // ─── Build merged doc ───
        val outFactory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val outDoc = outFactory.newDocumentBuilder().newDocument()
        val outRoot = outDoc.createElement("resources")
        namespaces.forEach { (prefix, uri) -> outRoot.setAttribute("xmlns:$prefix", uri) }
        outDoc.appendChild(outRoot)

        var resourcesOut = 0
        var conflicts = 0

        // ─── First: styles & styleables (special merge) ───
        val styles = linkedMapOf<String, Element>()
        val styleables = linkedMapOf<String, LinkedHashMap<String, Element>>()

        buckets["style"]?.forEach { elem ->
            val name = elem.getAttribute("name")
            if (name.isBlank()) return@forEach
            val existing = styles[name]
            if (existing == null) {
                styles[name] = elem
            } else {
                // Merge items (by name); first parent wins; warn on parent conflict
                val existingItemNames = mutableSetOf<String>()
                val oldItems = existing.getElementsByTagName("item")
                for (i in 0 until oldItems.length) {
                    val itEl = oldItems.item(i) as? Element ?: continue
                    existingItemNames.add(itEl.getAttribute("name"))
                }
                val newItems = elem.getElementsByTagName("item")
                for (i in 0 until newItems.length) {
                    val itEl = newItems.item(i) as? Element ?: continue
                    val itName = itEl.getAttribute("name")
                    if (itName in existingItemNames) {
                        conflicts++
                    } else {
                        try {
                            // FIX #4: Use existing.ownerDocument to prevent WRONG_DOCUMENT_ERR
                            val imported = existing.ownerDocument.importNode(itEl, true) as Element
                            existing.appendChild(imported)
                            existingItemNames.add(itName)
                        } catch (_: Exception) { }
                    }
                }
                val oldParent = existing.getAttribute("parent")
                val newParent = elem.getAttribute("parent")
                if (oldParent.isNotBlank() && newParent.isNotBlank() && oldParent != newParent) {
                    FileLogger.log(
                        "$TAG: style/$name parent conflict " +
                        "($oldParent vs $newParent) — keeping first"
                    )
                }
            }
        }

        buckets["declare-styleable"]?.forEach { elem ->
            val name = elem.getAttribute("name")
            if (name.isBlank()) return@forEach
            val attrMap = styleables.getOrPut(name) { LinkedHashMap() }
            val attrs = elem.getElementsByTagName("attr")
            for (i in 0 until attrs.length) {
                val attrEl = attrs.item(i) as? Element ?: continue
                val attrName = attrEl.getAttribute("name")
                if (attrName.isBlank()) continue
                val existingAttr = attrMap[attrName]
                if (existingAttr == null) {
                    attrMap[attrName] = attrEl
                } else {
                    // Same attr name, different format? warn
                    val oldFmt = existingAttr.getAttribute("format")
                    val newFmt = attrEl.getAttribute("format")
                    if (oldFmt.isNotBlank() && newFmt.isNotBlank() && oldFmt != newFmt) {
                        FileLogger.log(
                            "$TAG: styleable/$name attr/$attrName format conflict " +
                            "($oldFmt vs $newFmt) — keeping first"
                        )
                    }
                }
            }
        }

        // ─── Then: all other tags (simple dedup by name) ───
        val seenByTag = mutableMapOf<String, MutableSet<String>>()
        for ((tag, elems) in buckets) {
            if (tag == "style" || tag == "declare-styleable") continue
            val seen = seenByTag.getOrPut(tag) { mutableSetOf() }
            for (elem in elems) {
                val name = elem.getAttribute("name")
                if (name.isBlank()) {
                    // Directive tag (e.g., <skip/>, <eat-comment/>). Copy as-is.
                    try {
                        val imported = outDoc.importNode(elem, true) as Element
                        outRoot.appendChild(imported)
                        resourcesOut++
                    } catch (_: Exception) { }
                    continue
                }
                // FIX-BUG4: <item> needs type in key — <item type="id" name="foo"/>
                // and <item type="string" name="foo"/> are BOTH valid.
                val seenKey = if (tag == "item") {
                    val t = elem.getAttribute("type")
                    if (t.isNotBlank()) "$t/$name" else name
                } else name
                if (seenKey in seen) {
                    conflicts++
                    continue
                }
                seen.add(seenKey)
                try {
                    val imported = outDoc.importNode(elem, true) as Element
                    outRoot.appendChild(imported)
                    resourcesOut++
                } catch (_: Exception) { }
            }
        }

        // ─── Append merged styles ───
        for (styleElem in styles.values) {
            try {
                val imported = outDoc.importNode(styleElem, true) as Element
                outRoot.appendChild(imported)
                resourcesOut++
            } catch (_: Exception) { }
        }

        // ─── Append rebuilt styleables ───
        for ((name, attrMap) in styleables) {
            val styleable = outDoc.createElement("declare-styleable")
            styleable.setAttribute("name", name)
            for (attrEl in attrMap.values) {
                try {
                    val imported = outDoc.importNode(attrEl, true) as Element
                    styleable.appendChild(imported)
                } catch (_: Exception) { }
            }
            outRoot.appendChild(styleable)
            resourcesOut++
        }

        // ─── FIX-BUG25: strip any lingering tools:* attributes ───
        stripToolsAttributesRecursive(outRoot)

        // ─── Write merged file ───
        val outFile = File(dir, MERGED_FILENAME)
        try {
            writeXml(outDoc, outFile)
        } catch (e: Exception) {
            FileLogger.logError("$TAG: write fail ${dir.name}", e)
            return XmlStats(0, 0, 0)
        }

        // ─── Delete source files ───
        files.forEach { try { it.delete() } catch (_: Exception) { } }

        // ─── Per-dir summary ───
        if (resourcesOut > 0) {
            FileLogger.log(
                "$TAG: ${dir.name} — ${files.size} files → $resourcesOut resources " +
                "($conflicts conflicts)"
            )
        }

        return XmlStats(files.size, resourcesOut, conflicts)
    }

    // ═════════════════════════════════════════════════════════
    //  XML helpers
    // ═════════════════════════════════════════════════════════

    private fun parseXml(xml: String): Document? {
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                // Not namespace-aware: we treat prefixed attrs (android:name,
                // app:foo) as plain strings. This matches the way values files
                // declare them (prefix is part of attribute name, not a real
                // namespace binding in the values file).
                isNamespaceAware = false
                isIgnoringElementContentWhitespace = false
            }
            val builder = factory.newDocumentBuilder()
            builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            builder.parse(InputSource(StringReader(xml)))
        } catch (e: Exception) {
            null
        }
    }

    /**
     * FIX-BUG25: strip all `tools:*` attributes from every element in the merged
     * document. Previously we skipped `tools:*` tag names but attributes like
     * `tools:ignore="..."` / `tools:targetApi="..."` survived — aapt2 then
     * failed because no `xmlns:tools` prefix was declared on our synthetic root.
     */
    private fun stripToolsAttributesRecursive(el: Element?) {
        el ?: return
        val attrs = el.attributes ?: return
        val toRemove = mutableListOf<String>()
        for (i in 0 until attrs.length) {
            val a = attrs.item(i) as? Attr ?: continue
            val localName = a.localName ?: a.name ?: continue
            val qName = a.name ?: localName
            if (qName.startsWith("tools:") || localName in setOf(
                    "ignore", "targetApi", "node", "replace", "remove",
                    "strict", "selector"
                ) && a.namespaceURI == "http://schemas.android.com/tools") {
                toRemove.add(qName)
            }
        }
        for (name in toRemove) {
            try { el.removeAttribute(name) } catch (_: Exception) { }
        }
        val children = el.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child is Element) stripToolsAttributesRecursive(child)
        }
    }

    private fun writeXml(doc: Document, file: File) {
        val t = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            setOutputProperty(OutputKeys.STANDALONE, "no")
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
            setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4")
        }
        file.parentFile?.mkdirs()
        t.transform(DOMSource(doc), StreamResult(file))

        // Normalize: single space after XML declaration, force LF
        try {
            val content = file.readText()
            val noCrlf = content.replace("\r\n", "\n").replace("\r", "\n")
            val declRegex = Regex("^<\\?xml[^?]*\\?>\\s*")
            val m = declRegex.find(noCrlf)
            val fixed = if (m != null) {
                val newDecl = m.value.trimEnd() + "\n"
                noCrlf.replaceRange(m.range, newDecl)
            } else noCrlf
            if (fixed != content) file.writeText(fixed)
        } catch (_: Exception) { }
    }
}
