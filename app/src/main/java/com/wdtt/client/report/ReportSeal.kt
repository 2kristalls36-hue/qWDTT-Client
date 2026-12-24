package com.wdtt.client.report

import java.io.ByteArrayOutputStream
import java.security.KeyFactory
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * Closes a report so that only the developer opens it: the key built into the app lets its
 * holder read what others have sent, and must not let them understand it. Opened by
 * tools/open.mjs of the reports repository.
 */
object ReportSeal {
    /** keys/public.pem of the reports repository; its private half never leaves it. */
    private const val PUBLIC_KEY =
        "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAz7PWKz67MpqmHl/geEnM" +
        "J84wsxJGCx9sWKHBhLoAV7RkQPBuXyx6U0iiV7k+DHOqjW3Il8IdHQr3q+it65dC" +
        "848MWoV0x02prrFmxwgsiKrCmQh3iHVd485JPKlpMuFnLxdZnpd0fji21t/RYPwV" +
        "DOha6LXeikyOraGoL2r1gnW1HsdS26WLUClInlRMWAGTJ+190DQrRvOtzqT4zvOj" +
        "gdcnCia1fTAIO/2nD1GJt5RgIl/ADfPy9gCN2eeKa97LB+Nu0/kqhQICcYEsaDDX" +
        "alGPU+3eobtaAiPlPurHBUpvyiit4F2QRRubJaYpTEGF61ufH7ZaaUKBJ3MJXFZr" +
        "QriMYVufSnh617b8+NYcAYo/9wePTBitC75e2FatnNuDtCvy5TiG/pnWVgK4lK4a" +
        "0bjX+SHgCBu5zq/HnWdkPEJPhra8HCJjSwhVLBt2F7pdd98xzE2nicro5jbu8VxW" +
        "MeHg9GvxOwRpylZ5+iMWDV1AQFi9LnZt9zMX/LA/T3LNAgMBAAE="

    /** What GitHub takes as the text of an issue is 65536 characters; the packed report has to be below this. */
    const val MAX_PACKED = 46_500
    private const val HEAD = "qwdtt-report:1"

    val developer: PublicKey by lazy { key(PUBLIC_KEY) }

    internal fun key(base64: String): PublicKey =
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(base64)))

    fun pack(text: String): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.UTF_8)) } }.toByteArray()

    /** The text of the issue. */
    fun seal(text: String, to: PublicKey = developer): String {
        val random = SecureRandom()
        val key = ByteArray(32).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        val closed = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            doFinal(pack(text))
        }
        val wrapped = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding").run {
            init(Cipher.ENCRYPT_MODE, to, OAEP)
            doFinal(key)
        }
        val parts = listOf(wrapped, nonce, closed).joinToString(".") { Base64.getEncoder().encodeToString(it) }
        return "```\n$HEAD\n$parts\n```"
    }

    // Both hashes named: by default Android and Java take SHA-1 for the second one.
    internal val OAEP = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT)
}
