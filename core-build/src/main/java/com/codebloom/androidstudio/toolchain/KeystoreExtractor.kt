package com.codebloom.androidstudio.toolchain

import android.content.Context
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.model.BuildVariant
import com.codebloom.androidstudio.toolchain.apksigner.DebugKeystoreGenerator
import java.io.File
import java.security.KeyStore

/**
 * keystore APK — variant-aware
 * ─── Debug ───
 * 1. `assets/keystore/debug.keystore` →
 * 2. → PKCS12 auto-generate filesDir)
 * ─── Release ───
 * • `assets/keystore/release.keystore`
 * • → release keystore
 * • alias/password `release.properties`
 * • → ApkSigner trial
 */
class KeystoreExtractor(private val context: Context) {

    companion object {
        const val KEYSTORE_DIR = "keystore"
        const val DEBUG_KEYSTORE_FILE = "debug.keystore"
        const val DEBUG_KEYSTORE_P12 = "debug.p12"
        const val RELEASE_KEYSTORE_FILE = "release.keystore"
        const val RELEASE_PROPERTIES_FILE = "release.properties"

        const val DEBUG_ALIAS = "androiddebugkey"
        const val DEBUG_PASSWORD = "android"

        // release (ApkSigner trial
        const val RELEASE_DEFAULT_ALIAS = "release"
        const val RELEASE_DEFAULT_PASSWORD = "android"
    }

    /**
     * keystore variant
     */
    fun getKeystore(variant: BuildVariant): KeystoreInfo = when (variant) {
        BuildVariant.DEBUG -> getDebugKeystore()
        BuildVariant.RELEASE -> getReleaseKeystore()
    }

    /**
     * Backward-compat — debug
     */
    fun getOrCreateKeystore(variant: BuildVariant = BuildVariant.DEBUG): File {
        return getKeystore(variant).file
    }

    // ═══════════════════════════════════════════════════════
    //  DEBUG
    // ═══════════════════════════════════════════════════════

    private fun getDebugKeystore(): KeystoreInfo {
        // try assets/keystore/debug.keystore
        val assetDebug = tryExtractAsset(DEBUG_KEYSTORE_FILE)
        if (assetDebug != null && assetDebug.exists() && assetDebug.length() > 0) {
            FileLogger.log("Using assets/keystore/$DEBUG_KEYSTORE_FILE")
            return KeystoreInfo(
                file = assetDebug,
                alias = DEBUG_ALIAS,
                password = DEBUG_PASSWORD,
                variant = BuildVariant.DEBUG
            )
        }

        // fallback: PKCS12 auto-generated
        val p12 = File(context.filesDir, "$KEYSTORE_DIR/$DEBUG_KEYSTORE_P12")
        if (p12.exists() && isValidPkcs12(p12)) {
            return KeystoreInfo(
                file = p12,
                alias = DEBUG_ALIAS,
                password = DEBUG_PASSWORD,
                variant = BuildVariant.DEBUG
            )
        }

        // generate fresh
        if (p12.exists()) p12.delete()
        val result = DebugKeystoreGenerator().generate(p12)
        if (!result.success) {
            throw IllegalStateException("Failed to generate debug keystore: ${result.message}")
        }
        if (!isValidPkcs12(p12)) {
            throw IllegalStateException("Generated debug keystore is invalid")
        }

        return KeystoreInfo(
            file = p12,
            alias = DEBUG_ALIAS,
            password = DEBUG_PASSWORD,
            variant = BuildVariant.DEBUG
        )
    }

    // ═══════════════════════════════════════════════════════
    //  RELEASE
    // ═══════════════════════════════════════════════════════

