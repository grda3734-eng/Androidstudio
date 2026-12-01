package com.codebloom.androidstudio.domain.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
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
 * ManifestMergerV2 — tools:nodetools:replaceplaceholders
 * ═══ V2═══
 * ManifestAARtools:*
 * - tools:node="remove" → element
 * - tools:node="replace" →
 * - tools:replace="android:x"→ override attribute
 * - ${placeholder} → manifestPlaceholders
 */
object ManifestMergerV2 {

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private const val TOOLS_NS = "http://schemas.android.com/tools"

    private val TOOLS_ATTRS = listOf(
        "node", "replace", "remove", "strict",
        "targetApi", "selector", "ignore"
    )

    private val COMPONENT_TAGS = listOf("activity", "service", "receiver", "provider")
    private val EXTRA_MERGEABLE_TAGS = listOf("meta-data", "uses-library")

    data class Result(
        val outputFile: File,
        val warnings: List<String>,
        val stats: Stats
    )

    data class Stats(
        val permissionsAdded: Int = 0,
        val featuresAdded: Int = 0,
        val componentsAdded: Int = 0,
        val componentsRemoved: Int = 0,
        val attributesReplaced: Int = 0,
        val placeholdersResolved: Int = 0
    ) {
        fun summary(): String = buildString {
            append("+$permissionsAdded perms, ")
            append("+$featuresAdded features, ")
            append("+$componentsAdded components, ")
            append("-$componentsRemoved removed, ")
            append("$attributesReplaced attrs")
            if (placeholdersResolved > 0) append(", $placeholdersResolved placeholders")
        }
    }

    data class Options(
        val placeholders: Map<String, String> = emptyMap()
    )

