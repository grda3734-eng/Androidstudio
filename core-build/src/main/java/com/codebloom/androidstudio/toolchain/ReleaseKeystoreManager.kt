package com.codebloom.androidstudio.toolchain

import android.content.Context
import com.codebloom.androidstudio.common.logger.FileLogger
import com.codebloom.androidstudio.domain.model.BuildVariant
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Security
import java.util.concurrent.atomic.AtomicReference

/**
 * ReleaseKeystoreManager — release keystore caching
 * ═══ ═══
 * trial + password/alias ANR!)
 * cache
 * properties ~trial
 */
class ReleaseKeystoreManager(private val context: Context) {

    init {
        // FIX-BUG19: register BouncyCastle before using BC-JKS / BC-PKCS12
        // formats. Previously, the first Performance-screen visit could fail
        // to load JKS keystores because BC wasn't registered yet.
        try {
            if (Security.getProvider("BC") == null) {
                Security.addProvider(BouncyCastleProvider())
            }
        } catch (_: Exception) { }
    }

    companion object {
        private val COMMON_PASSWORDS = listOf(
            "android", "password", "keystore", "release", "123456"
        )
        private val COMMON_ALIASES = listOf(
            "release", "key0", "androiddebugkey", "releasekey"
        )

        private val cachedStatus = AtomicReference<Status?>(null)
        private val cachedAt = AtomicReference(0L)
        private const val CACHE_TTL_MS = 30_000L
    }

    data class Status(
        val available: Boolean,
        val file: File?,
        val sizeBytes: Long,
        val alias: String?,
        val password: String?,
        val fingerprint: String?,
        val validUntil: Long?,
        val source: Source,
        val message: String
    )

    enum class Source { ASSETS, LOCAL_JSON, NONE }

    fun checkStatus(forceRefresh: Boolean = false): Status {
        val now = System.currentTimeMillis()
        val cached = cachedStatus.get()
        if (!forceRefresh && cached != null && now - cachedAt.get() < CACHE_TTL_MS) {
            return cached
        }
        val fresh = doCheck()
        cachedStatus.set(fresh)
        cachedAt.set(now)
        return fresh
    }

    private fun doCheck(): Status {
        val file = locateKeystore()
            ?: return Status(
                available = false, file = null, sizeBytes = 0L,
                alias = null, password = null, fingerprint = null,
                validUntil = null, source = Source.NONE,
                message = "Release keystore not found in assets/keystore/"
            )

        val props = ReleaseKeystoreProperties.effective(context)
        val candidates = buildCandidateList(props)

        FileLogger.log("Keystore: trying ${candidates.size} combinations")

        val loaded = tryLoad(file, candidates)
            ?: return Status(
                available = true, file = file, sizeBytes = file.length(),
                alias = null, password = null, fingerprint = null,
                validUntil = null, source = determineSource(props),
                message = "Keystore found but credentials unknown"
            )

        val fingerprint = try { computeFingerprint(loaded.ks, loaded.alias) }
            catch (_: Exception) { null }

        val validUntil = try {
            val cert = loaded.ks.getCertificate(loaded.alias)
                as? java.security.cert.X509Certificate
            cert?.notAfter?.time
        } catch (_: Exception) { null }

        return Status(
            available = true, file = file, sizeBytes = file.length(),
            alias = loaded.alias, password = loaded.password,
            fingerprint = fingerprint, validUntil = validUntil,
            source = determineSource(props),
            message = "Release keystore is ready"
        )
    }

    private fun buildCandidateList(
        props: ReleaseKeystoreProperties.Props?
    ): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()

        if (props != null) {
            result.add(props.password to props.alias)
            result.add(props.password to "release")
            result.add(props.password to "key0")
            return result
        }

        var count = 0
        for (pwd in COMMON_PASSWORDS) {
            for (alias in COMMON_ALIASES) {
                if (count >= 20) return result
                result.add(pwd to alias)
                count++
            }
        }
        return result
    }

    private fun locateKeystore(): File? {
        val extractor = KeystoreExtractor(context)
        return try {
            val info = extractor.getKeystore(BuildVariant.RELEASE)
            if (info.isValid) info.file else null
        } catch (_: Exception) {
            val f = File(context.filesDir, "keystore/release.keystore")
            if (f.exists() && f.length() > 0) f else null
        }
    }

    private data class Loaded(val ks: KeyStore, val alias: String, val password: String)

    private fun tryLoad(file: File, candidates: List<Pair<String, String>>): Loaded? {
        val formats = listOf("PKCS12", "JKS")
        for (format in formats) {
            for ((pwd, alias) in candidates) {
                try {
                    val ks = KeyStore.getInstance(format)
                    file.inputStream().use { ks.load(it, pwd.toCharArray()) }
                    val actualAlias = when {
                        ks.containsAlias(alias) -> alias
                        else -> ks.aliases().toList().firstOrNull() ?: continue
                    }
                    try {
                        val key = ks.getKey(actualAlias, pwd.toCharArray())
                        if (key != null) {
                            FileLogger.log("Keystore loaded: $format / $actualAlias")
                            return Loaded(ks, actualAlias, pwd)
                        }
                    } catch (_: Exception) { }
                } catch (_: Exception) { continue }
            }
        }
        return null
    }

    private fun computeFingerprint(ks: KeyStore, alias: String): String? = try {
        val cert = ks.getCertificate(alias) as? java.security.cert.X509Certificate
        if (cert == null) null else {
            val md = MessageDigest.getInstance("SHA-256")
            md.digest(cert.encoded).joinToString(":") { "%02X".format(it) }
        }
    } catch (_: Exception) { null }

    private fun determineSource(props: ReleaseKeystoreProperties.Props?): Source = when {
        props == null -> Source.NONE
        ReleaseKeystoreProperties.readFromLocal(context) != null -> Source.LOCAL_JSON
        else -> Source.ASSETS
    }

    fun saveCustom(alias: String, password: String): Boolean {
        val ok = ReleaseKeystoreProperties.writeLocal(context, alias, password)
        if (ok) clearCache()
        return ok
    }

    fun clearCustom(): Boolean {
        val ok = ReleaseKeystoreProperties.clearLocal(context)
        if (ok) clearCache()
        return ok
    }

    fun clearCache() {
        cachedStatus.set(null)
        cachedAt.set(0L)
    }

    fun instructions(): String = """
        To enable Release builds:

        1. Place your release keystore at:
           app/src/main/assets/keystore/release.keystore

        2. (Optional) If your keystore uses a custom alias/password,
           create app/src/main/assets/keystore/release.properties:

           alias=YourAlias
           password=YourPassword

        3. Rebuild the app.
    """.trimIndent()
}
