package com.codebloom.androidstudio.toolchain.apksigner

import android.content.Context
import com.android.apksig.ApkSigner as Signer
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.toolchain.ReleaseKeystoreProperties
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Security
import java.security.cert.X509Certificate

class ApkSigner {

    data class Result(val success: Boolean, val output: String)

    private data class Loaded(
        val ks: KeyStore,
        val storePassword: String,
        val keyPassword: String,
        val format: String
    )

    init {
        try {
            if (Security.getProvider("BC") == null) {
                Security.addProvider(BouncyCastleProvider())
            }
        } catch (_: Exception) { }
    }

    @Suppress("DEPRECATION")
    fun sign(
        inputApk: File,
        outputApk: File,
        keystore: File,
        alias: String,
        password: String,
        context: Context? = null
    ): Result {
        return try {
            if (!inputApk.exists()) return Result(false, "Input APK missing")
            if (!keystore.exists()) return Result(false, "keystore missing")

            // ═══ magic BER→DER ═══
            val magic = readMagic(keystore)
            val normalized: File = if (magic.startsWith("3080")) {
                FileLogger.log("PKCS12: detected BER indefinite length, converting to DER")
                convertBerToDer(keystore)
            } else {
                keystore
            }

            val loaded = tryLoadKeystore(normalized, password, context)
                ?: return Result(false, "Cannot load keystore:\n${diagnose(normalized)}")

            val (ks, storePassword, keyPassword, format) = loaded
            val aliases = ks.aliases().toList()
            if (aliases.isEmpty()) return Result(false, "No aliases")

            val actualAlias = when {
                alias.isNotBlank() && ks.containsAlias(alias) -> alias
                aliases.contains("androiddebugkey") -> "androiddebugkey"
                aliases.contains("release") -> "release"
                aliases.contains("key0") -> "key0"
                else -> aliases.first()
            }

            val key = try {
                ks.getKey(actualAlias, keyPassword.toCharArray())
            } catch (_: Exception) {
                try { ks.getKey(actualAlias, storePassword.toCharArray()) }
                catch (_: Exception) { null }
            } ?: return Result(false, "Key not extractable: alias=$actualAlias")

            val cert = ks.getCertificate(actualAlias)
                ?: return Result(false, "No cert for $actualAlias")

            if (key !is PrivateKey) return Result(false, "Not a PrivateKey")
            if (cert !is X509Certificate) return Result(false, "Not X509")

            val cfg = Signer.SignerConfig.Builder(actualAlias, key, listOf(cert)).build()
            val signer = Signer.Builder(listOf(cfg))
                .setInputApk(inputApk)
                .setOutputApk(outputApk)
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(true)
                // FIX31: enable V3 signing (Android 9+, key rotation support)
                .setV3SigningEnabled(true)
                .build()
            signer.sign()
            Result(true, "Signed ($format, $actualAlias)")
        } catch (e: Exception) {
            Result(false, "Sign error: ${e.message}\n${e.stackTraceToString().take(800)}")
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  BER → DER conversion
    // ═══════════════════════════════════════════════════════════
    private fun convertBerToDer(file: File): File {
        val outFile = File(file.parentFile, "${file.name}.der")

            if (outFile.exists() && outFile.length() > 0 && outFile.lastModified() >= file.lastModified()) {  // FIX-13
            val m = readMagic(outFile)
            if (m.startsWith("3082") || m.startsWith("3081")) {
                FileLogger.log("PKCS12: reusing existing DER file")
                return outFile
            }
        }

        return try {
            val bytes = file.readBytes()
            val converted = tryConvertAsn1(bytes) ?: tryConvertPkcs12Util(bytes) ?: bytes
            outFile.writeBytes(converted)
            val newMagic = readMagic(outFile)
            FileLogger.log("PKCS12 conversion: ${bytes.size} → ${converted.size} bytes (magic=$newMagic)")
            outFile
        } catch (e: Exception) {
            FileLogger.logError("convertBerToDer failed", e)
            file
        }
    }

    private fun tryConvertAsn1(bytes: ByteArray): ByteArray? {
        return try {
            val input = org.bouncycastle.asn1.ASN1InputStream(bytes)
            val obj = input.readObject() ?: return null
            input.close()

            val bos = ByteArrayOutputStream()
            val output = org.bouncycastle.asn1.ASN1OutputStream.create(bos, "DER")
            output.writeObject(obj)
            output.close()
            bos.toByteArray()
        } catch (e: Throwable) {
            FileLogger.log("ASN1 re-encoding failed: ${e.message}")
            null
        }
    }

    private fun tryConvertPkcs12Util(bytes: ByteArray): ByteArray? {
        return try {
            val cls = Class.forName("org.bouncycastle.pkcs.PKCS12Util")
            val method = cls.getMethod("convertToDefiniteLength", ByteArray::class.java)
            method.invoke(null, bytes) as? ByteArray
        } catch (e: Throwable) {
            FileLogger.log("PKCS12Util not available: ${e.message}")
            null
        }
    }

    private fun readMagic(file: File): String = try {
        file.inputStream().use { i ->
            val b = ByteArray(4)
            val n = i.read(b)
            if (n < 4) "" else b.joinToString("") { "%02x".format(it) }
        }
    } catch (_: Exception) { "?" }

    // ═══════════════════════════════════════════════════════════
    //  Keystore loading with local JSON support
    // ═══════════════════════════════════════════════════════════
    private fun tryLoadKeystore(
        file: File,
        hint: String,
        context: Context? = null
    ): Loaded? {
        // ═══ local JSON candidates (═══
        val localCandidates: List<Pair<String, String>> = context?.let { ctx ->
            // FIX-BUG1: use ReleaseKeystoreProperties which decrypts.
            try {
                val eff = ReleaseKeystoreProperties.effective(ctx)
                if (eff != null && eff.alias.isNotBlank() && eff.password.isNotBlank())
                    listOf(eff.password to eff.alias) else emptyList()
            } catch (_: Exception) { emptyList() }
        } ?: emptyList()

        // FIX-26: shorter list — avoid ANR while trial-loading
        val pwdCandidates = (
            listOf(hint) + localCandidates.map { it.first } +
            listOf("android", "password", "release", "")
        ).distinct()

        val aliasCandidates = (localCandidates.map { it.second } + listOf(
            "release", "androiddebugkey", "key0"
        )).distinct()

        data class Fmt(val provider: String?, val format: String, val label: String)
        val formats = listOf(
            Fmt("BC", "PKCS12", "BC-PKCS12"),
            Fmt(null, "PKCS12", "def-PKCS12"),
            Fmt("BC", "JKS", "BC-JKS"),
            Fmt("BC", "BKS", "BC-BKS"),
            Fmt(null, KeyStore.getDefaultType(), "def")
        )

        for (fmt in formats) {
            for (pwd in pwdCandidates) {
                try {
                    val ks = if (fmt.provider != null)
                        KeyStore.getInstance(fmt.format, fmt.provider)
                    else
                        KeyStore.getInstance(fmt.format)
                    file.inputStream().use { ks.load(it, pwd.toCharArray()) }
                    if (ks.aliases().hasMoreElements()) {
                        FileLogger.log("Keystore loaded: ${fmt.label} pwd=${pwd.length}chars")
                        // alias
                        val foundAlias = aliasCandidates.firstOrNull { ks.containsAlias(it) }
                            ?: ks.aliases().toList().firstOrNull() ?: ""
                        return Loaded(ks, pwd, pwd, "${fmt.label}[$foundAlias]")
                    }
                } catch (_: Exception) { continue }
            }
        }
        return null
    }

    private fun diagnose(file: File): String {
        val sb = StringBuilder()
        sb.appendLine("File: ${file.name}, size=${file.length()}")
        sb.appendLine("Magic: ${readMagic(file)}")
        val formats = listOf(
            "BC" to "PKCS12", "BC" to "JKS", "BC" to "BKS",
            null to "PKCS12", null to "JKS"
        )
        for ((prov, fmt) in formats) {
            try {
                val ks = if (prov != null) KeyStore.getInstance(fmt, prov)
                         else KeyStore.getInstance(fmt)
                file.inputStream().use { ks.load(it, "android".toCharArray()) }
                sb.appendLine("  ✅ ${prov ?: "def"}:$fmt works")
            } catch (e: Exception) {
                sb.appendLine("  ❌ ${prov ?: "def"}:$fmt → ${e.message?.take(70)}")
            }
        }
        return sb.toString()
    }
}