    fun merge(
        appManifest: File,
        libraryManifests: List<File>,
        outputFile: File,
        options: Options = Options()
    ): kotlin.Result<Result> {
        return try {
            if (!appManifest.exists()) {
                return kotlin.Result.failure(
                    IllegalStateException("App manifest not found: ${appManifest.absolutePath}")
                )
            }

            val appContent = appManifest.readText()
            val doc = parseXml(appContent)
            if (doc == null) {
                return kotlin.Result.failure(
                    IllegalStateException("Failed to parse app manifest")
                )
            }

            val root = doc.documentElement
            val warnings = mutableListOf<String>()
            var placeholders = 0

            if (options.placeholders.isNotEmpty()) {
                placeholders += resolvePlaceholders(root, options.placeholders)
            }

            val existingPermissions = collectNames(root, "uses-permission")
            val existingFeatures = collectNames(root, "uses-feature")

            // FIX-BUG19: Force project's minSdk/targetSdk into the merged manifest.
            // Without this, library manifests with minSdk=14 would override our
            // project's minSdk=24, causing the APK to report SDK 14.
            val projMinSdk = options.placeholders["minSdk"]?.toIntOrNull()
            val projTargetSdk = options.placeholders["targetSdk"]?.toIntOrNull()
            if (projMinSdk != null && projTargetSdk != null) {
                var usesSdk = findFirstChild(root, "uses-sdk")
                if (usesSdk == null) {
                    usesSdk = doc.createElement("uses-sdk")
                    val appTmp = findFirstChild(root, "application")
                    if (appTmp != null) root.insertBefore(usesSdk, appTmp)
                    else root.appendChild(usesSdk)
                }
                usesSdk.setAttributeNS(ANDROID_NS, "android:minSdkVersion", projMinSdk.toString())
                usesSdk.setAttributeNS(ANDROID_NS, "android:targetSdkVersion", projTargetSdk.toString())
            }

            val appElement = findFirstChild(root, "application")
            if (appElement == null) {
                return kotlin.Result.failure(
                    IllegalStateException("No <application> element in app manifest")
                )
            }

            // injectStartupProvider: Ensure ProcessLifecycleInitializer meta-data exists
            // inside androidx.startup.InitializationProvider
            try {
                val ns = "http://schemas.android.com/apk/res/android"
                val appPkg = root.getAttribute("package")
                    .ifBlank { appElement.getAttribute("package") }
                    .ifBlank { "app" }
                val authority = "$appPkg.androidx-startup"

                var provider: Element? = null
                val providers = appElement.getElementsByTagName("provider")
                for (i in 0 until providers.length) {
                    val p = providers.item(i) as? Element ?: continue
                    val name = p.getAttributeNS(ns, "name").ifBlank { p.getAttribute("android:name") }
                    if (name == "androidx.startup.InitializationProvider") {
                        provider = p
                        break
                    }
                }

                // FIX #2: Only inject meta-data if provider already exists.
                // Creating the provider manually causes ClassNotFoundException
                // when the app does not include androidx.startup dependency.
                if (provider != null) {
                    var hasMeta = false
                    val metas = provider.getElementsByTagName("meta-data")
                    for (i in 0 until metas.length) {
                        val m = metas.item(i) as? Element ?: continue
                        val name = m.getAttributeNS(ns, "name").ifBlank { m.getAttribute("android:name") }
                        if (name == "androidx.lifecycle.ProcessLifecycleInitializer") {
                            hasMeta = true
                            break
                        }
                    }

                    if (!hasMeta) {
                        val metaData = doc.createElement("meta-data")
                        metaData.setAttributeNS(ns, "android:name", "androidx.lifecycle.ProcessLifecycleInitializer")
                        metaData.setAttributeNS(ns, "android:value", "androidx.startup")
                        provider.appendChild(metaData)
                        FileLogger.log("ManifestMergerV2: added ProcessLifecycleInitializer meta-data")
                    }
                } else {
                    FileLogger.log("ManifestMergerV2: Skipping startup provider injection (not present)")
                }
                } catch (e: Exception) {
                FileLogger.logError("Failed to inject startup provider", e)
            }

            val existingComponents = mutableSetOf<String>()
            for (tag in COMPONENT_TAGS) {
                collectNames(appElement, tag).forEach { name ->
                    if (name.isNotBlank()) existingComponents.add("$tag:$name")
                }
            }

            val appDirectives = extractToolsDirectives(appElement)

            var permsAdded = 0
            var featsAdded = 0
            var compsAdded = 0
            var compsRemoved = 0
            var attrsReplaced = 0

            for (lib in libraryManifests) {
                if (!lib.exists()) {
                    warnings.add("Missing: ${lib.name}")
                    continue
                }
                try {
                    val libContent = lib.readText()
                    val libDoc = parseXml(libContent)
                    if (libDoc == null) {
                        warnings.add("Parse failed: ${lib.name}")
                        continue
                    }
                    val libRoot = libDoc.documentElement

                    if (options.placeholders.isNotEmpty()) {
                        placeholders += resolvePlaceholders(libRoot, options.placeholders)
                    }

                    // Permissions
                    permsAdded += mergeSimpleElements(
                        doc, root, appElement, libRoot,
                        "uses-permission", existingPermissions
                    )

                    // Features
                    featsAdded += mergeSimpleElements(
                        doc, root, appElement, libRoot,
                        "uses-feature", existingFeatures
                    )

                    // ═══ FIX-07: attribute<application> ═══
                    val appAttrsMerged = mergeApplicationAttributes(
                        appElement, libRoot, appDirectives
                    )
                    attrsReplaced += appAttrsMerged

                    // Components
                    val comps = mergeComponents(
                        doc, appElement, libRoot, existingComponents, appDirectives
                    )
                    compsAdded += comps.first
                    attrsReplaced += comps.second

                    mergeSdkVersions(root, libRoot, warnings)
                } catch (e: Exception) {
                    warnings.add("Error merging ${lib.name}: ${e.message}")
                    FileLogger.logError("ManifestMergerV2 error", e)
                }
            }

            val (removed, replaced) = applyAppDirectives(appElement, appDirectives)
            compsRemoved += removed
            attrsReplaced += replaced

            stripToolsG(root)
            stripAllToolsAttributes(root)

            // [MM_V1_MANIFEST_ENFORCER]
            try {
                val exportRes = ExportedAttributeEnforcer.enforce(doc)
                if (exportRes.fixedCount > 0) {
                    FileLogger.log("ManifestMergerV2: enforced exported on " +
                        exportRes.fixedCount + " component(s)")
                }
            } catch (e: Exception) {
                FileLogger.logError("ExportedAttributeEnforcer failed", e)
            }

            outputFile.parentFile?.mkdirs()
            writeXml(doc, outputFile)

            val stats = Stats(
                permissionsAdded = permsAdded,
                featuresAdded = featsAdded,
                componentsAdded = compsAdded,
                componentsRemoved = compsRemoved,
                attributesReplaced = attrsReplaced,
                placeholdersResolved = placeholders
            )
            FileLogger.log("ManifestMergerV2: ${stats.summary()}")
            kotlin.Result.success(Result(outputFile, warnings, stats))
        } catch (e: Exception) {
            FileLogger.logError("ManifestMergerV2 failed", e)
            kotlin.Result.failure(e)
        }
    }

