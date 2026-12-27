package com.authentication.app.utils

import com.authentication.app.domain.utils.SecureRandomUtils
import org.springframework.stereotype.Service
import java.security.SecureRandom
import java.util.Base64

@Service
class SecureRandomUtilsImpl : SecureRandomUtils {
    private val secureRandom = SecureRandom()

    override fun generateOtp(length: Int): String {
        val otp = StringBuilder()
        repeat(length) {
            otp.append(secureRandom.nextInt(10))
        }
        return otp.toString()
    }

    override fun generateSecureToken(byteLength: Int): String {
        require(byteLength >= MIN_SECURE_TOKEN_BYTE_LENGTH) { "byteLength must be at least $MIN_SECURE_TOKEN_BYTE_LENGTH" }
        val bytes = ByteArray(byteLength)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    companion object {
        private const val MIN_SECURE_TOKEN_BYTE_LENGTH = 16
    }
}