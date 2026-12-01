package com.codebloom.androidstudio.domain.build.pipeline

import com.codebloom.androidstudio.common.logger.FileLogger
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/**
 * ViewBindingGenerator — generates Java binding classes from the res/layout directory.
 *
 * ═══ DESIGN PRINCIPLES (fail-safe, whitelist, blacklist) ═══
 *
 *  1. FAIL-SAFE: any error → skip that layout, continue. Never crashes
 *     the build. Worst case: user falls back to findViewById.
 *
 *  2. WHITELIST: only emit fields for known view types. Unknown tags
 *     (unless fully-qualified like "com.example.MyView") are silently
 *     skipped. A layout with only unknown tags still generates a class
 *     with just the `root` field — safe, no crash risk.
 *
 *  3. BLACKLIST: layouts containing <include>, <merge>, <fragment>,
 *     <ViewStub> are skipped entirely. These constructs break the
 *     1:1 ID-to-field mapping that view binding relies on.
 *
 *  4. Only res/layout/ (base dir) is scanned. Qualified dirs
 *     (layout-land/, layout-sw600dp/, ...) are ignored.
 *
 *  5. Java keyword escape: id="class" → class_.
 *
 *  6. Duplicate-name escape: id="root" → root_2.
 *
 *  7. No persistent cache: layouts are re-analyzed each build. Small
 *     cost (~5ms per layout), eliminates a whole class of stale-cache
 *     bugs. ECJ cache already covers the compile phase downstream.
 *
 * ═══ GENERATED OUTPUT SHAPE ═══
 *
 *   package <app>.databinding;
 *
 *   public final class ActivityMainBinding {
 *       public final LinearLayout root;
 *       public final TextView title;
 *       public final Button submitButton;
 *
 *       public static ActivityMainBinding inflate(LayoutInflater);
 *       public static ActivityMainBinding inflate(LayoutInflater, ViewGroup, boolean);
 *       public static ActivityMainBinding bind(View);
 *   }
 */
object ViewBindingGenerator {

    // ═══════════════════════════════════════════════════════════
    //  Data types
    // ═══════════════════════════════════════════════════════════

    data class Result(
        val success: Boolean,
        val generated: List<File>,
        val skippedCount: Int,
        val warnings: List<String>
    )

    /**
     * Describes a binding that WOULD be (or WAS) generated.
     * Returned by [listAvailableBindings] for UI consumption —
     * lets the app show "here are your available binding classes
     * and their full import paths" to the user.
     */
    data class BindingInfo(
        val layoutFileName: String,   // e.g. "activity_main.xml"
        val bindingClassName: String, // e.g. "ActivityMainBinding"
        val fullImportPath: String,   // e.g. "com.example.app.databinding.ActivityMainBinding"
        val supported: Boolean,       // false if layout has include/merge/fragment
        val skipReason: String? = null // e.g. "unsupported tag: include"
    )

    private data class FieldInfo(
        val fieldName: String,
        val fqType: String,
        val idName: String
    )

    private data class LayoutInfo(
        val bindingClassName: String,
        val layoutFileName: String,
        val layoutResName: String,
        val rootType: String,
        val fields: List<FieldInfo>
    )

    // ═══════════════════════════════════════════════════════════
    //  Tag tables
    // ═══════════════════════════════════════════════════════════

