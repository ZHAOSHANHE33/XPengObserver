package com.zhaoshanhe.xpengobserver.net

import android.util.Base64
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager
import java.security.KeyStore
import java.security.cert.X509Certificate

/**
 * TLS 证书锁定（从小鹏友 `XpengTls` 平移，只保留 MQTT broker 一台主机）。
 *
 * MQTT 凭据就是官方 App 的会话凭据，链路上做叶子证书指纹锁定，防止中间人。
 */
object XpengTls {

    /** 各主机的叶子证书指纹（sha256，小写 hex）。 */
    private val PINS = mapOf(
        // 到期 2027-11-12
        "iot-app.xiaopeng.com" to
            "591a3075077516943eecd91da5acf287dad1cb007361e9f76bf923abe8626df6",
    )

    fun socketFactory(host: String): SSLSocketFactory {
        val expected = PINS[host] ?: throw IllegalArgumentException("未固定的主机: $host")
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf(PinnedTrustManager(expected)), null)
        return ctx.socketFactory
    }

    private class PinnedTrustManager(private val expectedSha256: String) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val leaf = chain?.firstOrNull() ?: throw CertificateException("证书链为空")
            val fp = MessageDigest.getInstance("SHA-256").digest(leaf.encoded)
                .joinToString("") { "%02x".format(it) }
            if (fp != expectedSha256) {
                throw CertificateException("服务端证书指纹不匹配: $fp")
            }
        }
    }
}
