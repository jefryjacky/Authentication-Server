package com.authentication.app.repository.refreshtoken

import com.authentication.app.domain.entity.RefreshToken
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentCaptor
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.Mockito
import org.mockito.Mockito.`when`
import org.mockito.Mockito.anyDouble
import org.mockito.Mockito.anyString
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.junit.jupiter.MockitoExtension
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.ValueOperations
import org.springframework.data.redis.core.ZSetOperations
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.test.util.ReflectionTestUtils
import java.util.concurrent.TimeUnit

@ExtendWith(MockitoExtension::class)
class RefreshTokenRepositoryImplTest {

    @Mock
    private lateinit var stringRedisTemplate: StringRedisTemplate

    @Mock
    private lateinit var valueOperations: ValueOperations<String, String>

    @Mock
    private lateinit var zSetOperations: ZSetOperations<String, String>

    @InjectMocks
    private lateinit var repository: RefreshTokenRepositoryImpl

    private fun <T> anyScript(): RedisScript<T> {
        Mockito.any(RedisScript::class.java)
        return DefaultRedisScript()
    }

    @BeforeEach
    fun setUp() {
        ReflectionTestUtils.setField(repository, "refreshTokenTtlSeconds", 3600L)
        ReflectionTestUtils.setField(repository, "maxSessionsPerUser", 20L)
    }

    @Test
    fun testSave_WritesZSetIndexThenExpireThenPrimaryKeyAndPrunesExpired() {
        val token = RefreshToken(tokenHash = VALID_HASH, userId = 42L, createdAt = 1700000000000L)
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)

        repository.save(token)

