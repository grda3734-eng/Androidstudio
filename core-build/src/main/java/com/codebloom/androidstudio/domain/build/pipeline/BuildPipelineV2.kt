// STEP_TIMING_V1
// GRADLE_STYLE_TASK_NAMES
package com.codebloom.androidstudio.domain.build.pipeline

import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.data.dependency.AarExtractor
import com.codebloom.androidstudio.data.dependency.ArtifactDownloader
import com.codebloom.androidstudio.data.dependency.GraphResolver
import com.codebloom.androidstudio.data.dependency.AssetsMerger
import com.codebloom.androidstudio.data.dependency.LibraryRGeneratorV3
import com.codebloom.androidstudio.data.dependency.NativeLibsPacker
import com.codebloom.androidstudio.data.dependency.ProguardRulesIntegrator
import com.codebloom.androidstudio.data.dependency.ResourceQualifierMerger
import com.codebloom.androidstudio.data.dependency.StyleThemeMerger
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.domain.build.BuildEnvironment
import com.codebloom.androidstudio.domain.build.MemoryGuard
import com.codebloom.androidstudio.domain.build.cache.BuildCache
import com.codebloom.androidstudio.domain.build.cache.CleanDecision
import com.codebloom.androidstudio.domain.build.cache.SmartClean
import com.codebloom.androidstudio.domain.build.incremental.IncrementalDexCompiler
import com.codebloom.androidstudio.domain.build.incremental.IncrementalResourceCompiler
import com.codebloom.androidstudio.domain.dependency.ArtifactType
import com.codebloom.androidstudio.domain.dependency.ManifestMergerV2
import com.codebloom.androidstudio.domain.dependency.VersionConflict
import com.codebloom.androidstudio.toolchain.aapt2.Aapt2ErrorParser
import com.codebloom.androidstudio.toolchain.aapt2.Aapt2Wrapper
import com.codebloom.androidstudio.toolchain.apksigner.ApkSigner
import com.codebloom.androidstudio.toolchain.ecj.EcjCompiler
import com.codebloom.androidstudio.toolchain.d8.DesugarConfig
import com.codebloom.androidstudio.toolchain.packaging.ApkPackager
import com.codebloom.androidstudio.toolchain.zipalign.ZipalignWrapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import com.codebloom.androidstudio.toolchain.d8.D8CompilerV2

/**
 * BuildPipelineV2 — استفاده از کامپوننت‌های جدید:
 *  - ManifestMergerV2 (tools:node, tools:replace)
 *  - LibraryRGeneratorV3 (R.java درست)
 *  - ResourceQualifierMerger + StyleThemeMerger
 *  - IncrementalResourceCompiler + IncrementalDexCompiler
 *  - ProguardRulesIntegrator
 *  - MemoryGuard قبل از مراحل سنگین
 */
