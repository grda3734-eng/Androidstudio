package com.codebloom.androidstudio.ui.screen.editor.problems

import com.codebloom.androidstudio.ui.screen.editor.ProblemItem
import java.io.File

/**
 * AutoFixSuggester — rule-based)
 */
object AutoFixSuggester {

    data class FixSuggestion(
        val title: String,
        val description: String,
        val kind: Kind = Kind.INFO,
        val action: FixAction? = null
    )

    enum class Kind { INFO, ADD_LINE, OPEN_SETTINGS, CLEAN_BUILD }

    sealed interface FixAction {
        data class AddLine(
            val file: String,
            val line: String,
            val beforeEndTag: String? = null
        ) : FixAction
        data class OpenSettings(val action: String) : FixAction
        data object CleanBuild : FixAction
    }

    fun suggest(problem: ProblemItem, projectRoot: File?): List<FixSuggestion> {
        val out = mutableListOf<FixSuggestion>()
        val msg = problem.message.lowercase()

        // Resource not found
        if (msg.contains("resource") && (msg.contains("not found") || msg.contains("not found."))) {
            val match = Regex(
                """resource\s+(?:string|color|drawable|layout|id|style|attr)/(\w+)""",
                RegexOption.IGNORE_CASE
            ).find(problem.message)
            val name = match?.groupValues?.get(1)
            if (name != null) {
                out.add(FixSuggestion(
                    title = "Add missing resource '$name'",
                    description = "Resource '$name' is referenced but not defined. " +
                            "Add it to res/values/strings.xml (or colors/drawables).",
                    kind = Kind.ADD_LINE,
                    action = FixAction.AddLine(
                        file = "app/src/main/res/values/strings.xml",
                        line = """    <string name="$name">$name</string>""",
                        beforeEndTag = "</resources>"
                    )
                ))
            } else {
                out.add(FixSuggestion(
                    title = "Define the missing resource",
                    description = "The referenced resource doesn't exist. " +
                            "Define it in res/values/ *.xml or fix the typo."
                ))
            }
        }

        // Symbol not found
        if (msg.contains("cannot find symbol")) {
            out.add(FixSuggestion(
                title = "Missing symbol",
                description = "Common causes:\n" +
                        "• Missing import statement\n" +
                        "• Missing dependency in Project Settings\n" +
                        "• Typo in the name"
            ))
        }

        // SDK mismatch
        if (msg.contains("minsdk") || msg.contains("targetsdk") ||
            msg.contains("compile sdk") || msg.contains("requires sdk")) {
            out.add(FixSuggestion(
                title = "Adjust SDK versions",
                description = "A library requires a newer SDK than what this project targets. " +
                        "Open Project Settings and increase minSdk/targetSdk."
            ))
        }

        // Unknown sources
        if (msg.contains("unknown sources") || msg.contains("unknown_sources")) {
            out.add(FixSuggestion(
                title = "Grant install permission",
                description = "Open Settings → Apps → Android Studio → Install unknown apps",
                kind = Kind.OPEN_SETTINGS,
                action = FixAction.OpenSettings("ACTION_MANAGE_UNKNOWN_APP_SOURCES")
            ))
        }

        // Play Protect
        if (msg.contains("play protect") || msg.contains("blocked by play")) {
            out.add(FixSuggestion(
                title = "Disable Play Protect temporarily",
                description = "Play Store → Menu → Play Protect → Settings → Turn off",
                kind = Kind.OPEN_SETTINGS,
                action = FixAction.OpenSettings("OPEN_PLAY_STORE")
            ))
        }

        // Duplicate class
        if (msg.contains("defined multiple times") || msg.contains("duplicate class")) {
            out.add(FixSuggestion(
                title = "Exclude duplicate dependency",
                description = "Use CapabilityResolver or manually exclude one of the duplicates " +
                        "in Project Settings → Dependencies."
            ))
        }

        // Manifest merger conflict
        if (msg.contains("manifest merger") ||
            (msg.contains("attribute") && msg.contains("conflict"))) {
            out.add(FixSuggestion(
                title = "Add tools:replace",
                description = "Add tools:replace=\"android:attrName\" to your AndroidManifest.xml " +
                        "element to override the library value."
            ))
        }

        // R.java issues
        if (msg.contains("cannot find r.java") || msg.contains("r.java") ||
            msg.contains("r does not exist") || msg.contains("cannot resolve symbol 'r'")) {
            out.add(FixSuggestion(
                title = "Clean and rebuild",
                description = "R.java may be stale. Cleaning build directory usually fixes this.",
                kind = Kind.CLEAN_BUILD,
                action = FixAction.CleanBuild
            ))
        }

        // Syntax errors
        if (msg.contains("unclosed string literal") ||
            msg.contains("';' expected") ||
            msg.contains("illegal start of expression")) {
            out.add(FixSuggestion(
                title = "Syntax error",
                description = "Check the indicated line for missing semicolons, brackets, or quotes."
            ))
        }

        // Cache corrupt
        if (msg.contains("cache") && msg.contains("corrupt")) {
            out.add(FixSuggestion(
                title = "Clear build cache",
                description = "Build cache appears corrupt. Clearing it and rebuilding may fix the issue.",
                kind = Kind.CLEAN_BUILD,
                action = FixAction.CleanBuild
            ))
        }

        return out
    }
}
