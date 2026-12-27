package com.authentication.app.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TokenHasherImplTest {

    private val tokenHasher = TokenHasherImpl()

    @Test
    fun testHash_MatchesKnownSha256Vector() {
        val hash = tokenHasher.hash("test")

        assertEquals("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08", hash)
    }

    @Test
    fun testHash_Returns64CharLowercaseHexAndIsDeterministic() {
        val hash1 = tokenHasher.hash("opaque_refresh_token_value")
        val hash2 = tokenHasher.hash("opaque_refresh_token_value")
        val hash3 = tokenHasher.hash("different_refresh_token_value")

        assertEquals(64, hash1.length)
        assertTrue(hash1.matches(Regex("^[0-9a-f]{64}$")))
        assertEquals(hash1, hash2)
        assertNotEquals(hash1, hash3)
    }
}
