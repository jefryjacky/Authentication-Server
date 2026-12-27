package com.authentication.app.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SecureRandomUtilsImplTest {

    private val secureRandomUtils = SecureRandomUtilsImpl()

    @Test
    fun testGenerateSecureToken_32Bytes_Returns43CharBase64UrlWithoutPadding() {
        val token = secureRandomUtils.generateSecureToken(32)

        assertEquals(43, token.length)
        assertTrue(token.matches(Regex("^[A-Za-z0-9_-]{43}$")))
    }

    @Test
    fun testGenerateSecureToken_RepeatedCallsProduceDistinctTokens() {
        val token1 = secureRandomUtils.generateSecureToken(32)
        val token2 = secureRandomUtils.generateSecureToken(32)

        assertNotEquals(token1, token2)
    }

    @Test
    fun testGenerateSecureToken_BelowMinimumLength_ThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            secureRandomUtils.generateSecureToken(0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            secureRandomUtils.generateSecureToken(-1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            secureRandomUtils.generateSecureToken(15)
        }
    }

    @Test
    fun testGenerateOtp_Returns6DigitNumericString() {
        val otp = secureRandomUtils.generateOtp(6)

        assertEquals(6, otp.length)
        assertTrue(otp.matches(Regex("^\\d{6}$")))
    }
}
