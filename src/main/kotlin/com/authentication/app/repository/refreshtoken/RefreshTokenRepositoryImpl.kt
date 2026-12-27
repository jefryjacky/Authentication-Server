package com.authentication.app.repository.refreshtoken

import com.authentication.app.domain.entity.RefreshToken
import com.authentication.app.domain.repository.RefreshTokenRepository
import com.google.gson.Gson
import com.google.gson.JsonParseException
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.dao.DataAccessException
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.stereotype.Repository
import java.util.concurrent.TimeUnit
import javax.annotation.PostConstruct

@Repository
class RefreshTokenRepositoryImpl : RefreshTokenRepository {

    @Autowired
    private lateinit var stringRedisTemplate: StringRedisTemplate

    @Value("\${refresh.token.ttl.seconds:7257600}")
    private var refreshTokenTtlSeconds: Long = DEFAULT_REFRESH_TOKEN_TTL_SECONDS

    @Value("\${refresh.token.max.sessions.per.user:20}")
    private var maxSessionsPerUser: Long = DEFAULT_MAX_SESSIONS_PER_USER

    private val logger = LoggerFactory.getLogger(RefreshTokenRepositoryImpl::class.java)
    private val gson = Gson()

    private val getAndDeleteScript = DefaultRedisScript<String>().apply {
        setScriptText(GET_AND_DELETE_LUA_SCRIPT)
        resultType = String::class.java
    }

    private val evictOverflowScript = DefaultRedisScript<List<*>>().apply {
        setScriptText(EVICT_OVERFLOW_LUA_SCRIPT)
        resultType = List::class.java
    }

    @PostConstruct
    fun validateConfig() {
        require(refreshTokenTtlSeconds in 1..MAX_REFRESH_TOKEN_TTL_SECONDS) {
            "refresh.token.ttl.seconds must be between 1 and $MAX_REFRESH_TOKEN_TTL_SECONDS"
        }
        require(maxSessionsPerUser >= 1L) {
            "refresh.token.max.sessions.per.user must be at least 1"
        }
    }

    override fun save(refreshToken: RefreshToken) {
        validateConfig()
        require(SHA256_HEX_REGEX.matches(refreshToken.tokenHash)) {
            "tokenHash must be a 64-character lowercase SHA-256 hex string"
        }
        val tokenKey = buildTokenKey(refreshToken.tokenHash)
        val userTokensKey = buildUserTokensKey(refreshToken.userId)
        val valueJson = gson.toJson(RefreshTokenRedisValue(refreshToken.userId, refreshToken.createdAt))
        val now = System.currentTimeMillis()
        val expiresAt = now + TimeUnit.SECONDS.toMillis(refreshTokenTtlSeconds)

        // Write secondary index first so a partial failure never leaves an active unindexed (orphan) token.
        val zSetOps = stringRedisTemplate.opsForZSet()
        zSetOps.removeRangeByScore(userTokensKey, Double.NEGATIVE_INFINITY, now.toDouble())
        zSetOps.add(userTokensKey, refreshToken.tokenHash, expiresAt.toDouble())
        stringRedisTemplate.expire(userTokensKey, refreshTokenTtlSeconds, TimeUnit.SECONDS)
        stringRedisTemplate.opsForValue().set(tokenKey, valueJson, refreshTokenTtlSeconds, TimeUnit.SECONDS)

        try {
            val evictedHashes: List<*>? = stringRedisTemplate.execute(
                evictOverflowScript,
                listOf(userTokensKey),
                maxSessionsPerUser.toString(),
                refreshToken.tokenHash
            )
            val hashesToDelete = evictedHashes?.mapNotNull { it?.toString() }
            if (!hashesToDelete.isNullOrEmpty()) {
                stringRedisTemplate.delete(hashesToDelete.map { buildTokenKey(it) })
            }
        } catch (e: DataAccessException) {
            logger.warn("Failed to evict excess refresh token sessions for userId={}", refreshToken.userId, e)
        }
    }

    override fun consume(tokenHash: String): RefreshToken? {
        val refreshToken = removeTokenAndIndex(tokenHash) ?: return null

        // Fail-closed: propagate DataAccessException if revoked_before cannot be read,
        // and reject tokens when the marker is corrupt or createdAt <= revokedBefore.
        val revokedBeforeStr = stringRedisTemplate.opsForValue().get(buildRevokedBeforeKey(refreshToken.userId))
        if (revokedBeforeStr != null) {
            val revokedBefore = revokedBeforeStr.toLongOrNull() ?: return null
            if (refreshToken.createdAt <= revokedBefore) {
                return null
            }
        }

        return refreshToken
    }

