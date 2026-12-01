package com.codebloom.androidstudio.domain.dependency

// [MM_V1_EXPORTED_ENFORCER]
import com.codebloom.androidstudio.common.logger.FileLogger
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * ExportedAttributeEnforcer — Android 12 (API 31)
 * PackageManager intent-filter
 * android:exported
 *   INSTALL_PARSE_FAILED_MANIFEST_MALFORMED
 * enforcer intent-filter
 * exported exported="true"
 * API 31).
 * exported=false permission-protected)
 */
object ExportedAttributeEnforcer {

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private val COMPONENT_TAGS = listOf(
        "activity", "activity-alias", "service", "receiver", "provider"
    )

    data class Result(
        val fixedCount: Int = 0,
        val touched: List<String> = emptyList()
    )

    fun enforce(doc: Document): Result {
        val root = doc.documentElement ?: return Result()
        val touched = mutableListOf<String>()

        for (tag in COMPONENT_TAGS) {
            val nodes = root.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val e = nodes.item(i) as? Element ?: continue

                // set
                if (e.hasAttributeNS(ANDROID_NS, "exported")) continue
                if (e.hasAttribute("android:exported")) continue

                // intent-filter exported
                val hasFilter = e.getElementsByTagName("intent-filter").length > 0
                if (!hasFilter) continue

                try {
                    e.setAttributeNS(ANDROID_NS, "android:exported", "true")
                    val name = e.getAttributeNS(ANDROID_NS, "name")
                        .ifBlank { e.getAttribute("android:name") }
                        .ifBlank { "?" }
                    touched.add("$tag:$name")
                } catch (_: Exception) { }
            }
        }

        if (touched.isNotEmpty()) {
            FileLogger.log("ExportedAttributeEnforcer: fixed ${touched.size} component(s)")
        }
        return Result(touched.size, touched)
    }
}
