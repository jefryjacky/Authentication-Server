package com.authentication.app.utils.jwt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.test.util.ReflectionTestUtils

class JWTHS256Test {

    private lateinit var jwtEncoder: JWTHS256

    @BeforeEach
    fun setUp() {
        jwtEncoder = JWTHS256()
        ReflectionTestUtils.setField(jwtEncoder, "jwtSecret", "super-secret-test-key-for-hs256-signing")
    }

    @Test
    fun testEncodeAndDecode_ValidToken_ReturnsOriginalPayload() {
        val payload = """{"userId":42,"type":"ACCESS"}"""
        val token = jwtEncoder.encode(payload)

        assertEquals(payload, jwtEncoder.decodeToString(token))
    }

    @Test
    fun testDecodeToString_TamperedSignature_ThrowsIllegalArgumentException() {
        val token = jwtEncoder.encode("""{"userId":42}""")
        val tampered = token.dropLast(1) + if (token.last() == 'a') 'b' else 'a'

        assertThrows(IllegalArgumentException::class.java) {
            jwtEncoder.decodeToString(tampered)
        }
    }

    @Test
    fun testDecodeToString_MalformedSegments_ThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            jwtEncoder.decodeToString("only.two")
        }
        assertThrows(IllegalArgumentException::class.java) {
            jwtEncoder.decodeToString("one.two.three.four")
        }
    }

    @Test
    fun testDecodeToString_NonHs256AlgorithmHeader_ThrowsIllegalArgumentException() {
        val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"none","typ":"JWT"}""".toByteArray())
        val payload = encoder.encodeToString("""{"userId":42}""".toByteArray())
        val sig = encoder.encodeToString("dummy-sig".toByteArray())

        assertThrows(IllegalArgumentException::class.java) {
            jwtEncoder.decodeToString("$header.$payload.$sig")
        }
    }

    @Test
    fun testDecodeToString_CorruptHeader_ThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            jwtEncoder.decodeToString("!!!not-base64!!!.payload.signature")
        }
    }
}