    override fun delete(tokenHash: String) {
        removeTokenAndIndex(tokenHash)
    }

    private fun removeTokenAndIndex(tokenHash: String): RefreshToken? {
        if (!SHA256_HEX_REGEX.matches(tokenHash)) {
            return null
        }
        val tokenKey = buildTokenKey(tokenHash)
        val valueJson: String? = stringRedisTemplate.execute(getAndDeleteScript, listOf(tokenKey))
        if (valueJson == null) {
            return null
        }

        val redisValue = try {
            gson.fromJson(valueJson, RefreshTokenRedisValue::class.java)
        } catch (e: JsonParseException) {
            return null
        } ?: return null

        val userId = redisValue.userId
        val createdAt = redisValue.createdAt
        if (userId == null || userId <= 0L || createdAt == null || createdAt <= 0L) {
            return null
        }

        val userTokensKey = buildUserTokensKey(userId)
        try {
            stringRedisTemplate.opsForZSet().remove(userTokensKey, tokenHash)
        } catch (e: DataAccessException) {
            logger.warn("Failed to remove consumed refresh token hash from secondary index for userId={}", userId, e)
        }

        return RefreshToken(
            tokenHash = tokenHash,
            userId = userId,
            createdAt = createdAt
        )
    }

    override fun deleteAllByUserId(userId: Long) {
        validateConfig()
        val now = System.currentTimeMillis()
        stringRedisTemplate.opsForValue().set(
            buildRevokedBeforeKey(userId),
            now.toString(),
            refreshTokenTtlSeconds,
            TimeUnit.SECONDS
        )

        val userTokensKey = buildUserTokensKey(userId)
        val tokenHashes = stringRedisTemplate.opsForZSet().range(userTokensKey, 0L, -1L)
        if (tokenHashes.isNullOrEmpty()) {
            return
        }
        val keysToDelete = ArrayList<String>(tokenHashes.size + 1)
        tokenHashes.forEach { hash ->
            keysToDelete.add(buildTokenKey(hash))
        }
        keysToDelete.add(userTokensKey)
        stringRedisTemplate.delete(keysToDelete)
    }

    private fun buildTokenKey(tokenHash: String): String = "$TOKEN_KEY_PREFIX$tokenHash"

    private fun buildUserTokensKey(userId: Long): String = "$USER_TOKENS_KEY_PREFIX$userId"

    private fun buildRevokedBeforeKey(userId: Long): String = "$USER_REVOKED_BEFORE_KEY_PREFIX$userId"

    private data class RefreshTokenRedisValue(
        val userId: Long? = null,
        val createdAt: Long? = null
    )

    companion object {
        private const val DEFAULT_REFRESH_TOKEN_TTL_SECONDS = 7257600L
        private const val DEFAULT_MAX_SESSIONS_PER_USER = 20L
        private const val MAX_REFRESH_TOKEN_TTL_SECONDS = 31536000L // 365 days
        private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
        private const val TOKEN_KEY_PREFIX = "refresh_token:"
        private const val USER_TOKENS_KEY_PREFIX = "user_refresh_tokens:"
        private const val USER_REVOKED_BEFORE_KEY_PREFIX = "user_tokens_revoked_before:"
        private const val GET_AND_DELETE_LUA_SCRIPT =
            "local val = redis.call('GET', KEYS[1]) if not val then return nil end redis.call('DEL', KEYS[1]) return val"
        private const val EVICT_OVERFLOW_LUA_SCRIPT = """
            local count = redis.call('ZCARD', KEYS[1])
            local maxSessions = tonumber(ARGV[1])
            if count <= maxSessions then
                return {}
            end
            local overflow = count - maxSessions
            local candidates = redis.call('ZRANGE', KEYS[1], 0, overflow)
            local evicted = {}
            for _, member in ipairs(candidates) do
                if member ~= ARGV[2] and #evicted < overflow then
                    redis.call('ZREM', KEYS[1], member)
                    table.insert(evicted, member)
                end
            end
            return evicted
        """
    }
}