    private fun mergeSimpleElements(
        doc: Document,
        root: Element,
        appElement: Element,
        libRoot: Element,
        tag: String,
        existing: MutableSet<String>
    ): Int {
        var added = 0
        // FIX19: copy all attrs (maxSdkVersion, required, ...), not just name
        val nodes = libRoot.getElementsByTagName(tag)
        for (i in 0 until nodes.length) {
            val srcElem = nodes.item(i) as? Element ?: continue
            val name = readName(srcElem)
            if (name.isBlank() || name in existing) continue
            if (isMarkedRemove(libRoot, tag, name)) continue
            val elem = doc.createElement(tag)
            val attrs = srcElem.attributes
            for (j in 0 until attrs.length) {
                val a = attrs.item(j) ?: continue
                if (a.namespaceURI == TOOLS_NS) continue
                val aValue = a.nodeValue ?: continue
                if (a.namespaceURI != null) {
                    elem.setAttributeNS(a.namespaceURI, a.nodeName, aValue)
                } else {
                    elem.setAttribute(a.localName ?: a.nodeName, aValue)
                }
            }
            root.insertBefore(elem, appElement)
            existing.add(name)
            added++
        }
        return added
    }

    /**
     * FIX-07: attribute<application> library app
     * ─── ───
     * activity/service/...) merge
     * attribute<application> android:name
     * android:allowBackup, android:theme
     * library Application APK
     * ─── ───
     * app > library (app wins)
     * library attribute app
     * tools:replace app
     */
    private fun mergeApplicationAttributes(
        appElement: Element,
        libRoot: Element,
        appDirectives: ToolsDirectives
    ): Int {
        val libApp = findFirstChild(libRoot, "application") ?: return 0
        var merged = 0

        // attributelib
        val libAttrs = libApp.attributes ?: return 0
        for (i in 0 until libAttrs.length) {
            val attr = libAttrs.item(i) ?: continue
            val name = attr.localName ?: attr.nodeName ?: continue
            val value = attr.nodeValue ?: continue

            // namespaceandroid)
            val ns = attr.namespaceURI

            // app attribute
            val hasIt = if (ns != null) {
                appElement.hasAttributeNS(ns, name)
            } else {
                appElement.hasAttribute(name)
            }

            if (hasIt) {
                // tools:replace
                val replaceList = appDirectives.replaceMap["application:application"]
                    ?: appDirectives.replaceMap["application"]
                    ?: emptyList()
                val shouldReplace = replaceList.any { it.endsWith(":$name") }
                if (shouldReplace) {
                    // FIX-02-TOOLS: tools:replace keeps app value — DO NOT overwrite
                    merged++
                }
                continue
            }

            // lib (app
            try {
                if (ns != null) {
                    appElement.setAttributeNS(ns, attr.nodeName ?: name, value)
                } else {
                    appElement.setAttribute(name, value)
                }
                merged++
            } catch (_: Exception) { }
        }
        return merged
    }

