package com.authentication.app.utils

import com.authentication.app.domain.utils.TokenHasher
import org.springframework.stereotype.Service
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

@Service
class TokenHasherImpl : TokenHasher {
    override fun hash(token: String): String {
        val digest = MessageDigest.getInstance(SHA_256_ALGORITHM)
        val hashBytes = digest.digest(token.toByteArray(StandardCharsets.UTF_8))
        val hexChars = CharArray(hashBytes.size * 2)
        for (i in hashBytes.indices) {
            val v = hashBytes[i].toInt() and 0xFF
            hexChars[i * 2] = HEX_ARRAY[v ushr 4]
            hexChars[i * 2 + 1] = HEX_ARRAY[v and 0x0F]
        }
        return String(hexChars)
    }

    companion object {
        private const val SHA_256_ALGORITHM = "SHA-256"
        private val HEX_ARRAY = "0123456789abcdef".toCharArray()
    }
}
