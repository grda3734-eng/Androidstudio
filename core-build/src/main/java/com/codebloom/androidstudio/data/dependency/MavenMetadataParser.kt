package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.common.logger.FileLogger
import org.w3c.dom.Element
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

/**
 * Parser maven-metadata.xml
 * resolve dynamic versions
 *   - LATEST / RELEASE
 * - 1.+ (1.x.x)
 * - [1.0, 2.0) (
 *   <metadata>
 *     <groupId>...</groupId>
 *     <artifactId>...</artifactId>
 *     <versioning>
 *       <latest>1.5.0</latest>
 *       <release>1.5.0</release>
 *       <versions>
 *         <version>1.0.0</version>
 *         <version>1.1.0</version>
 *         ...
 *       </versions>
 *       <lastUpdated>20250101000000</lastUpdated>
 *     </versioning>
 *   </metadata>
 */
class MavenMetadataParser {

    data class Metadata(
        val groupId: String,
        val artifactId: String,
        val latest: String?,
        val release: String?,
        val versions: List<String>,
        val lastUpdated: String?
    )

    fun parse(xml: String): Metadata? = try {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isIgnoringElementContentWhitespace = true
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        val doc = builder.parse(InputSource(StringReader(xml)))
        val root = doc.documentElement

        Metadata(
            groupId = getText(root, "groupId") ?: "",
            artifactId = getText(root, "artifactId") ?: "",
            latest = getVersioningTag(root, "latest"),
            release = getVersioningTag(root, "release"),
            versions = extractVersions(root),
            lastUpdated = getVersioningTag(root, "lastUpdated")
        )
    } catch (e: Exception) {
        FileLogger.log("Metadata parse error: ${e.message}")
        null
    }

    private fun getText(parent: Element, tag: String): String? {
        val nodes = parent.getElementsByTagName(tag)
        if (nodes.length == 0) return null
        return nodes.item(0).textContent?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun getVersioningTag(root: Element, tag: String): String? {
        val versioning = findChild(root, "versioning") ?: return null
        return getText(versioning, tag)
    }

    private fun extractVersions(root: Element): List<String> {
        val versioning = findChild(root, "versioning") ?: return emptyList()
        val versionsNode = findChild(versioning, "versions") ?: return emptyList()
        val result = mutableListOf<String>()
        val children = versionsNode.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element && n.tagName == "version") {
                val v = n.textContent?.trim()
                if (!v.isNullOrBlank()) result.add(v)
            }
        }
        return result
    }

    private fun findChild(parent: Element, tag: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element && n.tagName == tag) return n
        }
        return null
    }
}