    private fun mergeComponents(
        doc: Document,
        appElement: Element,
        libRoot: Element,
        existing: MutableSet<String>,
        appDirectives: ToolsDirectives
    ): Pair<Int, Int> {
        var added = 0
        var replaced = 0
        val libApp = findFirstChild(libRoot, "application") ?: return added to replaced

        for (tag in COMPONENT_TAGS + EXTRA_MERGEABLE_TAGS) {
            // FIX-BUG09: <meta-data> and <uses-library> must only be merged
            // when they are DIRECT children of <application>.
            // getElementsByTagName is recursive, so <meta-data> declared
            // inside <activity>/<service>/<receiver> (FCM deep-link,
            // notifications, WorkManager initializers, …) would be
            // promoted to <application> root — breaking per-component
            // metadata. Activity/service/receiver/provider keep the
            // recursive lookup since they occasionally appear nested
            // inside <activity-alias>.
            val nodes: List<Element> = if (tag in EXTRA_MERGEABLE_TAGS) {
                val direct = mutableListOf<Element>()
                val ch = libApp.childNodes
                for (i in 0 until ch.length) {
                    val n = ch.item(i)
                    if (n is Element && n.tagName == tag) direct.add(n)
                }
                direct
            } else {
                val nl = libApp.getElementsByTagName(tag)
                val all = mutableListOf<Element>()
                for (i in 0 until nl.length) {
                    (nl.item(i) as? Element)?.let { all.add(it) }
                }
                all
            }
            for (child in nodes) {
                val name = readName(child)
                if (name.isBlank()) continue

                val key = "$tag:$name"
                val toolsNode = child.getAttributeNS(TOOLS_NS, "node")

                if (toolsNode == "remove" || toolsNode == "removeAll") continue

                if (toolsNode == "replace") {
                    removeAllByName(appElement, tag, name)
                    val imported = doc.importNode(child, true) as Element
                    // FIX-08: expand relative name before import
                    expandRelativeName(imported, libRoot)
                    stripTools(imported)
                    appElement.appendChild(imported)
                    existing.add(key)
                    added++
                    continue
                }

                if (key in existing) {
                    // Merge intent-filters AND meta-data from library into existing app component
                    val appComp = findComponentByName(appElement, tag, name)
                    if (appComp != null) {
                        // 1. Merge intent-filters
                        val libFilters = child.getElementsByTagName("intent-filter")
                        val appFilters = appComp.getElementsByTagName("intent-filter")
                        val appFilterSigs = mutableSetOf<String>()
                        for (i in 0 until appFilters.length) {
                            val e = appFilters.item(i) as? Element ?: continue
                            appFilterSigs.add(intentFilterSignature(e))
                        }
                        for (i in 0 until libFilters.length) {
                            val lf = libFilters.item(i) as? Element ?: continue
                            val sig = intentFilterSignature(lf)
                            if (sig in appFilterSigs) continue
                            val imported = doc.importNode(lf, true) as Element
                            expandRelativeName(imported, libRoot)
                            appComp.appendChild(imported)
                            appFilterSigs.add(sig)
                        }

                        // 2. Merge meta-data (FIX: was missing!)
                        val libMetas = child.getElementsByTagName("meta-data")
                        val appMetas = appComp.getElementsByTagName("meta-data")
                        val appMetaNames = mutableSetOf<String>()
                        for (i in 0 until appMetas.length) {
                            val m = appMetas.item(i) as? Element ?: continue
                            val mName = readName(m)
                            if (mName.isNotBlank()) appMetaNames.add(mName)
                        }
                        for (i in 0 until libMetas.length) {
                            val lm = libMetas.item(i) as? Element ?: continue
                            val mName = readName(lm)
                            if (mName.isBlank() || mName in appMetaNames) continue
                            val imported = doc.importNode(lm, true) as Element
                            appComp.appendChild(imported)
                            appMetaNames.add(mName)
                        }

                        // FIX-BUG5: merge missing attributes from library component
                        // (foregroundServiceType, exported, theme, configChanges, ...)
                        try { mergeComponentAttributes(appComp, child) } catch (_: Exception) { }
                    }
                    val replaceList = appDirectives.replaceMap[key]
                    if (!replaceList.isNullOrEmpty()) {
                        replaced += applyReplace(appElement, tag, name, child, replaceList)
                    }
                    continue
                }

                val imported = doc.importNode(child, true) as Element
                // FIX-08: expand relative name (.Activity → com.pkg.Activity)
                expandRelativeName(imported, libRoot)
                stripTools(imported)
                appElement.appendChild(imported)
                existing.add(key)
                added++
            }
        }
        return added to replaced
    }

