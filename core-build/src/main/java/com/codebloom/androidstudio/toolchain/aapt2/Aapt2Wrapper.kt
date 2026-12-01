package com.codebloom.androidstudio.toolchain.aapt2

import com.codebloom.androidstudio.toolchain.process.ProcessResult
import com.codebloom.androidstudio.toolchain.process.ProcessRunner
import java.io.File

/**
 * Aapt2Wrapper v6 — aapt2 v12
 * flaghelp
 */
class Aapt2Wrapper(private val aapt2: File) {

    private val runner = ProcessRunner()

    fun compile(resDir: File, outZip: File): ProcessResult {
        if (!aapt2.exists()) {
            return ProcessResult(-1, "aapt2 not found: ${aapt2.absolutePath}")
        }
        if (!resDir.exists()) {
            return ProcessResult(0, "res directory does not exist, skipping")
        }

        outZip.parentFile?.mkdirs()
        if (outZip.exists()) outZip.delete()

        val fileCount = try {
            resDir.walkTopDown().filter { it.isFile }.count()
        } catch (_: Exception) { 100 }
        val timeout = ProcessRunner.computeTimeout(
            itemCount = fileCount,
            baseSec = 120L,
            perItemSec = 0.3
        )

        return runner.run(
            aapt2,
            listOf(
                "compile",
                "--dir", resDir.absolutePath,
                "-o", outZip.absolutePath
            ),
            timeoutSeconds = timeout
        )
    }

    /**
     * v6 — flagaapt2 v12
     */
    fun link(
        manifest: File,
        androidJar: File,
        mergedResZip: File,
        outApk: File,
        genDir: File,
        minSdk: Int,
        targetSdk: Int,
        extraPackages: List<String> = emptyList(),
        versionCode: Int? = null,
        versionName: String? = null
    ): ProcessResult {
        if (!aapt2.exists()) {
            return ProcessResult(-1, "aapt2 not found: ${aapt2.absolutePath}")
        }
        if (!manifest.exists()) {
            return ProcessResult(-1, "AndroidManifest.xml not found")
        }

        outApk.parentFile?.mkdirs()
        genDir.mkdirs()
        if (outApk.exists()) outApk.delete()

        // ═══ flagaapt2 v12 ═══
        val args = mutableListOf(
            "link",
            "-o", outApk.absolutePath,
            "-I", androidJar.absolutePath,
            "--manifest", manifest.absolutePath,
            "--java", genDir.absolutePath,
            "--min-sdk-version", minSdk.toString(),
            "--target-sdk-version", targetSdk.toString(),
            "--no-version-vectors",  // ✅ help
            "--no-version-transitions",  // ✅ help
            "--no-resource-deduping",  // ✅ help
            "--no-resource-removal",  // ✅ help
            "--auto-add-overlay"
        )

        // VERSION_CODE_NAME: pass project-level version to aapt2
        if (versionCode != null && versionCode > 0) {
            args.add("--version-code")
            args.add(versionCode.toString())
        }
        if (!versionName.isNullOrBlank()) {
            args.add("--version-name")
            args.add(versionName)
        }

        // [MM_V1_AAPT2_EXTRA_PACKAGES] — R.java library package
        extraPackages.filter { it.isNotBlank() }.forEach { pkg ->
            args.add("--extra-packages")
            args.add(pkg)
        }

        if (mergedResZip.exists()) {
            args.add(mergedResZip.absolutePath)
        }

        val resSizeKb = try {
            (mergedResZip.length() / 1024).toInt()
        } catch (_: Exception) { 1000 }
        val timeout = ProcessRunner.computeTimeout(
            itemCount = resSizeKb / 100,
            baseSec = 180L,
            perItemSec = 0.5
        )

        android.util.Log.d("Aapt2Link", "Args: ${args.joinToString(" ")}")
        val result = runner.run(aapt2, args, timeoutSeconds = timeout)
        android.util.Log.d("Aapt2Link", "Exit: ${result.exitCode}")
        android.util.Log.d("Aapt2Link", "Output: ${result.output.take(3000)}")

        return result
    }

    // ═══════════════════════════════════════════════════════════
    // linkLibrary — Virtual AAR Library Module
    // ─── static-lib───
    // aapt2static-lib non-final-ids
    // output-text-symbols (R.txt)
    // ─── output-text-symbols ───
    // LibraryRGeneratorV3 R.java library
    // R.txt library R.string.foo
    // runtime NoSuchFieldError
    // ═══════════════════════════════════════════════════════════

    /**
     * link library — static-lib AAR
     * @param manifest manifest library
     * @param androidJar android.jar platform
     * @param compiledResZip aapt2 compile
     * @param outApk zip (res + R.txt + R.java)
     * @param genDir gen (R.java R.txt)
     * @param packageName library
     * @param minSdk, targetSdk SDK
     */
    fun linkLibrary(
        manifest: File,
        androidJar: File,
        compiledResZip: File,
        outApk: File,
        genDir: File,
        packageName: String,
        minSdk: Int,
        targetSdk: Int
    ): ProcessResult {
        if (!aapt2.exists()) {
            return ProcessResult(-1, "aapt2 not found: ${aapt2.absolutePath}")
        }
        if (!manifest.exists()) {
            return ProcessResult(-1, "library manifest not found")
        }

        outApk.parentFile?.mkdirs()
        genDir.mkdirs()
        if (outApk.exists()) outApk.delete()

        val args = mutableListOf(
            "link",
            "-o", outApk.absolutePath,
            "-I", androidJar.absolutePath,
            "--manifest", manifest.absolutePath,
            "--java", genDir.absolutePath,
            "--output-text-symbols", File(genDir, "R.txt").absolutePath,   // → R.txt
            "--static-lib",                                  // → non-final + library mode
            "--min-sdk-version", minSdk.toString(),
            "--target-sdk-version", targetSdk.toString(),
            "--auto-add-overlay",
            "--no-version-vectors",
            "--no-version-transitions",
            "--no-resource-deduping",
            "--no-resource-removal"
        )

        // res args
        // resaapt2 R.txt R.java fine
        if (compiledResZip.exists()) {
            args.add(compiledResZip.absolutePath)
        }

        val timeout = ProcessRunner.computeTimeout(
            itemCount = 1,
            baseSec = 120L,
            perItemSec = 0.0
        )

        val result = runner.run(aapt2, args, timeoutSeconds = timeout)

        // ─── Sanity: R.txt R.txt ───
        val rTxt = File(genDir, "R.txt")
        if (result.isSuccess && !rTxt.exists()) {
            try { rTxt.writeText("") } catch (_: Exception) { }
        }

        return result
    }
}