        val order = inOrder(zSetOperations, stringRedisTemplate, valueOperations)
        order.verify(zSetOperations).removeRangeByScore(
            Mockito.eq("user_refresh_tokens:42"),
            Mockito.eq(Double.NEGATIVE_INFINITY),
            anyDouble()
        )
        order.verify(zSetOperations).add(
            Mockito.eq("user_refresh_tokens:42"),
            Mockito.eq(VALID_HASH),
            anyDouble()
        )
        order.verify(stringRedisTemplate).expire("user_refresh_tokens:42", 3600L, TimeUnit.SECONDS)
        order.verify(valueOperations).set(
            "refresh_token:$VALID_HASH",
            """{"userId":42,"createdAt":1700000000000}""",
            3600L,
            TimeUnit.SECONDS
        )
    }

    @Test
    fun testSave_InvalidTokenHash_ThrowsIllegalArgumentExceptionWithoutRedisInteraction() {
        val invalidToken = RefreshToken(tokenHash = "not-a-sha256-hash", userId = 42L, createdAt = 1700000000000L)
        assertThrows(IllegalArgumentException::class.java) { repository.save(invalidToken) }
        verifyNoInteractions(stringRedisTemplate)
    }

    @Test
    fun testSave_InvalidTtl_ThrowsIllegalArgumentExceptionWithoutRedisInteraction() {
        ReflectionTestUtils.setField(repository, "refreshTokenTtlSeconds", 0L)
        val token = RefreshToken(tokenHash = VALID_HASH, userId = 42L, createdAt = 1700000000000L)
        assertThrows(IllegalArgumentException::class.java) { repository.save(token) }

        ReflectionTestUtils.setField(repository, "refreshTokenTtlSeconds", -1L)
        assertThrows(IllegalArgumentException::class.java) { repository.save(token) }

        ReflectionTestUtils.setField(repository, "refreshTokenTtlSeconds", 31536001L)
        assertThrows(IllegalArgumentException::class.java) { repository.save(token) }

        verifyNoInteractions(stringRedisTemplate)
    }

    @Test
    fun testSave_InvalidMaxSessions_ThrowsIllegalArgumentExceptionWithoutRedisInteraction() {
        val token = RefreshToken(tokenHash = VALID_HASH, userId = 42L, createdAt = 1700000000000L)
        ReflectionTestUtils.setField(repository, "maxSessionsPerUser", 0L)
        assertThrows(IllegalArgumentException::class.java) { repository.save(token) }

        ReflectionTestUtils.setField(repository, "maxSessionsPerUser", -1L)
        assertThrows(IllegalArgumentException::class.java) { repository.save(token) }

        verifyNoInteractions(stringRedisTemplate)
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testSave_WhenExceedingMaxSessions_ExecutesEvictLuaAndDeletesEvictedKeys() {
        ReflectionTestUtils.setField(repository, "maxSessionsPerUser", 2L)
        val token = RefreshToken(tokenHash = VALID_HASH, userId = 42L, createdAt = 1700000000000L)
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)
        `when`(
            stringRedisTemplate.execute(
                anyScript<List<*>>(),
                Mockito.eq(listOf("user_refresh_tokens:42")),
                Mockito.eq("2"),
                Mockito.eq(VALID_HASH)
            )
        ).thenReturn(listOf(HASH_1, HASH_2))

        repository.save(token)

        val scriptCaptor = ArgumentCaptor.forClass(RedisScript::class.java) as ArgumentCaptor<RedisScript<List<*>>>
        verify(stringRedisTemplate).execute(
            scriptCaptor.capture(),
            Mockito.eq(listOf("user_refresh_tokens:42")),
            Mockito.eq("2"),
            Mockito.eq(VALID_HASH)
        )
        assertEquals(List::class.java, scriptCaptor.value.resultType)
        assertTrue(scriptCaptor.value.scriptAsString.contains("ZCARD"))
        assertTrue(scriptCaptor.value.scriptAsString.contains("ZRANGE"))
        assertTrue(scriptCaptor.value.scriptAsString.contains("ZREM"))
        assertTrue(scriptCaptor.value.scriptAsString.contains("ARGV[2]"))

        verify(stringRedisTemplate).delete(listOf("refresh_token:$HASH_1", "refresh_token:$HASH_2"))
    }

    @Test
    fun testSave_WhenWithinMaxSessions_DoesNotDeleteAnyKeys() {
        ReflectionTestUtils.setField(repository, "maxSessionsPerUser", 2L)
        val token = RefreshToken(tokenHash = VALID_HASH, userId = 42L, createdAt = 1700000000000L)
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)
        `when`(
            stringRedisTemplate.execute(
                anyScript<List<*>>(),
                Mockito.eq(listOf("user_refresh_tokens:42")),
                Mockito.eq("2"),
                Mockito.eq(VALID_HASH)
            )
        ).thenReturn(emptyList<String>())

        repository.save(token)

        verify(stringRedisTemplate, never()).delete(Mockito.anyCollection<String>())
    }

    @Test
    fun testSave_WhenEvictionThrowsDataAccessException_CompletesSafely() {
        ReflectionTestUtils.setField(repository, "maxSessionsPerUser", 2L)
        val token = RefreshToken(tokenHash = VALID_HASH, userId = 42L, createdAt = 1700000000000L)
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)
        `when`(
            stringRedisTemplate.execute(
                anyScript<List<*>>(),
                Mockito.eq(listOf("user_refresh_tokens:42")),
                Mockito.eq("2"),
                Mockito.eq(VALID_HASH)
            )
        ).thenThrow(DataAccessResourceFailureException("transient redis error"))

        repository.save(token)

        verify(valueOperations).set(
            "refresh_token:$VALID_HASH",
            """{"userId":42,"createdAt":1700000000000}""",
            3600L,
            TimeUnit.SECONDS
        )
        verify(stringRedisTemplate, never()).delete(Mockito.anyCollection<String>())
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testConsume_WhenFound_ExecutesGetAndDeleteScriptAndRemovesFromZSet() {
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(valueOperations.get("user_tokens_revoked_before:42")).thenReturn(null)
        `when`(
            stringRedisTemplate.execute(
                anyScript<String>(),
                Mockito.eq(listOf("refresh_token:$VALID_HASH"))
            )
        ).thenReturn("""{"userId":42,"createdAt":1700000000000}""")

        val result = repository.consume(VALID_HASH)

        assertNotNull(result)
        assertEquals(VALID_HASH, result?.tokenHash)
        assertEquals(42L, result?.userId)
        assertEquals(1700000000000L, result?.createdAt)

        val scriptCaptor = ArgumentCaptor.forClass(RedisScript::class.java) as ArgumentCaptor<RedisScript<String>>
        verify(stringRedisTemplate).execute(scriptCaptor.capture(), Mockito.eq(listOf("refresh_token:$VALID_HASH")))
        assertEquals(String::class.java, scriptCaptor.value.resultType)
        assertTrue(scriptCaptor.value.scriptAsString.contains("GET"))
        assertTrue(scriptCaptor.value.scriptAsString.contains("DEL"))

        verify(zSetOperations).remove("user_refresh_tokens:42", VALID_HASH)
    }

    @Test
    fun testConsume_InvalidTokenHash_ReturnsNullWithoutRedisInteraction() {
        assertNull(repository.consume("short-invalid-hash"))
        verifyNoInteractions(stringRedisTemplate)
    }

    @Test
    fun testConsume_WhenZSetRemoveFails_StillReturnsToken() {
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)
        `when`(zSetOperations.remove("user_refresh_tokens:42", VALID_HASH))
            .thenThrow(DataAccessResourceFailureException("transient redis error"))
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(valueOperations.get("user_tokens_revoked_before:42")).thenReturn(null)
        `when`(
            stringRedisTemplate.execute(
                anyScript<String>(),
                Mockito.eq(listOf("refresh_token:$VALID_HASH"))
            )
        ).thenReturn("""{"userId":42,"createdAt":1700000000000}""")

        val result = repository.consume(VALID_HASH)

        assertNotNull(result)
        assertEquals(42L, result?.userId)
    }

    @Test
    fun testConsume_WhenTokenCreatedBeforeRevokedMarker_ReturnsNull() {
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(valueOperations.get("user_tokens_revoked_before:42")).thenReturn("1700000000000")
        `when`(
            stringRedisTemplate.execute(
                anyScript<String>(),
                Mockito.eq(listOf("refresh_token:$VALID_HASH"))
            )
        ).thenReturn("""{"userId":42,"createdAt":1700000000000}""")

        assertNull(repository.consume(VALID_HASH))
    }

    @Test
    fun testConsume_CorruptRevokedBeforeMarker_ReturnsNull() {
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(valueOperations.get("user_tokens_revoked_before:42")).thenReturn("not-a-timestamp")
        `when`(
            stringRedisTemplate.execute(
                anyScript<String>(),
                Mockito.eq(listOf("refresh_token:$VALID_HASH"))
            )
        ).thenReturn("""{"userId":42,"createdAt":1700000000000}""")

        assertNull(repository.consume(VALID_HASH))
    }

    @Test
    fun testConsume_RevokedBeforeReadFails_PropagatesDataAccessException() {
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(valueOperations.get("user_tokens_revoked_before:42"))
            .thenThrow(DataAccessResourceFailureException("redis read failure"))
        `when`(
            stringRedisTemplate.execute(
                anyScript<String>(),
                Mockito.eq(listOf("refresh_token:$VALID_HASH"))
            )
        ).thenReturn("""{"userId":42,"createdAt":1700000000000}""")

        assertThrows(DataAccessResourceFailureException::class.java) {
            repository.consume(VALID_HASH)
        }
    }

    @Test
    fun testConsume_WhenNotFound_ReturnsNullWithoutZRem() {
        `when`(
            stringRedisTemplate.execute(
                anyScript<String>(),
                Mockito.eq(listOf("refresh_token:$MISSING_HASH"))
            )
        ).thenReturn(null)

        assertNull(repository.consume(MISSING_HASH))
        verify(stringRedisTemplate, never()).opsForZSet()
    }

    @Test
    fun testConsume_WhenMalformedOrIncompleteJson_ReturnsNullSafely() {
        val badPayloads = listOf("{not-valid-json", "{}", "null", "", """{"userId":0,"createdAt":123}""")
        badPayloads.forEach { payload ->
            `when`(
                stringRedisTemplate.execute(
                    anyScript<String>(),
                    Mockito.eq(listOf("refresh_token:$BAD_HASH"))
                )
            ).thenReturn(payload)

            assertNull(repository.consume(BAD_HASH), "Expected null for payload: $payload")
        }
        verify(stringRedisTemplate, never()).opsForZSet()
    }

    @Test
    fun testDelete_WhenFound_RemovesFromZSetWithoutReadingRevokedBefore() {
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)
        `when`(
            stringRedisTemplate.execute(
                anyScript<String>(),
                Mockito.eq(listOf("refresh_token:$VALID_HASH"))
            )
        ).thenReturn("""{"userId":42,"createdAt":1700000000000}""")

        repository.delete(VALID_HASH)

        verify(zSetOperations).remove("user_refresh_tokens:42", VALID_HASH)
        verify(stringRedisTemplate, never()).opsForValue()
    }

    @Test
    fun testDelete_WhenAbsent_IsIdempotentNoOp() {
        `when`(
            stringRedisTemplate.execute(
                anyScript<String>(),
                Mockito.eq(listOf("refresh_token:$MISSING_HASH"))
            )
        ).thenReturn(null)

        repository.delete(MISSING_HASH)

        verify(stringRedisTemplate, never()).opsForZSet()
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testDeleteAllByUserId_SetsRevokedMarkerAndDeletesAllMemberKeysAndZSetKey() {
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)
        `when`(zSetOperations.range("user_refresh_tokens:42", 0L, -1L)).thenReturn(setOf(HASH_1, HASH_2))

        repository.deleteAllByUserId(42L)

        verify(valueOperations).set(
            Mockito.eq("user_tokens_revoked_before:42"),
            anyString(),
            Mockito.eq(3600L),
            Mockito.eq(TimeUnit.SECONDS)
        )
        val captor = ArgumentCaptor.forClass(Collection::class.java) as ArgumentCaptor<Collection<String>>
        verify(stringRedisTemplate).delete(captor.capture())
        val deletedKeys = captor.value
        assertEquals(3, deletedKeys.size)
        assertTrue(deletedKeys.contains("refresh_token:$HASH_1"))
        assertTrue(deletedKeys.contains("refresh_token:$HASH_2"))
        assertTrue(deletedKeys.contains("user_refresh_tokens:42"))
    }

    @Test
    fun testDeleteAllByUserId_WhenNoMembers_SetsRevokedMarkerAndSkipsDelete() {
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations)
        `when`(zSetOperations.range("user_refresh_tokens:42", 0L, -1L)).thenReturn(emptySet())

        repository.deleteAllByUserId(42L)

        verify(valueOperations).set(
            Mockito.eq("user_tokens_revoked_before:42"),
            anyString(),
            Mockito.eq(3600L),
            Mockito.eq(TimeUnit.SECONDS)
        )
        verify(stringRedisTemplate, never()).delete(Mockito.anyCollection<String>())
    }

    companion object {
        private const val VALID_HASH = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        private const val MISSING_HASH = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        private const val BAD_HASH = "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc"
        private const val HASH_1 = "1111111111111111111111111111111111111111111111111111111111111111"
        private const val HASH_2 = "2222222222222222222222222222222222222222222222222222222222222222"
    }
}