    /**
     * FIX-BUG5: merge attributes from a library component into an existing
     * app component. App values win; library value is only added when
     * the app did not declare that attribute. Handles cases like
     * android:foregroundServiceType, android:exported, android:theme,
     * android:configChanges that used to be silently dropped.
     */
    private fun mergeComponentAttributes(appComp: Element, libComp: Element) {
        val libAttrs = libComp.attributes ?: return
        for (i in 0 until libAttrs.length) {
            val attr = libAttrs.item(i) ?: continue
            if (attr.namespaceURI == TOOLS_NS) continue
            val name = attr.localName ?: attr.nodeName ?: continue
            if (name == "name" && attr.namespaceURI == ANDROID_NS) continue
            val ns = attr.namespaceURI
            val hasIt = if (ns != null) appComp.hasAttributeNS(ns, name) else appComp.hasAttribute(name)
            if (hasIt) continue
            val value = attr.nodeValue ?: continue
            try {
                if (ns != null) {
                    appComp.setAttributeNS(ns, attr.nodeName ?: name, value)
                } else {
                    appComp.setAttribute(name, value)
                }
            } catch (_: Exception) { }
        }
    }

    /**
     * FIX-08: android:name package library
     * expand aapt2
     */
    private fun expandRelativeName(el: Element, libRoot: Element) {
        try {
            val name = el.getAttributeNS(ANDROID_NS, "name")
                .ifBlank { el.getAttribute("android:name") }
            if (name.isBlank()) return
            if (!name.startsWith(".")) return

            val libPkg = libRoot.getAttribute("package")
                .ifBlank { readPackageFromManifest(libRoot) }
            if (libPkg.isBlank()) return

            val expanded = libPkg + name
            if (el.hasAttributeNS(ANDROID_NS, "name")) {
                el.setAttributeNS(ANDROID_NS, "android:name", expanded)
            } else {
                el.setAttribute("android:name", expanded)
            }
        } catch (_: Exception) { }
    }

    private fun readPackageFromManifest(root: Element): String {
        return try {
            root.getAttribute("package") ?: ""
        } catch (_: Exception) { "" }
    }

    private data class ToolsDirectives(
        val removeComponents: Set<String> = emptySet(),
        val replaceMap: Map<String, List<String>> = emptyMap()
    )

