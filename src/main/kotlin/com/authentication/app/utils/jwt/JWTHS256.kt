package com.authentication.app.utils.jwt

import org.springframework.stereotype.Service
import java.lang.IllegalArgumentException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Created by Jefry Jacky on 16/09/20.
 */
@Service
internal class JWTHS256: JWT() {

    override fun createHeader(): String {
        return gson.toJson(JWTHeader(SIGNING_ALGO, JWT_TYPE))
    }

    override fun createSignature(encodedHeader: String, encodedPayload: String): ByteArray {
        val secret = requireNotNull(jwtSecret) { "jwt.secret must be configured" }
        val secretKey = secret.toByteArray(StandardCharsets.UTF_8)
        val mac = Mac.getInstance("HmacSHA256")
        val secretKeySpec = SecretKeySpec(secretKey, "HmacSHA256")
        mac.init(secretKeySpec)
        val data = "$encodedHeader.$encodedPayload"
        return mac.doFinal(data.toByteArray(StandardCharsets.UTF_8))
    }

    override fun decodeToString(jwt: String): String {
        val secret = requireNotNull(jwtSecret) { "jwt.secret must be configured" }
        val secretKey = secret.toByteArray(StandardCharsets.UTF_8)
        val mac = Mac.getInstance("HmacSHA256")
        val secretKeySpec = SecretKeySpec(secretKey, "HmacSHA256")
        mac.init(secretKeySpec)
        val split = jwt.split(".")
        if (split.size != 3) {
            throw IllegalArgumentException("invalid token")
        }
        val encodedHeader = split[0]
        val encodedPayload = split[1]
        val signature = split[2]
        val header = try {
            gson.fromJson(String(decoder.decode(encodedHeader), StandardCharsets.UTF_8), JWTHeader::class.java)
        } catch (e: Exception) {
            throw IllegalArgumentException("invalid token")
        }
        if (header?.algo != SIGNING_ALGO) {
            throw IllegalArgumentException("invalid token")
        }
        val data = "$encodedHeader.$encodedPayload"
        val expectedSignature = encoder.encodeToString(mac.doFinal(data.toByteArray(StandardCharsets.UTF_8)))
        if (MessageDigest.isEqual(
                expectedSignature.toByteArray(StandardCharsets.UTF_8),
                signature.toByteArray(StandardCharsets.UTF_8)
            )
        ) {
            return String(decoder.decode(encodedPayload), StandardCharsets.UTF_8)
        }
        throw IllegalArgumentException("invalid token")
    }

    companion object{
        private const val SIGNING_ALGO = "HS256"
        private const val JWT_TYPE = "JWT"
    }
}