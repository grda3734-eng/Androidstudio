package com.codebloom.androidstudio.ui.screen.editor


import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.build.BuildPreflightCheck
import com.codebloom.androidstudio.domain.model.BuildVariant
import com.codebloom.androidstudio.service.BuildService
import com.codebloom.androidstudio.ui.screen.editor.problems.ErrorConsoleV3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date

internal fun EditorViewModel.startBuild(variant: BuildVariant = BuildVariant.DEBUG) {
    if (_state.value.isBuilding) {
        appendLog(LogLevel.WARNING, "Build already in progress")
        return
    }
    if (_state.value.projectPath.isBlank()) {
        appendLog(LogLevel.ERROR, "No project loaded")
        return
    }

    val projectPath = _state.value.projectPath
    val projectName = _state.value.projectName

    _state.value = _state.value.copy(
        isBuilding = true,
        showBuildDialog = true,
        buildProgress = 0f,
        buildPhase = BuildPhase.PREPARING,
        buildStepLabel = "Running preflight check...",
        buildLog = emptyList(),
        problems = emptyList(),
        errorMessage = null,
        apkPath = null,
        buildSteps = emptyList(),
        showConsole = true,
        consoleTab = 0
    )

    scope.launch {
        appendLog(LogLevel.INFO, "═══ PRE-BUILD CHECKS ═══")
        appendLog(LogLevel.INFO, "Variant: ${variant.name}")

        val preflight = withContext(Dispatchers.IO) {
            try {
                val project = ServiceLocator.projectRepository.loadAll()
                    .find { it.path == projectPath }
                BuildPreflightCheck.check(ServiceLocator.context(), project, variant)
            } catch (e: Exception) {
                appendLog(LogLevel.ERROR, "Preflight crashed: ${e.message}")
                null
            }
        }

        if (preflight == null) {
            _state.value = _state.value.copy(
                isBuilding = false,
                showBuildDialog = false,
                buildPhase = BuildPhase.FAILED
            )
            return@launch
        }

        if (!preflight.canProceed) {
            appendLog(LogLevel.ERROR, "═══ PREFLIGHT FAILED ═══")
            preflight.errors.forEach { err -> appendLog(LogLevel.ERROR, "  • $err") }
            appendLog(LogLevel.INFO, "Fix the errors above and try again.")
            _state.value = _state.value.copy(
                isBuilding = false,
                showBuildDialog = false,
                buildPhase = BuildPhase.FAILED,
                showConsole = true,
                consoleTab = 0
            )
            return@launch
        }

        preflight.warnings.forEach { warn -> appendLog(LogLevel.WARNING, "  ⚠ $warn") }

        appendLog(LogLevel.SUCCESS, "✓ Preflight passed")
        appendLog(LogLevel.INFO, "Saving files before build...")
        saveAllBeforeBuild()

        appendLog(LogLevel.SUCCESS, "Starting build service...")
        try {
            BuildService.start(ServiceLocator.context(), projectPath, projectName, variant)
        } catch (e: Exception) {
            appendLog(LogLevel.ERROR, "Failed to start service: ${e.message}")
            _state.value = _state.value.copy(
                isBuilding = false,
                showBuildDialog = false,
                buildPhase = BuildPhase.FAILED
            )
        }
    }
}

internal fun EditorViewModel.cancelBuild() {
    val ctx = ServiceLocator.context()
    BuildService.cancel(ctx)
    _state.value = _state.value.copy(
        isBuilding = false, showBuildDialog = false,
        buildPhase = BuildPhase.CANCELLED
    )
    appendLog(LogLevel.WARNING, "Build cancelled")
}

internal fun EditorViewModel.closeBuildDialog() {
    _state.value = _state.value.copy(showBuildDialog = false)
}

internal fun EditorViewModel.clearLog() {
    _state.value = _state.value.copy(buildLog = emptyList(), problems = emptyList())
}

internal fun EditorViewModel.clearSteps() {
    _state.value = _state.value.copy(buildSteps = emptyList())
}

internal fun EditorViewModel.appendLog(level: LogLevel, message: String) {
    val now = timeFmt.format(Date())
    val lines = if (message.isBlank()) listOf("") else message.split("\n")
    val newEntries = lines.map { LogEntry(now, level, it) }
    val projectDir = File(_state.value.projectPath)
    // FIX-BUG01: use parseAll() — supports multi-line ECJ error blocks
    // (header line + "cannot find symbol" + caret). Line-by-line parse()
    // only saw the header and lost the actual message.
    val newProblems = ErrorConsoleV3.parseAll(message, projectDir)
    // FIX-12: atomic update
    _state.update { current ->
        val existing = current.problems.toHashSet()
        val filtered = newProblems.filter { existing.add(it) }
        current.copy(
            buildLog = current.buildLog + newEntries,
            problems = current.problems + filtered
        )
    }
}

internal fun EditorViewModel.launchInstalledApp() {
    val projectPath = _state.value.projectPath
    if (projectPath.isBlank()) {
        appendLog(LogLevel.WARNING, "No project loaded")
        return
    }
    val ctx = ServiceLocator.context()
    scope.launch {
        val pkg = withContext(Dispatchers.IO) { readPackageName(File(projectPath)) }
        if (pkg.isNullOrBlank()) {
            withContext(Dispatchers.Main) {
                Toast.makeText(ctx, "Package name not found", Toast.LENGTH_SHORT).show()
                appendLog(LogLevel.ERROR, "Package name not found in AndroidManifest.xml")
            }
            return@launch
        }
        val pm = ctx.packageManager
        var launchIntent = pm.getLaunchIntentForPackage(pkg)
        val isInstalled = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Exception) { false }

        if (launchIntent == null && isInstalled) {
            val queryIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setPackage(pkg)
            }
            val activities = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(queryIntent, PackageManager.ResolveInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(queryIntent, 0)
                }
            } catch (_: Exception) { emptyList() }
            val first = activities.firstOrNull()
            if (first != null) {
                launchIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    setClassName(first.activityInfo.packageName, first.activityInfo.name)
                }
            }
        }

        if (launchIntent == null) {
            val msg = if (!isInstalled) "Not installed: $pkg" else "No launcher activity: $pkg"
            withContext(Dispatchers.Main) {
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                appendLog(LogLevel.WARNING, msg)
            }
            return@launch
        }

        withContext(Dispatchers.Main) {
            try {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(launchIntent)
                appendLog(LogLevel.SUCCESS, "Launched: $pkg")
            } catch (e: Exception) {
                Toast.makeText(ctx, "Launch failed: ${e.message}", Toast.LENGTH_SHORT).show()
                appendLog(LogLevel.ERROR, "Launch failed: ${e.message}")
            }
        }
    }
}

internal fun EditorViewModel.findFirst(root: File, name: String): File? = try {
    root.walkTopDown().maxDepth(8).firstOrNull { it.isFile && it.name == name }
} catch (e: Exception) { null }

internal fun EditorViewModel.readPackageName(projectDir: File): String? = try {
    val appRel = "app"
    val manifest = File(projectDir, "$appRel/src/main/AndroidManifest.xml")
    if (!manifest.exists()) null else {
        val content = manifest.readText()
        Regex("""package\s*=\s*"([^"]+)"""").find(content)?.groupValues?.get(1)
    }
} catch (e: Exception) { null }


// FIX-FEATURE8-CONFLICT-DIALOG: user actions for pending conflicts
internal fun EditorViewModel.dismissConflicts() {
}