    private val KNOWN_TAGS: Map<String, String> = mapOf(
        // Layouts
        "LinearLayout" to "android.widget.LinearLayout",
        "RelativeLayout" to "android.widget.RelativeLayout",
        "FrameLayout" to "android.widget.FrameLayout",
        "AbsoluteLayout" to "android.widget.AbsoluteLayout",
        "GridLayout" to "android.widget.GridLayout",
        "TableLayout" to "android.widget.TableLayout",
        "TableRow" to "android.widget.TableRow",
        "ScrollView" to "android.widget.ScrollView",
        "HorizontalScrollView" to "android.widget.HorizontalScrollView",
        "ConstraintLayout" to "androidx.constraintlayout.widget.ConstraintLayout",
        "CoordinatorLayout" to "androidx.coordinatorlayout.widget.CoordinatorLayout",
        "DrawerLayout" to "androidx.drawerlayout.widget.DrawerLayout",
        "NestedScrollView" to "androidx.core.widget.NestedScrollView",
        // Text
        "TextView" to "android.widget.TextView",
        "EditText" to "android.widget.EditText",
        "AutoCompleteTextView" to "android.widget.AutoCompleteTextView",
        "MultiAutoCompleteTextView" to "android.widget.MultiAutoCompleteTextView",
        "TextInputLayout" to "com.google.android.material.textfield.TextInputLayout",
        "TextInputEditText" to "com.google.android.material.textfield.TextInputEditText",
        // Buttons
        "Button" to "android.widget.Button",
        "ImageButton" to "android.widget.ImageButton",
        "ToggleButton" to "android.widget.ToggleButton",
        "CheckBox" to "android.widget.CheckBox",
        "RadioButton" to "android.widget.RadioButton",
        "RadioGroup" to "android.widget.RadioGroup",
        "Switch" to "android.widget.Switch",
        "MaterialButton" to "com.google.android.material.button.MaterialButton",
        "FloatingActionButton" to "com.google.android.material.floatingactionbutton.FloatingActionButton",
        "Chip" to "com.google.android.material.chip.Chip",
        "ChipGroup" to "com.google.android.material.chip.ChipGroup",
        // Media
        "ImageView" to "android.widget.ImageView",
        "VideoView" to "android.widget.VideoView",
        "SurfaceView" to "android.view.SurfaceView",
        "TextureView" to "android.view.TextureView",
        "WebView" to "android.webkit.WebView",
        // Progress
        "ProgressBar" to "android.widget.ProgressBar",
        "SeekBar" to "android.widget.SeekBar",
        "RatingBar" to "android.widget.RatingBar",
        // Lists
        "ListView" to "android.widget.ListView",
        "GridView" to "android.widget.GridView",
        "Spinner" to "android.widget.Spinner",
        "ExpandableListView" to "android.widget.ExpandableListView",
        "RecyclerView" to "androidx.recyclerview.widget.RecyclerView",
        "ViewPager" to "androidx.viewpager.widget.ViewPager",
        "ViewPager2" to "androidx.viewpager2.widget.ViewPager2",
        // Structure
        "View" to "android.view.View",
        "ViewGroup" to "android.view.ViewGroup",
        "Space" to "android.widget.Space",
        "SwipeRefreshLayout" to "androidx.swiperefreshlayout.widget.SwipeRefreshLayout",
        "CardView" to "androidx.cardview.widget.CardView",
        "MaterialCardView" to "com.google.android.material.card.MaterialCardView",
        "Toolbar" to "androidx.appcompat.widget.Toolbar",
        "AppBarLayout" to "com.google.android.material.appbar.AppBarLayout",
        "BottomNavigationView" to "com.google.android.material.bottomnavigation.BottomNavigationView",
        "NavigationView" to "com.google.android.material.navigation.NavigationView",
        "TabLayout" to "com.google.android.material.tabs.TabLayout"
    )

    private val UNSUPPORTED_TAGS = setOf(
        "include", "merge", "fragment", "ViewStub",
        "requestFocus", "tag"
    )