class BuildPipelineV2(
    private val env: BuildEnvironment,
    private val listener: BuildListener,
    private val useCache: Boolean = true
) {
    interface BuildListener {
        fun onStep(step: Int, total: Int, label: String)
        fun onProgress(progress: Float)
        fun onLog(level: String, message: String)
    }

    sealed class BuildResult {
        data class Success(val apkPath: String) : BuildResult()
        data class Failure(val message: String, val step: String) : BuildResult()
    }

    // ═══════════════════════════════════════════════════
    //  GRADLE_STYLE_TASK_NAMES — naming convention
    // ═══════════════════════════════════════════════════

    /** prefix که همه‌ی تسک‌ها دارن. */
    private val taskPrefix: String get() = ":app:"

    /** suffix وابسته به variant. */
    private val variantSuffix: String get() = if (env.isRelease) "Release" else "Debug"

    /**
     * ساخت نام تسک به سبک Gradle.
     * @param base نام پایه بدون suffix (e.g. "prepareForBuild")
     */
    private fun task(base: String): String {
        // بعضی taskها suffix ندارن (مثل prepareForBuild)
        val noSuffix = setOf(
            "prepareForBuild",
            "createBuildDirs",
            "resolveDependenciesGraph",
            "downloadArtifacts",
            "extractAarFiles",
            "createRFile",
            "generateBuildConfig"
        )
        return if (base in noSuffix) {
            "$taskPrefix$base"
        } else {
            "$taskPrefix$base$variantSuffix"
        }
    }

    /**
     * ثبت زمان شروع یک مرحله.
     */
    private fun markStepStart(step: Int) {
        stepTimings[step] = System.currentTimeMillis()
    }

    /**
     * چاپ خلاصه‌ی زمان هر مرحله.
     */
    private fun printTimingSummary() {
        // FIX-50-CORRECT-TIMING: each step's duration is now computed from the
        // CURRENT step's start to the NEXT step's start (or build end).
        // The old code used "previous -> current" so each label showed the
        // PREVIOUS step's duration (off-by-one). Now labels match durations.
        if (stepTimings.isEmpty()) return

        listener.onLog("INFO", "═══ Build Timing Summary ═══")
        val sorted = stepTimings.entries.sortedBy { it.key }
        val stepNums = sorted.map { it.key }
        val startTimes = sorted.map { it.value }
        val endTime = System.currentTimeMillis()

        for (i in startTimes.indices) {
            val start = startTimes[i]
            val end = if (i + 1 < startTimes.size) startTimes[i + 1] else endTime
            val duration = (end - start).coerceAtLeast(0)
            val label = "Step ${stepNums[i]}"
            val bar = "█".repeat((duration / 100).coerceAtMost(40).toInt())
            listener.onLog("INFO", String.format("%-12s %6dms  %s", label, duration, bar))
        }

        val totalDuration = endTime - buildStartTime
        listener.onLog("INFO", "─────────────────────────────")
        listener.onLog("SUCCESS", String.format("Total build: %dms (%.2fs)", totalDuration, totalDuration / 1000.0))
    }

    // STEP_TIMING_V1
    private val stepTimings = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    private val buildStartTime = System.currentTimeMillis()
    // FIX-23: keep in sync with execute()
    private val totalSteps = 17
    private val cache = BuildCache(env.projectDir)

    // [CACHE_V1] isCacheEnabled helper
    private fun isCacheEnabled(): Boolean = try {
        com.codebloom.androidstudio.di.ServiceLocator.settingsRepository.buildCacheEnabled
    } catch (_: Throwable) { true }
    private val mergedResDir = File(env.buildDir, "merged-res-v2")
    private val mergedAssetsDir = File(env.buildDir, "merged-assets")
    private val resCacheDir = File(env.buildDir, "res-cache")
    private val dexCacheDir = File(env.buildDir, "dex-lib-cache")

    suspend fun execute(): BuildResult = withContext(Dispatchers.IO) {
        var step = "init"
        val start = System.currentTimeMillis()

        try {
            FileLogger.log("BUILD START V2")
            listener.onLog("INFO", "═══ Build Pipeline V2 ═══")
            listener.onLog("INFO", "  Variant: " + env.variant.name)

            step = "smart_clean"
            markStepStart(1)
            listener.onStep(1, totalSteps, task("prepareForBuild"))
            listener.onProgress(0.02f)
            runSmartClean()

            step = "prepare"
            markStepStart(2)
            listener.onStep(2, totalSteps, task("createBuildDirs"))
            listener.onProgress(0.04f)
            prepareBuildDirs()

            step = "resolve"
            markStepStart(3)
            listener.onStep(3, totalSteps, task("resolveDependenciesGraph"))
            listener.onProgress(0.08f)
            runResolveDependencies()?.let { return@withContext it }

            step = "download"
            markStepStart(4)
            listener.onStep(4, totalSteps, task("downloadArtifacts"))
            listener.onProgress(0.20f)
            runDownloadArtifacts()?.let { return@withContext it }

            step = "extract_aars"
            markStepStart(5)
            listener.onStep(5, totalSteps, task("prepareLibraries"))
            listener.onProgress(0.35f)
            runExtractAars()?.let { return@withContext it }

            step = "merge_resources"
            markStepStart(6)
            listener.onStep(6, totalSteps, task("mergeResources"))
            listener.onProgress(0.42f)
            runMergeResourcesV2()?.let { return@withContext it }

            step = "merge_assets"
            markStepStart(7)
            listener.onStep(7, totalSteps, task("mergeAssets"))
            listener.onProgress(0.46f)
            runMergeAssets()

            step = "merge_manifests"
            markStepStart(8)
            listener.onStep(8, totalSteps, task("processMainManifest"))
            listener.onProgress(0.50f)
            runMergeManifestsV2()?.let { return@withContext it }

            if (env.isRelease) {
                val autoRulesFile = File(env.buildDir, "auto-manifest-keep.pro")
                ManifestAutoKeepRulesGenerator.generate(env.effectiveManifest, autoRulesFile)
                if (autoRulesFile.exists() && autoRulesFile.length() > 50L) {
                    env.autoGeneratedRules = autoRulesFile
                    val lineCount = autoRulesFile.readLines().size
                    listener.onLog("INFO", "✓ Auto-generated keep rules ($lineCount lines)")
                } else {
                    // ═══ FAIL FAST ═══
                    // Without manifest rules, R8 strips emoji2/startup/lifecycle
                    // initializers, and the resulting APK crashes at startup.
                    // Better to fail the build than to ship a broken APK.
                    listener.onLog("ERROR", "═══ MANIFEST KEEP-RULES FAILED ═══")
                    listener.onLog("ERROR", "  auto-manifest-keep.pro not written or empty")
                    listener.onLog("ERROR", "  R8 would strip startup/emoji2 classes → APK would crash")
                    listener.onLog("ERROR", "  Check FileLogger for details")
                    return@withContext BuildResult.Failure(
                        "ManifestAutoKeepRulesGenerator failed — cannot safely build release APK. " +
                        "See build/auto-manifest-keep.pro generation error in logs.",
                        "manifest_keep_rules"
                    )
                }
            }

            step = "aapt2_compile"
            markStepStart(9)
            listener.onStep(9, totalSteps, task("compileResources"))
            listener.onProgress(0.56f)
            runAapt2CompileIncremental()?.let { return@withContext it }

            step = "aapt2_link"
            markStepStart(10)
            listener.onStep(10, totalSteps, task("linkResources"))
            listener.onProgress(0.62f)
            runAapt2Link()?.let { return@withContext it }

            step = "library_r"
            markStepStart(11)
            listener.onStep(11, totalSteps, task("generateRFile"))
            listener.onProgress(0.66f)
            runLibraryRV3()?.let { return@withContext it }

            step = "ecj"
            markStepStart(12)
            listener.onStep(12, totalSteps, task("compileJavaWithEcj"))
            listener.onProgress(0.72f)
            runEcj()?.let { return@withContext it }

            step = "d8"
            markStepStart(13)
            listener.onStep(13, totalSteps, task("dexBuilder"))
            listener.onProgress(0.80f)
            runD8Incremental()?.let { return@withContext it }

            step = "packaging"
            markStepStart(14)
            listener.onStep(14, totalSteps, task("packageApp"))
            listener.onProgress(0.86f)
            runPackaging()?.let { return@withContext it }

            step = "native_libs"
            markStepStart(15)
            listener.onStep(15, totalSteps, task("mergeNativeLibs"))
            listener.onProgress(0.90f)
            runNativeLibs()

            step = "zipalign"
            markStepStart(16)
            listener.onStep(16, totalSteps, task("zipalign"))
            listener.onProgress(0.94f)
            runZipAlign()?.let { return@withContext it }

            step = "sign"
            markStepStart(17)
            listener.onStep(17, totalSteps, task("sign"))
            listener.onProgress(0.98f)
            runSigning()?.let { return@withContext it }

            listener.onProgress(1.0f)
            val dur = System.currentTimeMillis() - start
            val variantLabel = if (env.isRelease) "RELEASE" else "DEBUG"
            try { printTimingSummary() } catch (_: Exception) { }
            listener.onLog("SUCCESS", "═══ BUILD SUCCESS [$variantLabel] (${dur/1000}s) ═══")
            BuildResult.Success(env.finalApk.absolutePath)
        } catch (e: Throwable) {
            FileLogger.logError("CRASH at $step", e)
            listener.onLog("ERROR", "Fatal in $step: ${e.message}")
            BuildResult.Failure("CRASH at $step: ${e.message}", step)
        }
    }

    private fun prepareBuildDirs() {
        // FIX-54-FAST-TRASH: deleteRecursively() of ~1100 files on FUSE
        // external storage takes ~10s (measured). renameTo() is atomic on
        // the same filesystem and instant. The actual delete runs on a
        // background thread and never blocks the build's critical path.
        val trashRoot = File(env.buildDir, ".trash")
        trashRoot.mkdirs()

        // [CACHE_V1] Non-destructive prepareBuildDirs
        // Do NOT delete intermediate outputs — that defeats incremental builds.
        // Each stage is responsible for its own cache invalidation.
        listOf(
            env.genDir,
            env.classesDir,
            env.dexDir,
            env.manifestMergeDir,
            mergedResDir,
            mergedAssetsDir,
            File(env.projectDir, "build/internal-aars"),
            File(env.projectDir, "build/internal-aars-extracted")
        ).forEach { dir -> dir.mkdirs() }

        // Background cleanup of previous trash (never blocks the build)
        try {
            val toDelete = trashRoot.listFiles()?.toList() ?: emptyList()
            if (toDelete.isNotEmpty()) {
                Thread {
                    toDelete.forEach { t ->
                        try { t.deleteRecursively() } catch (_: Exception) { }
                    }
                }.start()
            }
        } catch (_: Exception) { }

        // Persistent dirs: ensure they exist, don't wipe
        listOf(
            env.buildDir,
            env.outputDir,
            env.extractedAarsDir,
            resCacheDir,
            dexCacheDir
        ).forEach { it.mkdirs() }

        // FIX-BUG5-CLEANUP: remove orphan .tmp files (cancelled downloads)
        try {
            val cacheRoot = File(
                com.codebloom.androidstudio.di.ServiceLocator.context().filesDir,
                "deps-cache"
            )
            if (cacheRoot.exists()) {
                val cutoff = System.currentTimeMillis() - 24L * 3600 * 1000
                var deleted = 0
                cacheRoot.walkTopDown()
                    .filter { it.isFile
                        && (it.name.endsWith(".tmp") || it.name.startsWith(".dl-"))
                        && it.lastModified() < cutoff }
                    .forEach { if (it.delete()) deleted++ }
                if (deleted > 0) {
                    listener.onLog("INFO", "🧹 Cleaned $deleted orphan .tmp file(s)")
                }
            }
        } catch (e: Exception) {
            FileLogger.logError("cleanupTmp failed", e)
        }
    }

    private fun runSmartClean() {
        val decision = try { SmartClean(env.projectDir).decide(env) }
        catch (e: Exception) { CleanDecision.FirstBuild }
        when (decision) {
            is CleanDecision.FirstBuild -> fullClean()
            is CleanDecision.NotNeeded -> listener.onLog("SUCCESS", "Cache kept")
            is CleanDecision.Needed -> {
                for (r in decision.reasons) listener.onLog("WARNING", "- $r")
                fullClean()
            }
        }
    }

    private fun fullClean() {
        // FIX-BUG26: use a temp dir that is GUARANTEED to be outside env.buildDir.
        // If buildDir.parentFile == buildDir (impossible in practice but defensive),
        // the rename would place the temp inside buildDir which is then deleted
        // by deleteRecursively() below — silently losing the dex cache.
        val buildParent = env.buildDir.parentFile
        val isSafeParent = buildParent != null &&
                buildParent.absolutePath != env.buildDir.absolutePath &&
                !buildParent.absolutePath.startsWith(env.buildDir.absolutePath + File.separator)
        val safeTempRoot = if (isSafeParent) buildParent else {
            try {
                File(ServiceLocator.context().cacheDir, "build-clean-preserve").apply {
                    deleteRecursively(); mkdirs()
                }
            } catch (_: Exception) { null }
        }
        val preserve = listOf(File(env.buildDir, "dex-lib-cache"))
        val moved = mutableListOf<Pair<File, File>>()
        if (safeTempRoot != null) {
            for (c in preserve) {
                if (c.exists() && c.isDirectory) {
                    val temp = File(safeTempRoot, c.name + ".preserve-" + System.nanoTime())
                    if (c.renameTo(temp)) moved.add(temp to c)
                }
            }
        }

        env.buildDir.deleteRecursively()
        cache.clearAll()
        env.extractedAars.clear()
        env.libraryJars.clear()
        env.libraryClassesJars.clear()
        env.resolvedArtifacts = emptyList()
        env.availableGraph = null
        env.mergedManifest = null

        env.buildDir.mkdirs()
        for ((temp, original) in moved) {
            original.parentFile?.mkdirs()
            if (!temp.renameTo(original)) {
                try {
                    temp.copyRecursively(original, overwrite = true)
                    temp.deleteRecursively()
                } catch (_: Exception) { }
            }
        }
    }

    private suspend fun runResolveDependencies(): BuildResult.Failure? {
        val project = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ServiceLocator.projectRepository.loadAll()
                .find { it.path == env.projectDir.absolutePath }
        }
        // FIX-BUG10: check project null FIRST. Previously the empty-deps
        // check ran first and always exited early when project was null
        // (because requested = emptyList()), making the null check dead code
        // and silently treating a missing project.json as "no dependencies".
        if (project == null) {
            return BuildResult.Failure("Project record not found in repository", "resolve")
        }
        val requested = project.dependencies
        if (requested.isEmpty()) {
            listener.onLog("INFO", "No dependencies")
            return null
        }
        listener.onLog("INFO", "📦 Resolving ${requested.size} dep(s)...")

        val strategy = try {
            val s = ServiceLocator.settingsRepository.conflictStrategy
            if (s == "NEAREST_FIRST") GraphResolver.ConflictStrategy.NEAREST_FIRST
            else GraphResolver.ConflictStrategy.HIGHEST_WINS
        } catch (_: Exception) { GraphResolver.ConflictStrategy.HIGHEST_WINS }
        listener.onLog("INFO", "Conflict strategy: " + strategy.name)

        val outcome = try {
            ServiceLocator.cachedGraphResolver.resolve(
                project = project,
                repos = ServiceLocator.repositoryManager.all(),
                strategy = strategy,
                listener = object : GraphResolver.Listener {
                    override fun onPhase(phase: String) { listener.onLog("INFO", phase) }
                    override fun onProgress(current: Int, total: Int, item: String) {}
                    override fun onLog(level: String, message: String) { listener.onLog(level, message) }
                    override fun onConflict(conflict: VersionConflict) {
                        listener.onLog("WARNING", "⚠ ${conflict.artifactKey}: ${conflict.requestedVersion} → ${conflict.selectedVersion}")
                    }
                }
            )
        } catch (e: Exception) {
            return BuildResult.Failure("Graph resolve failed: ${e.message}", "resolve")
        }

        env.availableGraph = outcome.graph
        try {
            com.codebloom.androidstudio.data.dependency.DependencyGraphCache.put(
                env.projectDir.absolutePath, outcome.graph
            )
        } catch (_: Exception) { }
        listener.onLog("SUCCESS", "✓ Graph: ${outcome.graph.totalNodes} nodes (source=${outcome.source})")
        return null
    }


    private suspend fun runDownloadArtifacts(): BuildResult.Failure? {
        val graph = env.availableGraph ?: return null
        if (graph.nodes.isEmpty()) return null
        listener.onLog("INFO", "📥 Downloading ${graph.totalNodes}...")
        val downloader = ArtifactDownloader(
            ServiceLocator.dependencyCache,
            ServiceLocator.httpFetcher,
            ServiceLocator.repositoryManager,
            ServiceLocator.verificationMetadataFor(env.projectDir)
        )
        val artifacts = downloader.download(graph.nodes, object : ArtifactDownloader.Listener {
            override fun onProgress(current: Int, total: Int, artifact: String) {}
            override fun onLog(level: String, message: String) { listener.onLog(level, message) }
        })

        // FIX-BUG2-DOWNLOAD-FAIL: fail the build if any expected artifact is missing.
        // Without this, ECJ would fail later with cryptic "cannot find symbol".
        run {
            val expectedKeys = graph.nodes
                .filter { it.packaging != ArtifactType.POM && it.packaging != ArtifactType.UNKNOWN }
                .map { it.request.classifierKey }
                .toSet()
            val actualKeys = artifacts.map { it.request.classifierKey }.toSet()
            val missing = expectedKeys - actualKeys
            if (missing.isNotEmpty()) {
                val missingCoords = graph.nodes
                    .filter { it.request.classifierKey in missing }
                    .map { it.request.coordinate }
                listener.onLog("ERROR", "═══ DOWNLOAD INCOMPLETE ═══")
                listener.onLog("ERROR", "  Missing ${missing.size}/${expectedKeys.size} artifact(s):")
                missingCoords.take(20).forEach { listener.onLog("ERROR", "    ✗ $it") }
                if (missingCoords.size > 20) {
                    listener.onLog("ERROR", "    … (+${missingCoords.size - 20} more)")
                }
                return BuildResult.Failure(
                    "Download incomplete: ${missing.size}/${expectedKeys.size} artifacts failed. " +
                    "Check internet connection and repository availability, then retry.",
                    "download"
                )
            }
        }

        env.resolvedArtifacts = artifacts
        env.libraryJars.clear()
        env.libraryJars.addAll(artifacts
            .filter { it.type == ArtifactType.JAR }
            .filter { it.request.scope != com.codebloom.androidstudio.domain.dependency.Scope.PROVIDED }
            .map { it.file })

        // FIX-FEATURE9-PROVIDED-SCOPE: route PROVIDED scope to compile-only classpath
        env.providedJars.clear()
        env.providedJars.addAll(artifacts
            .filter { it.type == ArtifactType.JAR }
            .filter { it.request.scope == com.codebloom.androidstudio.domain.dependency.Scope.PROVIDED }
            .map { it.file })
        if (env.providedJars.isNotEmpty()) {
            listener.onLog("INFO",
                "Provided (compile-only): ${env.providedJars.size} jar(s)")
        }

        // Fix #6: DependencyLock integration
        try {
            val lock = ServiceLocator.dependencyLockFor(env.projectDir)
            val verify = lock.verify(artifacts)
            if (!verify.ok) {
                listener.onLog("WARNING", "Lock: ${verify.mismatches.size} mismatches, " +
                    "${verify.missing.size} missing, ${verify.newArtifacts.size} new")
            }
            lock.write(artifacts)
            listener.onLog("SUCCESS", "✓ Lock: ${artifacts.size} artifacts")
        } catch (e: Exception) {
            listener.onLog("WARNING", "Lock failed: ${e.message}")
        }

        listener.onLog("SUCCESS", "✓ ${artifacts.size} artifacts")
        return null
    }

    private suspend fun runExtractAars(): BuildResult.Failure? {
        // ═══════════════════════════════════════════════════════════
        //  این متد دو کار انجام می‌ده:
        //   ۱. استخراج AARهای خارجی (Maven)
        //   ۲. build ماژول‌های library داخلی + تزریق به env.extractedAars
        //
        //  چرا داخل یک متد؟ چون همه‌ی مراحل merge (Resource/Mani/Aas/R/etc)
        //  از env.extractedAars تغذیه می‌شن. پس فقط کافیه این لیست رو
        //  کامل کنیم — بقیه pipeline بدون تغییر کار می‌کنه.
        // ═══════════════════════════════════════════════════════════

        env.extractedAars.clear()
        env.libraryClassesJars.clear()

        // ─── ۱. AARهای خارجی ───
        // FIX-BUG08: PROVIDED AARs must be extracted for their classes.jar
        // (so ECJ sees them on classpath) but MUST NOT be merged into APK
        // resources/manifest/native. Approach: extract PROVIDED AARs separately
        // and put their classes.jar into env.providedJars (compile-only classpath
        // that D8 does NOT dex), instead of env.extractedAars / libraryClassesJars.
        val aarArtifacts = env.resolvedArtifacts
            .filter { it.type == ArtifactType.AAR }
        if (aarArtifacts.isNotEmpty()) {
            listener.onLog("INFO", "📦 Extracting ${aarArtifacts.size} external AAR(s)...")
            var n = 0
            var providedCount = 0
            for (a in aarArtifacts) {
                try {
                    val key = "${a.groupId}_${a.artifactId}_${a.version}"
                        .replace('.', '_').replace('-', '_')
                    val outDir = File(env.extractedAarsDir, key)
                    val r = AarExtractor.extract(a.file, outDir, key) ?: continue
                    val isProvided = a.request.scope == com.codebloom.androidstudio.domain.dependency.Scope.PROVIDED
                    if (isProvided) {
                        // PROVIDED AAR: classes.jar → compile-only classpath
                        r.classesJar?.let { env.providedJars.add(it) }
                        r.nestedJars.forEach { env.providedJars.add(it) }
                        providedCount++
                    } else {
                        env.extractedAars.add(r)
                        r.classesJar?.let { env.libraryClassesJars.add(it) }
                        r.nestedJars.forEach { env.libraryClassesJars.add(it) }
                        n++
                    }
                } catch (e: Exception) {
                    listener.onLog("WARNING", "Extract fail ${a.artifactId}: ${e.message}")
                }
            }
            listener.onLog("SUCCESS", "✓ Extracted $n AAR(s) ($providedCount provided)")
        } else {
            listener.onLog("INFO", "No external AARs")
        }

        // FIX-BUG5-CLEANUP: remove extracted-aars dirs from removed dependencies
        try {
            if (env.extractedAarsDir.exists()) {
                val currentKeys = env.extractedAars.map { it.key }.toSet()
                var deleted = 0
                env.extractedAarsDir.listFiles()?.forEach { dir ->
                    if (dir.isDirectory && dir.name !in currentKeys) {
                        if (dir.deleteRecursively()) deleted++
                    }
                }
                if (deleted > 0) {
                    listener.onLog("INFO", "🧹 Cleaned $deleted orphan AAR dir(s)")
                }
            }
        } catch (e: Exception) {
            FileLogger.logError("cleanupOrphanAars failed", e)
        }

        return null
    }

        private suspend fun runMergeResourcesV2(): BuildResult.Failure? {
        // [CACHE_V1-MERGE-RESOURCES-CHECK]
        val resMergeKey: String? = if (isCacheEnabled()) {
            try {
                val aarHashes = env.extractedAars.map { aar ->
                    val rd = aar.resDir
                    if (rd != null && rd.exists()) {
                        com.codebloom.androidstudio.domain.build.cache.ContentHasher.hashOfFiles(
                            rd.walkTopDown().filter { it.isFile }.toList()
                        )
                    } else "none:${aar.key}"
                }
                com.codebloom.androidstudio.domain.build.cache.CacheKeys.resourceMerge(env.resDir, aarHashes)
            } catch (_: Exception) { null }
        } else null

        if (resMergeKey != null) {
            val marker = File(mergedResDir, ".res-merge-key")
            val existing = if (marker.exists()) try { marker.readText().trim() } catch (_: Exception) { null } else null
            val hasFiles = mergedResDir.exists() && mergedResDir.listFiles()?.isNotEmpty() == true
            if (existing == resMergeKey && hasFiles) {
                listener.onLog("SUCCESS", "✓ Merged resources (cached)")
                return null
            }
        }

        listener.onLog("INFO", "🔀 Merging resources (V2)...")
        // FIX-20: force clean merged-res before merge
        try {
            if (mergedResDir.exists()) mergedResDir.deleteRecursively()
            mergedResDir.mkdirs()
        } catch (_: Exception) { }
        return try {
            val merger = ResourceQualifierMerger(env.buildDir)
            val result = merger.merge(env.resDir, env.extractedAars)
            listener.onLog("SUCCESS", "✓ Merged ${result.totalFiles} files")
            if (result.conflicts.isNotEmpty())
                listener.onLog("INFO", "${result.conflicts.size} conflicts resolved")
            listener.onLog("INFO", "Style merge handled by values merger (first-wins)")
            // FIX-BUG03: only write the merge cache key if NO warnings.
            // If any AAR failed to copy (ResourceQualifierMerger adds those to
            // `warnings`), we must NOT cache — otherwise the next build trusts
            // this partial merge and the broken AAR's resources stay missing
            // in every subsequent APK without any error surfacing.
            if (result.warnings.isNotEmpty()) {
                listener.onLog("WARNING",
                    "⚠ Resource merge had ${result.warnings.size} warning(s) — cache NOT written")
                result.warnings.take(5).forEach { w -> listener.onLog("WARNING", "  - $w") }
            } else if (resMergeKey != null) {
                try {
                    val marker = File(mergedResDir, ".res-merge-key")
                    marker.parentFile?.mkdirs()
                    marker.writeText(resMergeKey)
                } catch (_: Exception) { }
            }
            null
        } catch (e: Exception) {
            FileLogger.logError("Resource merge V2 failed", e)
            BuildResult.Failure("Resource merge: ${e.message}", "merge_resources")
        }
    }

    private suspend fun runMergeAssets() {
        try {
            // FIX-10: use appModule's real assets path, not hardcoded "app"
            val appAssets = env.appModuleAssetsDir
                .takeIf { it.exists() && it.isDirectory }
            val r = AssetsMerger.merge(appAssets, env.extractedAars, mergedAssetsDir)
            if (r.count > 0) listener.onLog("SUCCESS", "✓ Merged ${r.count} asset(s)")
        } catch (e: Exception) {
            listener.onLog("WARNING", "Assets merge: ${e.message}")
        }
    }

    private suspend fun runMergeManifestsV2(): BuildResult.Failure? {
        val libManifests = env.extractedAars.mapNotNull { it.manifest }.filter { it.exists() }
        if (libManifests.isEmpty()) {
            listener.onLog("INFO", "No library manifests — running merger to enforce manifest rules")
        }
        listener.onLog("INFO", "🔀 Merging ${libManifests.size} manifest(s) via V2...")
        val out = File(env.manifestMergeDir, "AndroidManifest-merged.xml")
        // [CACHE_V1-MANIFEST-MERGE-CHECK]
        val appPkg0 = readPackageFromManifest(env.manifest) ?: ""
        val placeholders0 = buildMap<String, String> {
            put("applicationId", appPkg0); put("packageName", appPkg0)
            put("minSdk", env.minSdk.toString()); put("targetSdk", env.targetSdk.toString())
        }
        val manifestKey: String? = if (isCacheEnabled()) {
            try {
                com.codebloom.androidstudio.domain.build.cache.CacheKeys.manifestMerge(
                    env.manifest, libManifests, placeholders0
                )
            } catch (_: Exception) { null }
        } else null
        if (manifestKey != null && out.exists()) {
            val marker = File(out.parentFile, ".merge-key")
            val existing = if (marker.exists()) try { marker.readText().trim() } catch (_: Exception) { null } else null
            if (existing == manifestKey) {
                env.mergedManifest = out
                listener.onLog("SUCCESS", "✓ Manifest merged (cached)")
                return null
            }
        }
        return try {
            val appPkg = readPackageFromManifest(env.manifest) ?: ""
            val placeholders = buildMap<String, String> {
                put("applicationId", appPkg)
                put("packageName", appPkg)
                put("minSdk", env.minSdk.toString())
                put("targetSdk", env.targetSdk.toString())
            }
            val result = ManifestMergerV2.merge(
                appManifest = env.manifest,
                libraryManifests = libManifests,
                outputFile = out,
                options = ManifestMergerV2.Options(placeholders = placeholders)
            )
            result.fold(
                onSuccess = { r ->
                    env.mergedManifest = r.outputFile
                    // [CACHE_V1-MANIFEST-MERGE-STORE]
                    if (manifestKey != null) {
                        try {
                            val marker = File(r.outputFile.parentFile, ".merge-key")
                            marker.parentFile?.mkdirs()
                            marker.writeText(manifestKey)
                        } catch (_: Exception) { }
                    }
                    listener.onLog("SUCCESS", "✓ Manifest merged (${r.stats.summary()})")
                    if (r.warnings.isNotEmpty())
                        for (w in r.warnings.take(5)) listener.onLog("WARNING", w)
                    null
                },
                onFailure = { e ->
                    BuildResult.Failure("Manifest merge: ${e.message}", "merge_manifests")
                }
            )
        } catch (e: Exception) {
            BuildResult.Failure("Manifest merge: ${e.message}", "merge_manifests")
        }
    }

    private suspend fun runAapt2CompileIncremental(): BuildResult.Failure? {
        if (!mergedResDir.exists()) {
            listener.onLog("WARNING", "merged-res missing")
            return null
        }
        // MemoryGuard
        if (!MemoryGuard.checkBeforeHeavyStep(ServiceLocator.context(), "aapt2_compile") { s ->
            listener.onLog("WARNING", "Memory: ${s.pretty()}")
        }) {
            return BuildResult.Failure("Memory too low for aapt2 compile", "aapt2_compile")
        }

        listener.onLog("INFO", "🎨 Compiling resources (incremental)...")
        val compiler = IncrementalResourceCompiler(env.aapt2, resCacheDir)
        // [CACHE_V1] AAR fingerprint via content hash — not mtime
        val aarFp = env.extractedAars.joinToString("|") { a ->
            val hash = try {
                com.codebloom.androidstudio.domain.build.cache.ContentHasher.sha256OfFile(a.originalFile)
            } catch (_: Exception) { "err" }
            "${a.key}:$hash"
        }
        val r = compiler.compile(mergedResDir, env.compiledResZip, aarFp)

        if (r.fromCache) {
            listener.onLog("SUCCESS", "✓ Resources from cache (${r.durationMs}ms)")
        } else {
            listener.onLog("INFO", "  compiled ${r.fileCount} files (${r.durationMs}ms)")
        }

        if (!r.success || Aapt2ErrorParser.hasErrors(r.output)) {
            val errors = Aapt2ErrorParser.parse(r.output).joinToString("\n")
            return BuildResult.Failure(
                errors.ifBlank { "aapt2 compile failed" }, "aapt2_compile"
            )
        }
        if (!r.fromCache) listener.onLog("SUCCESS", "✓ Resources compiled")
        return null
    }

    private suspend fun runAapt2Link(): BuildResult.Failure? {
        listener.onLog("INFO", "🔗 Linking...")

        val libResCount = env.extractedAars
            .mapNotNull { it.resDir }
            .filter { it.exists() }
            .sumOf { it.walkTopDown().filter { f -> f.isFile }.count() }
        if (libResCount > 0) {
            listener.onLog("INFO", "✓ ${libResCount} library resource file(s) merged")
        }

        // extraPackagesForAapt2: Generate R.java for libraries that need it at runtime
        // ═══ FIX-48b-MANIFEST-PACKAGE-EXTRA-PACKAGES ═══
        // The R class package of an AAR is its manifest "package=" attribute,
        // NOT its Maven groupId. Two libraries can share a groupId but produce
        // DIFFERENT R packages. Example:
        //   androidx.appcompat:appcompat            → R at androidx.appcompat
        //   androidx.appcompat:appcompat-resources  → R at androidx.appcompat.resources
        //   androidx.emoji2:emoji2                  → R at androidx.emoji2
        //   androidx.emoji2:emoji2-views-helper     → R at androidx.emoji2.viewshelper
        // Using groupId missed the dotted children, causing runtime
        // NoClassDefFoundError for <lib>.R$drawable / R$styleable.
        // Fix: read each extracted AAR's manifest package= and use it directly.
        val appPkgForExtra = try { readPackageFromManifest(env.manifest) } catch (_: Exception) { null }
        val aarRPackages = env.extractedAars.mapNotNull { aar ->
            try {
                aar.manifest?.takeIf { it.exists() }?.let { readPackageFromManifest(it) }
            } catch (_: Exception) { null }
        }
            .filter { !it.isNullOrBlank() && it != appPkgForExtra }
            .distinct()
        val extraPackages = (aarRPackages + listOf(
            "androidx.startup",
            "androidx.work",
            "com.google.android.gms.common"
        ))
            .filter { it.isNotBlank() }
            .distinct()
        listener.onLog(
            "INFO",
            "aapt2 --extra-packages (${extraPackages.size}): " +
                extraPackages.take(10).joinToString() +
                (if (extraPackages.size > 10) ", …" else "")
        )
        listener.onLog(
            "INFO",
            "  (${aarRPackages.size}/${env.extractedAars.size} AAR manifests contributed package=)"
        )
        // ═══ END FIX-48b ═══
        // [CACHE_V1-AAPT2-LINK-CHECK]
        val linkKey: String? = if (isCacheEnabled()) {
            try {
                com.codebloom.androidstudio.domain.build.cache.CacheKeys.aapt2Link(
                    env.compiledResZip, env.effectiveManifest, env.aapt2, env.androidJar,
                    env.minSdk, env.targetSdk, env.versionCode, env.versionName, extraPackages
                )
            } catch (_: Exception) { null }
        } else null
        if (linkKey != null && env.baseApk.exists() && env.baseApk.length() > 0) {
            val marker = File(env.buildDir, ".cache-keys/aapt2-link.key")
            val existing = if (marker.exists()) try { marker.readText().trim() } catch (_: Exception) { null } else null
            if (existing == linkKey) {
                listener.onLog("SUCCESS", "✓ Linked (cached)")
                return null
            }
        }
        val r = Aapt2Wrapper(env.aapt2).link(
            manifest = env.effectiveManifest,
            androidJar = env.androidJar,
            mergedResZip = env.compiledResZip,
            outApk = env.baseApk,
            genDir = env.genDir,
            minSdk = env.minSdk,
            targetSdk = env.targetSdk,
            versionCode = env.versionCode,
            versionName = env.versionName,
            extraPackages = extraPackages
        )
        if (!r.success || Aapt2ErrorParser.hasErrors(r.output)) {
            val errors = Aapt2ErrorParser.parse(r.output).joinToString("\n")
            return BuildResult.Failure(errors.ifBlank { "aapt2 link failed" }, "aapt2_link")
        }
        // [CACHE_V1-AAPT2-LINK-STORE]
        if (linkKey != null) {
            try {
                val marker = File(env.buildDir, ".cache-keys/aapt2-link.key")
                marker.parentFile?.mkdirs()
                marker.writeText(linkKey)
            } catch (_: Exception) { }
        }
        listener.onLog("SUCCESS", "✓ Linked")
        return null
    }

    private suspend fun runLibraryRV3(): BuildResult.Failure? {
        // ═══ FIX-49-DELEGATE-TO-AAPT2 ═══
        // aapt2 link --extra-packages generates R.java for every AAR groupId
        // (see FIX-48 in runAapt2Link). The old body here re-parsed R.txt with
        // a broken heuristic and silently failed on modern AARs (no package=
        // in manifest), leaking incomplete R.java into the APK.
        // This stub keeps the pipeline step visible in logs while doing nothing.
        listener.onLog("INFO", "Library R.java: delegated to aapt2 --extra-packages")
        return null
    }

    // ═══════════════════════════════════════════════════════════
    //  VIEW_BINDING_V1 — Generate ViewBinding classes (fail-safe)
    // ═══════════════════════════════════════════════════════════
    //
    //  Runs BETWEEN AAPT2 link (Step 10) and ECJ compile (Step 12).
    //  Writes .java files into env.genDir under <pkg>.databinding/,
    //  which ECJ then compiles together with user code + R.java.
    //
    //  When env.viewBindingEnabled == false: cleans up any previously
    //  generated binding classes (so disabling the feature removes them).
    //
    //  NEVER fails the build. Worst case: generation throws, we log a
    //  warning, and the user falls back to findViewById.
    private fun runGenerateViewBinding() {
        val packageName = readPackageFromManifest(env.manifest) ?: ""
        if (packageName.isBlank()) {
            if (env.viewBindingEnabled) {
                listener.onLog("WARNING", "ViewBinding: cannot determine package — skipping")
            }
            return
        }

        val bindingPath = packageName.replace('.', '/') + "/databinding"
        val bindingsDir = File(env.genDir, bindingPath)

        if (!env.viewBindingEnabled) {
            // Feature disabled — remove any stale binding classes from a
            // previous build so they don't linger in the APK.
            try {
                if (bindingsDir.exists()) {
                    bindingsDir.deleteRecursively()
                    listener.onLog("INFO", "ViewBinding: disabled — cleaned existing bindings")
                }
            } catch (_: Exception) { }
            return
        }

        val layoutDir = File(env.resDir, "layout")
        if (!layoutDir.exists() || !layoutDir.isDirectory) {
            listener.onLog("INFO", "ViewBinding: no layouts — nothing to generate")
            try { if (bindingsDir.exists()) bindingsDir.deleteRecursively() } catch (_: Exception) { }
            return
        }

        listener.onLog("INFO", "🔧 Generating ViewBinding classes...")
        // FIX-BUG04: purge stale bindings BEFORE regeneration. If the user
        // deleted a layout, its <Layout>Binding.java remained in genDir and
        // referenced R.layout.<old>, causing an ECJ "cannot find symbol"
        // error on the next build. Regeneration is fast (~5 ms/layout)
        // so full cleanup is safe.
        try {
            if (bindingsDir.exists()) {
                bindingsDir.deleteRecursively()
                listener.onLog("INFO", "ViewBinding: purged old bindings before regen")
            }
        } catch (e: Exception) {
            listener.onLog("WARNING", "ViewBinding: purge failed — ${e.message}")
        }
        try {
            val result = ViewBindingGenerator.generate(layoutDir, packageName, env.genDir)
            if (result.success) {
                listener.onLog(
                    "SUCCESS",
                    "✓ ViewBinding: ${result.generated.size} class(es) generated, " +
                    "${result.skippedCount} layout(s) skipped"
                )
                result.warnings.take(8).forEach { w ->
                    listener.onLog("WARNING", "  $w")
                }
                if (result.warnings.size > 8) {
                    listener.onLog("WARNING", "  ...(+${result.warnings.size - 8} more)")
                }
            } else {
                listener.onLog("WARNING",
                    "ViewBinding: generation reported failure — continuing without bindings")
                result.warnings.take(5).forEach { w -> listener.onLog("WARNING", "  $w") }
            }
        } catch (t: Throwable) {
            // ═══ ABSOLUTE FAIL-SAFE ═══
            // Any exception here (generator bug, IO error, ROM quirk) must
            // NOT fail the build. User's project still compiles.
            FileLogger.logError("ViewBinding: generation crashed", t)
            listener.onLog("WARNING",
                "ViewBinding: crashed (${t.javaClass.simpleName}) — continuing without bindings")
        }
    }

    private suspend fun runEcj(): BuildResult.Failure? {
        // ViewBinding: generate .java binding classes for each res/layout/*.xml
        // before ECJ sees them. Fail-safe — never crashes the build.
        runGenerateViewBinding()
        val sources = collectJavaSources(env.srcDir) + collectJavaSources(env.genDir)
        if (sources.isEmpty()) return BuildResult.Failure("No Java files", "ecj")

        // [CACHE_V1-ECJ] check
        var ecjKeyToStore: String? = null
        if (isCacheEnabled()) {
            val key = try {
                com.codebloom.androidstudio.domain.build.cache.CacheKeys.ecj(
                    sources, collectJavaSources(env.genDir), env.androidJar,
                    (env.libraryJars + env.libraryClassesJars).filter { it.exists() && it.length() > 0 },
                    env.javaVersion.sourceLevel
                )
            } catch (_: Exception) { null }
            if (key != null) {
                val marker = File(env.buildDir, ".cache-keys/ecj.key")
                val existing = if (marker.exists()) try { marker.readText().trim() } catch (_: Exception) { null } else null
                val hasClasses = try { env.classesDir.walkTopDown().any { it.isFile && it.extension == "class" } } catch (_: Exception) { false }
                if (existing == key && hasClasses) {
                    listener.onLog("SUCCESS", "✓ Java compiled (cached)")
                    return null
                }
                ecjKeyToStore = key
            }
        }

        // FIX-BUG3: clear stale .class files from previous compilation.
        // If a .java file was deleted or renamed, its .class stays in
        // classesDir and D8 happily packs the dead class into the APK.
        // We reach this line only on ECJ cache miss, so a full rebuild
        // is expected and cleaning is safe.
        try {
            if (env.classesDir.exists()) env.classesDir.deleteRecursively()
            env.classesDir.mkdirs()
        } catch (_: Exception) { }

        // FIX-17: always filter + rebuild library classpaths from source of truth
        env.libraryJars.removeAll { !it.exists() || it.length() == 0L }
        env.libraryClassesJars.removeAll { !it.exists() || it.length() == 0L }

        // Rebuild libraryClassesJars from extractedAars (authoritative source)
        if (env.extractedAars.isNotEmpty()) {
            val rebuilt = mutableListOf<File>()
            for (aar in env.extractedAars) {
                aar.classesJar?.takeIf { it.exists() && it.length() > 0 }
                    ?.let { rebuilt.add(it) }
                aar.nestedJars.forEach {
                    if (it.exists() && it.length() > 0) rebuilt.add(it)
                }
            }
            if (rebuilt.size != env.libraryClassesJars.size ||
                !rebuilt.all { env.libraryClassesJars.contains(it) }) {
                listener.onLog("INFO", "Rebuilt libraryClassesJars: ${rebuilt.size} jar(s)")
                env.libraryClassesJars.clear()
                env.libraryClassesJars.addAll(rebuilt)
            }
        }
        listener.onLog("INFO", "Classpath: ${env.libraryJars.size} Maven + ${env.libraryClassesJars.size} AAR")
        listener.onLog("INFO", "📝 Compiling ${sources.size} Java...")
        val r = EcjCompiler().compile(
            context = ServiceLocator.context(),
            sources = sources,
            androidJar = env.androidJar,
            libraryJars = env.libraryJars + env.providedJars,  // FIX-FEATURE9-PROVIDED-SCOPE
            libraryClassesJars = env.libraryClassesJars,
            outputDir = env.classesDir,
            javaVersion = env.javaVersion
        )
        if (!r.success) {
            return BuildResult.Failure(extractErrors(r.output), "ecj")
        }
        // [CACHE_V1-ECJ] store
        if (ecjKeyToStore != null) {
            try {
                val m = File(env.buildDir, ".cache-keys/ecj.key")
                m.parentFile?.mkdirs(); m.writeText(ecjKeyToStore)
            } catch (_: Exception) { }
        }
        listener.onLog("SUCCESS", "✓ Java compiled")
        return null
    }

    private suspend fun runD8Incremental(): BuildResult.Failure? {
        // ═══ AGP-style ProGuard resolution — ONLY for RELEASE ═══
        // Debug builds never shrink/strip (D8 only), so rules are pointless.
        // This saves significant time and avoids exposing corrupt rules to debug.
        val dynamicRulesFile = File(env.buildDir, "dynamic-rules.pro")
        val proguardReportFile = File(env.buildDir, "proguard/proguard-report.md")
        val appPackage = readPackageFromManifest(env.manifest)

        var proguardResult: ProguardRulesIntegrator.Result? = null

        if (env.isRelease) {
            // STEP 1: ProGuard rules integration (AAR + JAR scan + user + manifest)
            // ProguardRulesIntegrator scans EVERY JAR for embedded META-INF/proguard/*.pro
            proguardResult = try {
                // FIX-BUG18: also scan AAR `classes.jar`s for embedded
                // META-INF/proguard/*.pro rules — they live in libraryClassesJars,
                // not in libraryJars.
                val r = ProguardRulesIntegrator(env.projectDir).integrate(
                    aars = env.extractedAars,
                    jars = env.libraryJars + env.libraryClassesJars,
                    extraRules = env.autoGeneratedRules
                )
                if (r.mergedFile == null) {
                    // Baseline-only fallback
                    val baselineOnly = File(env.buildDir, "proguard/baseline-rules.pro")
                    baselineOnly.parentFile?.mkdirs()
                    baselineOnly.writeText(D8CompilerV2.BASELINE_RULES)
                    ProguardRulesIntegrator.Result(
                        mergedFile = baselineOnly,
                        sourcesCount = 1,
                        totalLines = D8CompilerV2.BASELINE_RULES.lines().size,
                        warnings = r.warnings,
                        jarsWithEmbeddedRules = r.jarsWithEmbeddedRules
                    )
                } else r
            } catch (e: Exception) {
                listener.onLog("WARNING", "ProGuard: ${e.message}")
                null
            }

            if (proguardResult != null && proguardResult.mergedFile != null) {
                listener.onLog("INFO",
                    "✓ ProGuard: ${proguardResult.totalLines} lines from ${proguardResult.sourcesCount} source(s)")
                listener.onLog("INFO",
                    "✓ JAR scan: ${proguardResult.jarsWithEmbeddedRules.size}/${env.libraryJars.size} JAR(s) shipped embedded rules")
            }

            // STEP 2: Version-aware fallback for legacy JARs
            // JARs with embedded rules AND version >= threshold are skipped.
            try {
                com.codebloom.androidstudio.toolchain.r8.DynamicRuleGenerator.generateRules(
                    pureJarDependencies = env.libraryJars,
                    appPackage = appPackage,
                    outputFile = dynamicRulesFile,
                    alreadyHandled = proguardResult?.jarsWithEmbeddedRules ?: emptySet(),
                    reportFile = proguardReportFile
                )
                if (proguardReportFile.exists()) {
                    listener.onLog("INFO",
                        "📊 ProGuard report: ${proguardReportFile.relativeTo(env.projectDir)}")
                }
            } catch (e: Exception) {
                listener.onLog("WARNING", "DynamicRuleGenerator: ${e.message}")
            }
        } else {
            listener.onLog("INFO", "Debug build — ProGuard rules skipped (D8 only)")
            try {
                if (dynamicRulesFile.exists()) dynamicRulesFile.delete()
            } catch (_: Exception) { }
        }

        // FIX-BUG23: pre-compute desugar jar path so it can feed the cache key
        // (prepare() itself is idempotent).
        val desugarFilesForCache: com.codebloom.androidstudio.toolchain.d8.DesugarConfig.Files? =
            if (env.javaVersion.isAtLeast11) {
                try {
                    com.codebloom.androidstudio.toolchain.d8.DesugarConfig
                        .prepare(ServiceLocator.context())
                } catch (_: Exception) { null }
            } else null

        // [CACHE_V1-D8] check
        var d8KeyToStore: String? = null
        if (isCacheEnabled()) {
            val classes0 = ArrayList<File>(4096)
            try {
                env.classesDir.walkTopDown()
                    .filter { it.isFile && it.extension == "class" }
                    .take(500_000)  // FIX-BUG27: raised from 200k for large projects
                    .forEach { classes0.add(it) }
            } catch (_: Exception) { }
            val key = try {
                com.codebloom.androidstudio.domain.build.cache.CacheKeys.d8(
                    classes0,
                    (env.libraryJars + env.libraryClassesJars)
                        .filter { it.exists() && it.length() > 0 },
                    proguardResult?.mergedFile,
                    env.minSdk, env.isRelease,
                    desugarFilesForCache?.runtimeJar
                )
            } catch (_: Exception) { null }
            if (key != null) {
                val marker = File(env.buildDir, ".cache-keys/d8.key")
                val existing = if (marker.exists())
                    try { marker.readText().trim() } catch (_: Exception) { null }
                else null
                val hasDex = try {
                    env.dexDir.listFiles()?.any { it.isFile && it.extension == "dex" } == true
                } catch (_: Exception) { false }
                if (existing == key && hasDex) {
                    listener.onLog("SUCCESS", "✓ Dex (cached)")
                    return null
                }
                d8KeyToStore = key
            }
        }

        // Collect class files (bounded)
        // FIX-BUG27: raised from 200k to 500k + explicit warning when truncated
        val classes = ArrayList<File>(4096)
        val classFileLimit = 500_000
        var truncatedClasses = false
        var totalClassesSeen = 0
        env.classesDir.walkTopDown()
            .filter { it.isFile && it.extension == "class" }
            .forEach {
                totalClassesSeen++
                if (classes.size < classFileLimit) classes.add(it) else truncatedClasses = true
            }
        if (truncatedClasses) {
            listener.onLog("WARNING",
                "⚠ Project has >$classFileLimit class files — D8 may produce incomplete dex")
            FileLogger.log("D8: truncated at $classFileLimit / $totalClassesSeen classes")
        }

        // MemoryGuard before D8
        if (!MemoryGuard.checkBeforeHeavyStep(ServiceLocator.context(), "d8") { s ->
            listener.onLog("WARNING", "Memory: ${s.pretty()}")
        }) {
            return BuildResult.Failure("Memory too low for D8", "d8")
        }

        listener.onLog("INFO", "🔄 D8 (incremental) for ${classes.size} class file(s)...")
        // FIX-BUG23: reuse the value computed earlier for the cache key
        val desugarFiles = desugarFilesForCache

        if (env.javaVersion.isAtLeast11 && desugarFiles == null) {
            listener.onLog("WARNING", "Desugar files not available — Java 11 APIs may fail at runtime")
        } else if (desugarFiles != null) {
            listener.onLog("INFO", "✓ Desugar config ready")
        }

        val compiler = IncrementalDexCompiler(dexCacheDir)
        val allExtraRules: List<File> = if (env.isRelease) {
            listOfNotNull(env.autoGeneratedRules, dynamicRulesFile)
        } else {
            emptyList()
        }
        val r = compiler.compile(
            appClassFiles = classes,
            libraryJars = env.libraryJars,
            libraryClassesJars = env.libraryClassesJars,
            outputDir = env.dexDir,
            androidJar = env.androidJar,
            minApi = env.minSdk,
            proguardRules = if (env.isRelease) proguardResult?.mergedFile else null,
            extraRules = allExtraRules,
            releaseMode = env.isRelease,
            mappingOutput = if (env.isRelease) {
                File(env.mappingDir, env.mappingFileName).also { it.parentFile?.mkdirs() }
            } else null,
            desugarConfig = desugarFiles,
            classpathJars = env.providedJars  // FIX-BUG08: PROVIDED on D8 classpath
        )
        if (!r.success) return BuildResult.Failure("D8: ${r.output.take(1500)}", "d8")
        if (d8KeyToStore != null) {
            try {
                val m = File(env.buildDir, ".cache-keys/d8.key")
                m.parentFile?.mkdirs()
                m.writeText(d8KeyToStore)
            } catch (_: Exception) { }
        }
        listener.onLog("SUCCESS",
            "✓ Dex: ${r.finalDexFiles.size} file(s) — " +
            "hits=${r.stats.libraryDexHits} misses=${r.stats.libraryDexMisses}")
        return null
    }

    private suspend fun runPackaging(): BuildResult.Failure? {
        val dexFiles = env.dexDir.listFiles { f -> f.isFile && f.extension == "dex" }
            ?.sortedBy { it.name } ?: emptyList()
        if (dexFiles.isEmpty()) return BuildResult.Failure("No .dex files", "packaging")

        // [CACHE_V1-PACKAGE] check
        var pkgKeyToStore: String? = null
        if (isCacheEnabled()) {
            val nativeDir0 = File(env.buildDir, "merged-jniLibs").takeIf { it.exists() }
            val assetsDir0 = mergedAssetsDir.takeIf { it.exists() && it.listFiles()?.isNotEmpty() == true }
            val key = try {
                com.codebloom.androidstudio.domain.build.cache.CacheKeys.packageApk(
                    dexFiles, env.baseApk, assetsDir0, nativeDir0, env.useLegacyPackaging
                )
            } catch (_: Exception) { null }
            if (key != null) {
                val marker = File(env.buildDir, ".cache-keys/package.key")
                val existing = if (marker.exists()) try { marker.readText().trim() } catch (_: Exception) { null } else null
                val hasApk = env.unsignedApk.exists() && env.unsignedApk.length() > 0
                if (existing == key && hasApk) {
                    listener.onLog("SUCCESS", "✓ APK packaged (cached)")
                    return null
                }
                pkgKeyToStore = key
            }
        }
        listener.onLog("INFO", "📦 Packing ${dexFiles.size} dex...")
        val assetsDir = mergedAssetsDir
            .takeIf { it.exists() && it.listFiles()?.isNotEmpty() == true }

        // FIX-11: gather native libs from app's jniLibs + all AARs
        val nativeLibsDir = prepareNativeLibsDir()
        if (nativeLibsDir != null) {
            val count = nativeLibsDir.walkTopDown().filter { it.isFile && it.extension == "so" }.count()
            if (count > 0) listener.onLog("INFO", "📦 Native .so files: $count")
        }

        val r = ApkPackager().addFiles(
            baseApk = env.baseApk,
            dexFiles = dexFiles,
            outputApk = env.unsignedApk,
            assetsDir = assetsDir,
            nativeLibsDir = nativeLibsDir,
            useLegacyPackaging = env.useLegacyPackaging
        )
        if (!r.success) return BuildResult.Failure(r.output, "packaging")

        // FIX-31: verify resources.arsc is STORED (Android 11+ requirement)
        val arscOk = verifyResourcesArscStored(env.unsignedApk)
        if (!arscOk) {
            listener.onLog("ERROR",
                "resources.arsc is DEFLATE-compressed — Android 11+ will reject install.")
            return BuildResult.Failure(
                "resources.arsc must be STORED (uncompressed) for targetSdk >= 30",
                "packaging"
            )
        }
        // [CACHE_V1-PACKAGE] store
        if (pkgKeyToStore != null) {
            try {
                val m = File(env.buildDir, ".cache-keys/package.key")
                m.parentFile?.mkdirs(); m.writeText(pkgKeyToStore)
            } catch (_: Exception) { }
        }
        listener.onLog("SUCCESS", "✓ APK packaged (resources.arsc STORED)")
        return null
    }

    /** FIX-31: return true if resources.arsc is STORED in the APK. */
    private fun verifyResourcesArscStored(apk: File): Boolean {
        return try {
            java.util.zip.ZipFile(apk).use { zip ->
                // FIX-BUG04: missing resources.arsc means the base APK is broken.
                // Returning true (original) masked this and shipped a bad APK
                // that failed at install time with INSTALL_PARSE_FAILED_BAD_MANIFEST.
                val e = zip.getEntry("resources.arsc")
                if (e == null) {
                    listener.onLog("ERROR", "resources.arsc missing from packaged APK")
                    return false
                }
                e.method == java.util.zip.ZipEntry.STORED
            }
        } catch (_: Exception) {
            false
        }
    }


    /**
     * FIX-11: جمع‌آوری .so ها از jniLibs پروژه + تمام AARها در یک dir موقت
     * با ساختار lib/<abi>/ *.so
     */
    private fun prepareNativeLibsDir(): File? {
        try {
            val outDir = File(env.buildDir, "merged-jniLibs")
            if (outDir.exists()) outDir.deleteRecursively()
            outDir.mkdirs()
            var total = 0

            // FIX-BUG4-SO-DETERMINISTIC: sort AARs for reproducible .so winner + log conflicts.
            // Without sort, the winner depends on BFS traversal order — same
            // project could produce different APKs across builds.
            val soConflicts = mutableMapOf<String, MutableList<String>>()
            for (aar in env.extractedAars.sortedBy { it.key }) {
                val jni = aar.jniDir ?: continue
                if (!jni.exists()) continue
                jni.listFiles()?.sortedBy { it.name }?.forEach { abiDir ->
                    if (!abiDir.isDirectory) return@forEach
                    val targetAbiDir = File(outDir, abiDir.name).apply { mkdirs() }
                    abiDir.listFiles()?.sortedBy { it.name }?.forEach { so ->
                        if (!so.isFile || !so.name.endsWith(".so")) return@forEach
                        val target = File(targetAbiDir, so.name)
                        if (!target.exists()) {
                            so.copyTo(target, overwrite = false)
                            total++
                        } else {
                            val rel = "lib/${abiDir.name}/${so.name}"
                            soConflicts.getOrPut(rel) { mutableListOf() }.add(aar.key)
                        }
                    }
                }
            }
            soConflicts.forEach { (path, srcs) ->
                FileLogger.log("SO-CONFLICT: $path also in ${srcs.joinToString()}")
            }
            if (soConflicts.isNotEmpty()) {
                listener.onLog("WARNING",
                    "⚠ ${soConflicts.size} .so conflict(s) — alphabetical AAR wins")
            }

            // از jniLibs پروژه (override)
            val appJniLibs = File(env.appModuleDir, "src/main/jniLibs")
            if (appJniLibs.exists() && appJniLibs.isDirectory) {
                appJniLibs.listFiles()?.forEach { abiDir ->
                    if (!abiDir.isDirectory) return@forEach
                    val targetAbiDir = File(outDir, abiDir.name).apply { mkdirs() }
                    abiDir.listFiles()?.forEach { so ->
                        if (!so.isFile || !so.name.endsWith(".so")) return@forEach
                        val target = File(targetAbiDir, so.name)
                        so.copyTo(target, overwrite = true)
                        total++
                    }
                }
            }

            if (total == 0) {
                outDir.deleteRecursively()
                return null
            }
            return outDir
        } catch (e: Exception) {
            FileLogger.logError("prepareNativeLibsDir failed", e)
            return null
        }
    }

    private suspend fun runNativeLibs() {
        // FIX-53-NATIVE-LIBS-SKIP: prepareNativeLibsDir() in runPackaging()
        // already copied every .so from every AAR into merged-jniLibs, and
        // ApkPackager wrote them into the APK. Calling NativeLibsPacker here
        // would re-unpack and re-pack the APK - pure waste (3-5s) with no
        // functional benefit. Keep the step in the timeline but do nothing.
        if (env.extractedAars.isNotEmpty()) {
            listener.onLog("INFO", "Native libs: already packed in step 14 (skipped)")
        }
    }

    private suspend fun runZipAlign(): BuildResult.Failure? {
        val wrapper = ZipalignWrapper(ServiceLocator.context())
        val r = wrapper.align(env.unsignedApk, env.alignedApk)
        if (!r.success) return BuildResult.Failure(r.output.take(500), "zipalign")
        // verify alignment (warning only)
        try {
            val v = wrapper.verify(env.alignedApk)
            if (!v.success) {
                listener.onLog("WARNING", "Zipalign verify: " + v.output.take(200))
            } else {
                listener.onLog("SUCCESS", "✓ Aligned (verified)")
            }
        } catch (e: Exception) {
            listener.onLog("WARNING", "Zipalign verify failed: " + e.message)
        }
        return null
    }

    private suspend fun runSigning(): BuildResult.Failure? {
        try { if (env.finalApk.exists()) env.finalApk.delete() } catch (_: Exception) { }

        val r = ApkSigner().sign(
            env.alignedApk, env.finalApk, env.keystore,
            env.keystoreAlias, env.keystorePassword,
            ServiceLocator.context()
        )
        if (!r.success) return BuildResult.Failure(r.output.take(500), "signing")

        if (!env.finalApk.exists() || env.finalApk.length() == 0L) {
            return BuildResult.Failure(
                "Signing reported success but APK is missing/empty: " +
                env.finalApk.absolutePath, "signing"
            )
        }
        listener.onLog("SUCCESS", "✓ Signed (${env.finalApk.length() / 1024} KB)")
        return null
    }

    private fun readPackageFromManifest(manifest: File): String? = try {
        Regex("""package\s*=\s*["']([^"']+)["']""")
            .find(manifest.readText())?.groupValues?.get(1)
    } catch (_: Exception) { null }

    private fun collectJavaSources(root: File): List<File> {
        if (!root.exists()) return emptyList()
        return root.walkTopDown().filter { it.isFile && it.extension == "java" }.toList()
    }

    private fun extractErrors(output: String): String {
        if (output.isBlank()) return "Java compilation failed (empty ECJ output — check stubs/classpath)"
        // FIX-ERROR-REPORTING: return full ECJ output (up to 4000 chars) so the
        // user sees the ACTUAL error — "cannot find symbol", source line, caret,
        // "symbol: variable X", "location: class Y". The previous version
        // filtered to lines matching a small keyword set, which dropped
        // context lines and made simple errors look like:
        //   "1. ERROR in File.java (at line 11)"   ← nothing else!
        // Raw passthrough is simpler, more useful, and covers every ECJ
        // error type (syntax, semantic, import, type mismatch, etc).
        return output.take(4000)
    }
    private fun derivePackageFromRTxt(rTxt: File): String? {
        return try {
            val lines = rTxt.readLines()
            for (line in lines) {
                if (line.startsWith("int ")) {
                    val parts = line.split(" ")
                    if (parts.size >= 3) {
                        val resName = parts[2]
                        val idx = resName.indexOf(':')
                        if (idx > 0) return resName.substring(0, idx)
                    }
                }
            }
            null
        } catch (_: Exception) { null }
    }

    private fun derivePackageFromJar(jar: File): String? {
        return try {
            java.util.zip.ZipFile(jar).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.endsWith("R.class") || name.endsWith("BuildConfig.class")) {
                        val pkgPath = name.substringBeforeLast('/')
                        return pkgPath.replace('/', '.')
                    }
                }
            }
            null
        } catch (_: Exception) { null }
    }

}