    private fun getReleaseKeystore(): KeystoreInfo {
        // try assets/keystore/release.keystore
        val assetRelease = tryExtractAsset(RELEASE_KEYSTORE_FILE)
        if (assetRelease == null || !assetRelease.exists() || assetRelease.length() == 0L) {
            throw IllegalStateException(
                "Release keystore not found.\n" +
                "Expected: assets/keystore/$RELEASE_KEYSTORE_FILE\n" +
                "Place your release keystore there and rebuild."
            )
        }

        // try properties file
        val props = readReleaseProperties()
        val alias = props?.first ?: RELEASE_DEFAULT_ALIAS
        val password = props?.second ?: RELEASE_DEFAULT_PASSWORD

        FileLogger.log("Using assets/keystore/$RELEASE_KEYSTORE_FILE " +
                       "(alias=$alias, properties=${props != null})")

        return KeystoreInfo(
            file = assetRelease,
            alias = alias,
            password = password,
            variant = BuildVariant.RELEASE
        )
    }

    /**
     * release.properties assets (
     *   alias=key0
     *   password=mypass
     */
    private fun readReleaseProperties(): Pair<String, String>? {
        // FIX-BUG1: delegate to ReleaseKeystoreProperties.effective() which
        // decrypts the local JSON password before returning. Previously the
        // raw `enc:<base64>` value was returned and signing failed.
        return try {
            val eff = ReleaseKeystoreProperties.effective(context)
            if (eff != null && eff.alias.isNotBlank() && eff.password.isNotBlank()) {
                FileLogger.log("Release properties from ReleaseKeystoreProperties (decrypted)")
                eff.alias to eff.password
            } else null
        } catch (e: Exception) {
            FileLogger.logError("readReleaseProperties failed", e)
            null
        }
    }

    // ═══════════════════════════════════════════════════════
    //  Helpers
    // ═══════════════════════════════════════════════════════

    /**
     * asset filesDir/keystore/
     * Idempotent —
     */
    private fun tryExtractAsset(name: String): File? {
        return try {
            val target = File(context.filesDir, "$KEYSTORE_DIR/$name")
            target.parentFile?.mkdirs()

            // FIX-BUG17: also track app versionCode so we re-extract the
            // keystore after an APK update, even if asset is compressed
            // (openFd would throw and assetSize would be -1).
            val versionFile = File(target.parentFile, "${target.name}.version")
            val currentVersion = try {
                val pm = context.packageManager
                val pi = if (android.os.Build.VERSION.SDK_INT >= 33) {
                    pm.getPackageInfo(
                        context.packageName,
                        android.content.pm.PackageManager.PackageInfoFlags.of(0L)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, 0)
                }
                "${pi.longVersionCode}"
            } catch (_: Exception) { "?" }
            val cachedVersion = try {
                if (versionFile.exists()) versionFile.readText().trim() else null
            } catch (_: Exception) { null }

            val assetSize = try {
                context.assets.openFd("$KEYSTORE_DIR/$name").use { it.length }
            } catch (_: Exception) { -1L }

            val needsExtract = when {
                !target.exists() -> true
                target.length() == 0L -> true
                assetSize > 0 && target.length() != assetSize -> true
                cachedVersion != currentVersion -> true
                else -> false
            }

            if (!needsExtract && target.exists() && target.length() > 0) {
                FileLogger.log("Keystore already extracted: $name (${target.length()} bytes)")
                return target
            }

            // ─── overwrite) ───
            if (target.exists()) target.delete()

            context.assets.open("$KEYSTORE_DIR/$name").use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }

            if (target.length() > 0) {
                try { versionFile.writeText(currentVersion) } catch (_: Exception) { }
                FileLogger.log("Extracted keystore: $name (${target.length()} bytes, v$currentVersion)")
                target
            } else {
                null
            }
        } catch (e: Exception) {
            FileLogger.log("Keystore asset '$name' not found: ${e.message}")
            null
        }
    }

    private fun isValidPkcs12(file: File): Boolean {
        return try {
            val ks = KeyStore.getInstance("PKCS12")
            file.inputStream().use { ks.load(it, DEBUG_PASSWORD.toCharArray()) }
            !ks.aliases().toList().isEmpty()
        } catch (_: Exception) { false }
    }

    fun alias(): String = DEBUG_ALIAS
    fun password(): String = DEBUG_PASSWORD
}