    private val JAVA_KEYWORDS = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch",
        "char", "class", "const", "continue", "default", "do", "double",
        "else", "enum", "extends", "final", "finally", "float", "for",
        "goto", "if", "implements", "import", "instanceof", "int",
        "interface", "long", "native", "new", "package", "private",
        "protected", "public", "return", "short", "static", "strictfp",
        "super", "switch", "synchronized", "this", "throw", "throws",
        "transient", "try", "void", "volatile", "while",
        "true", "false", "null"
    )

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    // ═══════════════════════════════════════════════════════════
    //  Public API
    // ═══════════════════════════════════════════════════════════

    // ═══════════════════════════════════════════════════════════
    //  Discovery API — for UI display
    // ═══════════════════════════════════════════════════════════

    /**
     * Lists every layout file in `res/layout/` along with the binding
     * class it would generate. Does NOT write any files — safe to call
     * from the UI thread (via Dispatchers.IO) at any time.
     *
     * @param projectRoot absolute path to the project directory
     * @param appPackage   the app's package name (e.g. "com.example.app")
     */
    fun listAvailableBindings(
        projectRoot: File,
        appPackage: String
    ): List<BindingInfo> {
        return try {
            if (appPackage.isBlank()) return emptyList()
            val layoutDir = File(projectRoot, "app/src/main/res/layout")
            if (!layoutDir.exists() || !layoutDir.isDirectory) return emptyList()
            val layoutFiles = layoutDir.listFiles { f ->
                f.isFile && f.name.endsWith(".xml")
            }?.sortedBy { it.name } ?: emptyList()
            layoutFiles.mapNotNull { f ->
                try {
                    val bindingClassName = layoutFileNameToBindingClass(f.name)
                    val fullImportPath = "$appPackage.databinding.$bindingClassName"
                    val analyzed = analyzeLayout(f, appPackage)
                    if (analyzed != null) {
                        BindingInfo(
                            layoutFileName = f.name,
                            bindingClassName = bindingClassName,
                            fullImportPath = fullImportPath,
                            supported = true
                        )
                    } else {
                        // Figure out WHY it was rejected
                        val reason = try {
                            val doc = parseXml(f.readText())
                            val root = doc?.documentElement
                            if (root == null) "parse error"
                            else if (containsUnsupportedTag(root)) {
                                val bad = mutableSetOf<String>()
                                walkElements(root) { e ->
                                    if (e.tagName in UNSUPPORTED_TAGS) bad.add(e.tagName)
                                }
                                "unsupported tag: ${bad.joinToString(",")}"
                            } else "unknown root type"
                        } catch (_: Exception) { "parse error" }
                        BindingInfo(
                            layoutFileName = f.name,
                            bindingClassName = bindingClassName,
                            fullImportPath = fullImportPath,
                            supported = false,
                            skipReason = reason
                        )
                    }
                } catch (_: Exception) { null }
            }
        } catch (_: Exception) { emptyList() }
    }

    fun generate(layoutDir: File, packageName: String, genDir: File): Result {
        val warnings = mutableListOf<String>()
        val generated = mutableListOf<File>()
        var skipped = 0

        try {
            if (!layoutDir.exists() || !layoutDir.isDirectory) {
                return Result(true, emptyList(), 0,
                    listOf("No layout directory at ${layoutDir.absolutePath}"))
            }
            if (packageName.isBlank()) {
                return Result(false, emptyList(), 0, listOf("Empty package name"))
            }

            val layoutFiles = layoutDir.listFiles { f -> f.isFile && f.name.endsWith(".xml") }
                ?.sortedBy { it.name } ?: emptyList()

            if (layoutFiles.isEmpty()) {
                return Result(true, emptyList(), 0, emptyList())
            }

            val bindingPackage = "$packageName.databinding"
            val outDir = File(genDir, bindingPackage.replace('.', '/')).apply { mkdirs() }

            for (layoutFile in layoutFiles) {
                try {
                    val info = analyzeLayout(layoutFile, packageName)
                    if (info == null) {
                        skipped++
                        warnings.add("Skipped ${layoutFile.name} (unsupported or invalid)")
                        continue
                    }
                    val bindingFile = writeBindingClass(info, bindingPackage, packageName, outDir)
                    if (bindingFile != null) {
                        generated.add(bindingFile)
                        FileLogger.log("ViewBinding: generated ${info.bindingClassName} from ${layoutFile.name}")
                    } else {
                        skipped++
                        warnings.add("Write failed: ${info.bindingClassName}")
                    }
                } catch (e: Exception) {
                    skipped++
                    warnings.add("Error on ${layoutFile.name}: ${e.message}")
                    FileLogger.logError("ViewBinding: ${layoutFile.name}", e)
                }
            }
        } catch (t: Throwable) {
            FileLogger.logError("ViewBinding: generate() crashed", t)
            return Result(false, generated, skipped, warnings + "Crashed: ${t.message}")
        }

        return Result(true, generated, skipped, warnings)
    }

    // ═══════════════════════════════════════════════════════════
    //  Analysis
    // ═══════════════════════════════════════════════════════════

    private fun analyzeLayout(layoutFile: File, appPackage: String): LayoutInfo? {
        val content = try { layoutFile.readText() } catch (e: Exception) {
            FileLogger.log("ViewBinding: read fail ${layoutFile.name}: ${e.message}")
            return null
        }
        val doc = parseXml(content) ?: return null
        val root = doc.documentElement ?: return null

        if (containsUnsupportedTag(root)) {
            FileLogger.log("ViewBinding: skip ${layoutFile.name} (unsupported tag)")
            return null
        }

        val rootType: String = resolveTagType(root) ?: run {
            FileLogger.log("ViewBinding: skip ${layoutFile.name} (unknown root '${root.tagName}')")
            return null
        }

        val bindingClassName = layoutFileNameToBindingClass(layoutFile.name)
        val layoutResName = layoutFile.name.removeSuffix(".xml")

        val fields = mutableListOf<FieldInfo>()
        val usedFieldNames = mutableSetOf("root")

        walkElements(root) { elem ->
            val idAttr = try {
                elem.getAttributeNS(ANDROID_NS, "id")
                    .ifBlank { elem.getAttribute("android:id") }
            } catch (_: Exception) { "" }

            if (!idAttr.startsWith("@+id/")) return@walkElements
            val idName = idAttr.removePrefix("@+id/").trim()
            if (idName.isBlank()) return@walkElements
            if (!idName.matches(Regex("^[A-Za-z_][A-Za-z0-9_]*$"))) return@walkElements

            val fqType = resolveTagType(elem) ?: return@walkElements
            val fieldName = toFieldName(idName, usedFieldNames)
            usedFieldNames.add(fieldName)
            fields.add(FieldInfo(fieldName, fqType, idName))
        }

        return LayoutInfo(bindingClassName, layoutFile.name, layoutResName, rootType, fields)
    }

    private fun containsUnsupportedTag(root: Element): Boolean {
        var found = false
        walkElements(root) { elem ->
            if (elem.tagName in UNSUPPORTED_TAGS) found = true
        }
        return found
    }

    private fun walkElements(root: Element, visit: (Element) -> Unit) {
        visit(root)
        val children = root.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child is Element) walkElements(child, visit)
        }
    }

    private fun resolveTagType(elem: Element): String? {
        val tag = elem.tagName ?: return null
        if (tag == "view") {
            return elem.getAttribute("class").takeIf { it.isNotBlank() }
        }
        KNOWN_TAGS[tag]?.let { return it }
        if (tag.contains(".")) return tag
        return null
    }

    private fun layoutFileNameToBindingClass(fileName: String): String {
        val base = fileName.removeSuffix(".xml")
        val parts = base.split("_").filter { it.isNotBlank() }
        return parts.joinToString("") { it.replaceFirstChar { c -> c.uppercaseChar() } } + "Binding"
    }

    private fun toFieldName(idName: String, used: Set<String>): String {
        val parts = idName.split("_").filter { it.isNotBlank() }
        val sb = StringBuilder()
        if (parts.isNotEmpty()) {
            sb.append(parts[0])
            for (i in 1 until parts.size) {
                sb.append(parts[i].replaceFirstChar { c -> c.uppercaseChar() })
            }
        }
        var name = sb.toString().replace(Regex("[^A-Za-z0-9_]"), "_")
        if (name.isEmpty() || name[0].isDigit()) name = "_$name"
        if (name in JAVA_KEYWORDS) name = "${name}_"
        var finalName = name
        var suffix = 2
        while (finalName in used) { finalName = "${name}_$suffix"; suffix++ }
        return finalName
    }

    private fun parseXml(content: String): Document? = try {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isIgnoringElementContentWhitespace = true
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        builder.parse(InputSource(StringReader(content)))
    } catch (e: Exception) {
        FileLogger.log("ViewBinding: XML parse fail: ${e.message}")
        null
    }

    // ═══════════════════════════════════════════════════════════
    //  Write
    // ═══════════════════════════════════════════════════════════

    private fun writeBindingClass(
        info: LayoutInfo,
        bindingPackage: String,
        appPackage: String,
        outDir: File
    ): File? {
        return try {
            val sb = StringBuilder()
            sb.appendLine("/* AUTO-GENERATED by ViewBindingGenerator */")
            sb.appendLine("/* DO NOT EDIT - regenerated on every build */")
            sb.appendLine("package $bindingPackage;")
            sb.appendLine()

            val rootSimple = info.rootType.substringAfterLast('.')

            val imports = linkedSetOf<String>()
            imports.add("android.view.LayoutInflater")
            imports.add("android.view.View")
            imports.add("android.view.ViewGroup")
            imports.add("$appPackage.R")
            for (f in info.fields) {
                if (f.fqType.contains(".")) imports.add(f.fqType)
            }
            if (info.rootType.contains(".")) imports.add(info.rootType)

            for (imp in imports) {
                if (imp == "$bindingPackage.$rootSimple") continue
                sb.appendLine("import $imp;")
            }
            sb.appendLine()

            sb.appendLine("public final class ${info.bindingClassName} {")
            sb.appendLine()
            sb.appendLine("    public final $rootSimple root;")
            for (f in info.fields) {
                sb.appendLine("    public final ${f.fqType.substringAfterLast('.')} ${f.fieldName};")
            }
            sb.appendLine()

            sb.append("    private ${info.bindingClassName}(")
            sb.append("$rootSimple root")
            for (f in info.fields) {
                sb.append(", ${f.fqType.substringAfterLast('.')} ${f.fieldName}")
            }
            sb.appendLine(") {")
            sb.appendLine("        this.root = root;")
            for (f in info.fields) {
                sb.appendLine("        this.${f.fieldName} = ${f.fieldName};")
            }
            sb.appendLine("    }")
            sb.appendLine()

            sb.appendLine("    public static ${info.bindingClassName} inflate(LayoutInflater inflater) {")
            sb.appendLine("        return inflate(inflater, null, false);")
            sb.appendLine("    }")
            sb.appendLine()

            sb.appendLine("    public static ${info.bindingClassName} inflate(LayoutInflater inflater, ViewGroup parent, boolean attachToParent) {")
            sb.appendLine("        View root = inflater.inflate(R.layout.${info.layoutResName}, parent, attachToParent);")
            sb.appendLine("        return bind(root);")
            sb.appendLine("    }")
            sb.appendLine()

            sb.appendLine("    public static ${info.bindingClassName} bind(View root) {")
            sb.appendLine("        if (root == null) throw new NullPointerException(\"ViewBinding: root is null\");")
            sb.appendLine("        $rootSimple rootReal = ($rootSimple) root;")
            for (f in info.fields) {
                val simple = f.fqType.substringAfterLast('.')
                sb.appendLine("        $simple ${f.fieldName} = ($simple) root.findViewById(R.id.${f.idName});")
                sb.appendLine("        if (${f.fieldName} == null) throw new NullPointerException(\"ViewBinding: missing view R.id.${f.idName}\");")
            }
            sb.append("        return new ${info.bindingClassName}(")
            sb.append("rootReal")
            for (f in info.fields) {
                sb.append(", ${f.fieldName}")
            }
            sb.appendLine(");")
            sb.appendLine("    }")
            sb.appendLine("}")

            val outFile = File(outDir, "${info.bindingClassName}.java")
            outFile.writeText(sb.toString())
            outFile
        } catch (e: Exception) {
            FileLogger.logError("ViewBinding: write fail ${info.bindingClassName}", e)
            null
        }
    }
}
