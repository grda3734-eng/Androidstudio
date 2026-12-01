package com.codebloom.androidstudio.toolchain

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.codebloom.androidstudio.common.logger.FileLogger
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * FIX16: encrypt with AndroidKeyStore (AES-256-GCM).
 * Passwords are stored as `enc:<base64(iv|ciphertext)>`; the AES key never
 * leaves the secure hardware module on supported devices.
 */
object ReleaseKeystoreProperties {

    private const val LOCAL_FILE = "keystore/release.json"
    private const val KS_ALIAS = "codebloom_ks_pwd_key"
    private const val ANDROID_KS = "AndroidKeyStore"
    private const val GCM_TAG_BITS = 128
    private const val ENC_PREFIX = "enc:"

    data class Props(val alias: String, val password: String)

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KS).apply { load(null) }
        if (ks.containsAlias(KS_ALIAS)) {
            return (ks.getEntry(KS_ALIAS, null) as KeyStore.SecretKeyEntry).secretKey
        }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KS)
        kg.init(
            KeyGenParameterSpec.Builder(
                KS_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return kg.generateKey()
    }

    private fun encrypt(plain: String): String? {
        // FIX-BUG26: never fall back to plaintext — callers must treat
        // a null result as a hard failure and NOT mark the entry as encrypted.
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            ENC_PREFIX + Base64.encodeToString(iv + ct, Base64.NO_WRAP)
        } catch (e: Exception) {
            FileLogger.logError("Keystore encrypt failed", e)
            null
        }
    }

    private fun decrypt(encoded: String): String {
        if (!encoded.startsWith(ENC_PREFIX)) return encoded
        return try {
            val combined = Base64.decode(encoded.removePrefix(ENC_PREFIX), Base64.NO_WRAP)
            if (combined.size < 13) return ""
            val iv = combined.copyOfRange(0, 12)
            val ct = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (e: Exception) {
            FileLogger.logError("Keystore decrypt failed", e)
            ""
        }
    }

    fun readFromAssets(context: Context): Props? = try {
        val text = context.assets.open("keystore/release.properties")
            .bufferedReader().use { it.readText() }
        var alias: String? = null
        var password: String? = null
        text.lines().forEach { line ->
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("#")) return@forEach
            val idx = t.indexOf('='); if (idx <= 0) return@forEach
            val k = t.substring(0, idx).trim(); val v = t.substring(idx + 1).trim()
            when (k) {
                "alias", "keyAlias" -> alias = v
                "password", "storePassword", "keyPassword" -> password = v
            }
        }
        if (alias != null && password != null) Props(alias, password) else null
    } catch (_: Exception) { null }

    fun readFromLocal(context: Context): Props? = try {
        val f = File(context.filesDir, LOCAL_FILE)
        if (!f.exists()) null else {
            val j = JSONObject(f.readText())
            val a = j.optString("alias")
            val raw = j.optString("password")
            if (a.isNotBlank() && raw.isNotBlank()) {
                val dec = decrypt(raw)
                if (dec.isNotBlank()) Props(a, dec) else null
            } else null
        }
    } catch (_: Exception) { null }

    fun writeLocal(context: Context, alias: String, password: String): Boolean = try {
        // FIX-BUG26: abort if encryption fails — do NOT store plaintext
        val encrypted = encrypt(password)
            ?: throw IllegalStateException("Encryption unavailable — refusing to store plaintext password")
        val f = File(context.filesDir, LOCAL_FILE)
        f.parentFile?.mkdirs()
        val j = JSONObject().apply {
            put("alias", alias)
            put("password", encrypted)
            put("updatedAt", System.currentTimeMillis())
            put("encrypted", true)
        }
        f.writeText(j.toString(2))
        FileLogger.log("ReleaseKeystoreProperties saved (encrypted)")
        true
    } catch (e: Exception) {
        FileLogger.logError("Failed to write release properties", e)
        false
    }

    fun clearLocal(context: Context): Boolean = try {
        File(context.filesDir, LOCAL_FILE).delete()
    } catch (_: Exception) { false }

    fun effective(context: Context): Props? =
        readFromLocal(context) ?: readFromAssets(context)
}