    private fun extractToolsDirectives(appElement: Element): ToolsDirectives {
        val removes = mutableSetOf<String>()
        val replaces = mutableMapOf<String, MutableList<String>>()
        // FIX-11: getElementsByTagName("*") skips self — process <application> explicitly
        run {
            val replaceAttr = appElement.getAttributeNS(TOOLS_NS, "replace")
            if (replaceAttr.isNotBlank()) {
                replaces.getOrPut("application:application") { mutableListOf() }.addAll(
                    replaceAttr.split(",").map { it.trim() }.filter { it.isNotBlank() }
                )
            }
            if (appElement.getAttributeNS(TOOLS_NS, "node") == "remove") {
                removes.add("application:application")
            }
        }
        val all = appElement.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val e = all.item(i) as? Element ?: continue
            val tag = e.tagName
            val name = readName(e)
            if (name.isBlank()) continue
            val key = "$tag:$name"
            if (e.getAttributeNS(TOOLS_NS, "node") == "remove") removes.add(key)
            val replaceAttr = e.getAttributeNS(TOOLS_NS, "replace")
            if (replaceAttr.isNotBlank()) {
                replaces.getOrPut(key) { mutableListOf() }.addAll(
                    replaceAttr.split(",").map { it.trim() }.filter { it.isNotBlank() }
                )
            }
        }
        return ToolsDirectives(removes, replaces)
    }

    private fun applyAppDirectives(
        appElement: Element,
        directives: ToolsDirectives
    ): Pair<Int, Int> {
        var removed = 0
        var replaced = 0
        for (key in directives.removeComponents) {
            val parts = key.split(":", limit = 2)
            if (parts.size == 2) removed += removeAllByName(appElement, parts[0], parts[1])
        }
        for ((key, attrs) in directives.replaceMap) {
            val parts = key.split(":", limit = 2)
            if (parts.size != 2) continue
            val target = findComponentByName(appElement, parts[0], parts[1]) ?: continue
            for (attr in attrs) {
                if (!attr.startsWith("android:")) continue
                val local = attr.substringAfter(":")
                if (target.hasAttributeNS(ANDROID_NS, local)) {
                    // FIX-BUG3: tools:replace means "keep APP value, do not
                    // let library override" — so DO NOT remove the attribute.
                    // mergeComponents.applyReplace already ensured the app
                    // value stayed. Just count for stats.
                    replaced++
                }
            }
        }
        return removed to replaced
    }

    private fun applyReplace(
        appElement: Element, tag: String, name: String,
        libChild: Element, replaceAttrs: List<String>
    ): Int {
        val target = findComponentByName(appElement, tag, name) ?: return 0
        var count = 0
        for (attr in replaceAttrs) {
            if (!attr.startsWith("android:")) continue
            val local = attr.substringAfter(":")
            // FIX-02-TOOLS: tools:replace keeps app value
            val appValue = target.getAttributeNS(ANDROID_NS, local)
            if (appValue.isNotBlank()) { count++; continue }
            val libValue = libChild.getAttributeNS(ANDROID_NS, local)
            if (libValue.isNotBlank()) {
                target.setAttributeNS(ANDROID_NS, "android:$local", libValue); count++
            }
        }
        return count
    }

    /**
     * XML —
     * (expression bodytype inference)
     */
    private fun parseXml(xml: String): Document? {
        try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isIgnoringElementContentWhitespace = false
            }
            val builder = factory.newDocumentBuilder()
            builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            val result: Document = builder.parse(InputSource(StringReader(xml)))
            return result
        } catch (e: Exception) {
            FileLogger.log("ManifestMergerV2 parse error: ${e.message}")
            return null
        }
    }

    private fun writeXml(doc: Document, file: File) {
        val t = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            // FIX-09: aapt2 rejects standalone="yes" declarations
            setOutputProperty(OutputKeys.STANDALONE, "no")
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
            setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4")
        }
        t.transform(DOMSource(doc), StreamResult(file))

        // FIX-09: remove trailing whitespace after XML declaration + normalize newlines
        try {
            val content = file.readText()
            val noCrlf = content.replace("\r\n", "\n").replace("\r", "\n")
            val xmlDeclRegex = Regex("^<\\?xml[^?]*\\?>\\s*")
            val m = xmlDeclRegex.find(noCrlf)
            val fixed = if (m != null) {
                val newDecl = m.value.trimEnd() + "\n"
                noCrlf.replaceRange(m.range, newDecl)
            } else noCrlf
            if (fixed != content) file.writeText(fixed)
        } catch (_: Exception) { }
    }

    private fun findFirstChild(parent: Element, tag: String): Element? {
        val ch = parent.childNodes
        for (i in 0 until ch.length) {
            val n = ch.item(i)
            if (n is Element && (n.tagName == tag || n.localName == tag)) return n
        }
        return null
    }

    private fun readName(e: Element): String {
        val fromAndroid = e.getAttributeNS(ANDROID_NS, "name")
        if (fromAndroid.isNotBlank()) return fromAndroid
        val fromPlain = e.getAttribute("android:name")
        if (fromPlain.isNotBlank()) return fromPlain
        return e.getAttribute("name")
    }

    private fun collectNames(root: Element, tag: String): MutableSet<String> {
        val set = mutableSetOf<String>()
        val nodes = root.getElementsByTagName(tag)
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as? Element ?: continue
            val n = readName(e)
            if (n.isNotBlank()) set.add(n)
        }
        return set
    }

    private fun findComponentByName(parent: Element, tag: String, name: String): Element? {
        val nodes = parent.getElementsByTagName(tag)
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as? Element ?: continue
            if (readName(e) == name) return e
        }
        return null
    }

    private fun removeAllByName(parent: Element, tag: String, name: String): Int {
        val toRemove = mutableListOf<Node>()
        val nodes = parent.getElementsByTagName(tag)
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as? Element ?: continue
            if (readName(e) == name) toRemove.add(e)
        }
        for (n in toRemove) n.parentNode?.removeChild(n)
        return toRemove.size
    }

    private fun isMarkedRemove(root: Element, tag: String, name: String): Boolean {
        val nodes = root.getElementsByTagName(tag)
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as? Element ?: continue
            if (readName(e) == name &&
                e.getAttributeNS(TOOLS_NS, "node") == "remove") return true
        }
        return false
    }

    private fun stripTools(el: Element) {
        stripAllToolsRecursive(el)
    }

    private fun stripAllToolsRecursive(el: Element) {
        val attrs = el.attributes
        if (attrs != null) {
            val toRemove = mutableListOf<String>()
            for (i in 0 until attrs.length) {
                val a = attrs.item(i) ?: continue
                if (a.namespaceURI == TOOLS_NS) {
                    toRemove.add(a.localName ?: a.nodeName)
                }
            }
            for (name in toRemove) {
                try { el.removeAttributeNS(TOOLS_NS, name) } catch (_: Exception) { }
            }
        }
        val children = el.getElementsByTagName("*")
        for (i in 0 until children.length) {
            val c = children.item(i) as? Element ?: continue
            stripAllToolsRecursive(c)
        }
    }

    private fun stripAllToolsAttributes(root: Element) = stripTools(root)

    // Fix #9: canonical signature for deduplicating intent-filters
    /**
     * filterSignature_v2 — signature intent-filter data attributes
     * scheme, host, port, path, pathPrefix, pathPattern, pathAdvancedPattern, pathSuffix, mimeType
     */
    private fun intentFilterSignature(filter: Element): String {
        val parts = mutableListOf<String>()
        fun attr(e: Element, localName: String): String =
            e.getAttributeNS(ANDROID_NS, localName).ifBlank { e.getAttribute("android:$localName") }

        val actions = filter.getElementsByTagName("action")
        for (i in 0 until actions.length) {
            val e = actions.item(i) as? Element ?: continue
            parts.add("A=" + attr(e, "name"))
        }
        val cats = filter.getElementsByTagName("category")
        for (i in 0 until cats.length) {
            val e = cats.item(i) as? Element ?: continue
            parts.add("C=" + attr(e, "name"))
        }
        val data = filter.getElementsByTagName("data")
        for (i in 0 until data.length) {
            val e = data.item(i) as? Element ?: continue
            val b = StringBuilder("D=")
            listOf(
                "scheme", "host", "port", "path", "pathPrefix", "pathPattern",
                "pathAdvancedPattern", "pathSuffix", "mimeType"
            ).forEach { name ->
                val v = attr(e, name)
                if (v.isNotBlank()) b.append("|").append(name).append(":").append(v)
            }
            parts.add(b.toString())
        }
        return parts.sorted().joinToString(";;")
    }

    private fun stripToolsG(root: Element) {
        try {
            val nodes = root.getElementsByTagNameNS(TOOLS_NS, "g")
            val list = mutableListOf<Node>()
            for (i in 0 until nodes.length) list.add(nodes.item(i))
            for (n in list) {
                val p = n.parentNode ?: continue
                while (n.firstChild != null) p.insertBefore(n.firstChild, n)
                p.removeChild(n)
            }
        } catch (_: Exception) { }
    }

    private fun mergeSdkVersions(
        appRoot: Element, libRoot: Element, warnings: MutableList<String>
    ) {
        val libSdk = findFirstChild(libRoot, "uses-sdk") ?: return
        val appSdk = findFirstChild(appRoot, "uses-sdk")
        val libMin = libSdk.getAttributeNS(ANDROID_NS, "minSdkVersion")
            .ifBlank { libSdk.getAttribute("android:minSdkVersion") }
        val libTarget = libSdk.getAttributeNS(ANDROID_NS, "targetSdkVersion")
            .ifBlank { libSdk.getAttribute("android:targetSdkVersion") }

        // FIX-25: app uses-sdk lib
        if (appSdk == null) {
            val newSdk = appRoot.ownerDocument.createElement("uses-sdk")
            if (libMin.isNotBlank()) {
                newSdk.setAttributeNS(ANDROID_NS, "android:minSdkVersion", libMin)
            }
            if (libTarget.isNotBlank()) {
                newSdk.setAttributeNS(ANDROID_NS, "android:targetSdkVersion", libTarget)
            }
            val app = findFirstChild(appRoot, "application")
            if (app != null) appRoot.insertBefore(newSdk, app)
            else appRoot.appendChild(newSdk)
            return
        }

        val appMin = appSdk.getAttributeNS(ANDROID_NS, "minSdkVersion")
            .ifBlank { appSdk.getAttribute("android:minSdkVersion") }
        val appMinI = appMin.toIntOrNull()
        val libMinI = libMin.toIntOrNull()

        // FIX-25: library minSdk warning (
        if (appMinI != null && libMinI != null && libMinI > appMinI) {
            warnings.add("Library requires minSdk $libMinI > app's $appMinI")
        }
    }

    private fun resolvePlaceholders(root: Element, values: Map<String, String>): Int {
        if (values.isEmpty()) return 0
        var count = 0
        val all = root.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val e = all.item(i) as? Element ?: continue
            val attrs = e.attributes ?: continue
            for (j in 0 until attrs.length) {
                val a = attrs.item(j) ?: continue
                val v = a.nodeValue ?: continue
                if (!v.contains("\${")) continue
                val newV = substitute(v, values)
                if (newV != v) { a.nodeValue = newV; count++ }
            }
        }
        for (i in 0 until all.length) {
            val e = all.item(i) as? Element ?: continue
            val ch = e.childNodes
            for (j in 0 until ch.length) {
                val t = ch.item(j)
                if (t.nodeType != Node.TEXT_NODE) continue
                val v = t.nodeValue ?: continue
                if (!v.contains("\${")) continue
                val newV = substitute(v, values)
                if (newV != v) { t.nodeValue = newV; count++ }
            }
        }
        return count
    }

    private fun substitute(text: String, values: Map<String, String>): String {
        var result = text
        for ((k, v) in values) result = result.replace("\${$k}", v)
        return result
    }
}
