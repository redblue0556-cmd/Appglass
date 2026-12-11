package com.bubbleapps

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date

class BubbleAdb private constructor(ctx: Context) : AbsAdbConnectionManager() {
    private val key: PrivateKey
    private val cert: Certificate

    init {
        api = Build.VERSION.SDK_INT
        val keyFile = File(ctx.filesDir, "adb_key.pk8")
        val certFile = File(ctx.filesDir, "adb_cert.der")
        if (keyFile.exists() && certFile.exists()) {
            val kf = KeyFactory.getInstance("RSA")
            key = kf.generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            val cf = CertificateFactory.getInstance("X.509")
            cert = cf.generateCertificate(certFile.inputStream())
        } else {
            val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
            val kp = kpg.generateKeyPair()
            val now = System.currentTimeMillis()
            val notBefore = Date(now - 86_400_000L)
            val notAfter = Date(now + 10L * 365L * 86_400_000L)
            val issuer = X500Name("CN=GlassFloat")
            val serial = BigInteger(64, SecureRandom())
            val builder = JcaX509v3CertificateBuilder(issuer, serial, notBefore, notAfter, issuer, kp.public)
            val signer = JcaContentSignerBuilder("SHA256withRSA").build(kp.private)
            val generatedCert = JcaX509CertificateConverter().getCertificate(builder.build(signer))
            key = kp.private
            cert = generatedCert
            keyFile.writeBytes(key.encoded)
            certFile.writeBytes(cert.encoded)
        }
    }

    override fun getPrivateKey(): PrivateKey = key

    override fun getCertificate(): Certificate = cert

    override fun getDeviceName(): String = "GlassFloat"

    companion object {
        @Volatile
        private var instance: BubbleAdb? = null

        fun get(ctx: Context): BubbleAdb {
            return instance ?: synchronized(this) {
                instance ?: BubbleAdb(ctx.applicationContext).also { instance = it }
            }
        }
    }
}
