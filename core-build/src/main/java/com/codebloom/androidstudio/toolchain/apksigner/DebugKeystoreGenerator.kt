package com.codebloom.androidstudio.toolchain.apksigner

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.util.Date

/**
 * PKCS12 keystore APK
 * BouncyCastle self-signed certificate
 */
class DebugKeystoreGenerator {

    data class Result(
        val success: Boolean,
        val message: String
    )

    fun generate(outputFile: File): Result {
        return try {
            // ─── RSA ───
            val keyGen = KeyPairGenerator.getInstance("RSA")
            keyGen.initialize(2048)
            val keyPair = keyGen.generateKeyPair()

            // ─── certificate ───
            val now = System.currentTimeMillis()
            val startDate = Date(now)
            val endDate = Date(now + 10000L * 24 * 60 * 60 * 1000)  // ~27

            val subject = X500Name("CN=Android Debug,O=Android,C=US")
            val serial = BigInteger.valueOf(now)

            val certBuilder = JcaX509v3CertificateBuilder(
                subject,
                serial,
                startDate,
                endDate,
                subject,
                keyPair.public
            )

            val contentSigner = JcaContentSignerBuilder("SHA256withRSA")
                .build(keyPair.private)
            val certHolder = certBuilder.build(contentSigner)
            val certificate = JcaX509CertificateConverter()
                .getCertificate(certHolder)

            // ─── PKCS12 keystore ───
            val ks = KeyStore.getInstance("PKCS12")
            ks.load(null, null)
            ks.setKeyEntry(
                "androiddebugkey",
                keyPair.private,
                "android".toCharArray(),
                arrayOf(certificate)
            )

            // ─── ───
            outputFile.parentFile?.mkdirs()
            outputFile.outputStream().use { out ->
                ks.store(out, "android".toCharArray())
            }

            Result(true, "PKCS12 keystore created: ${outputFile.absolutePath}")
        } catch (e: Throwable) {
            Result(false, "Error generating keystore: ${e.message}\n${e.stackTraceToString().take(800)}")
        }
    }
}
