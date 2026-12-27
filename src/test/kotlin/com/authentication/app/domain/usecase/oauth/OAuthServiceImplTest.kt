package com.authentication.app.domain.usecase.oauth

import com.authentication.app.domain.ACCESS_TOKEN_EXPIRED_DURATION
import com.authentication.app.domain.REFRESH_TOKEN_BYTE_LENGTH
import com.authentication.app.domain.entity.AccessTokenPayload
import com.authentication.app.domain.entity.RefreshToken
import com.authentication.app.domain.entity.User
import com.authentication.app.domain.repository.RefreshTokenRepository
import com.authentication.app.domain.repository.UserRepository
import com.authentication.app.domain.usecase.oauth.inputdata.CredentialData
import com.authentication.app.domain.utils.GoogleUtil
import com.authentication.app.domain.utils.JWTEncoder
import com.authentication.app.domain.utils.JsonMapper
import com.authentication.app.domain.utils.PasswordCrypto
import com.authentication.app.domain.utils.SecureRandomUtils
import com.authentication.app.domain.utils.TokenHasher
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentCaptor
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.Mockito
import org.mockito.Mockito.`when`
import org.mockito.Mockito.anyLong
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.junit.jupiter.MockitoExtension

@ExtendWith(MockitoExtension::class)
class OAuthServiceImplTest {

    @Mock
    private lateinit var passwordCrypto: PasswordCrypto

    @Mock
    private lateinit var userRepository: UserRepository

    @Mock
    private lateinit var jwtEncoder: JWTEncoder

    @Mock
    private lateinit var jsonMapper: JsonMapper

    @Mock
    private lateinit var googleUtil: GoogleUtil

    @Mock
    private lateinit var secureRandomUtils: SecureRandomUtils

    @Mock
    private lateinit var tokenHasher: TokenHasher

    @Mock
    private lateinit var refreshTokenRepository: RefreshTokenRepository

    @InjectMocks
    private lateinit var service: OAuthServiceImpl

    private val dummyAccessPayload = AccessTokenPayload(0L, 0L, expireDate = 0L)
    private val dummyRefreshToken = RefreshToken("", 0L, 0L)
    private val dummyUser = User()

    private fun <T> anyObject(default: T): T {
        Mockito.any<T>()
        return default
    }

    private fun anyStringVal(): String {
        Mockito.anyString()
        return ""
    }

    private fun <T> capture(captor: ArgumentCaptor<T>, default: T): T {
        captor.capture()
        return default
    }

    @Test
    fun testRequestAccessToken_ByCredential_Success_StoresHashedTokenAndReturnsRaw() {
        val user = User(userId = 10L, email = "user@example.com", hashPassword = "hashed_password", isBlocked = false)
        `when`(userRepository.getUser("user@example.com")).thenReturn(user)
        `when`(passwordCrypto.matchPassword("secret", "hashed_password")).thenReturn(true)
        `when`(jsonMapper.toJson(anyObject(dummyAccessPayload))).thenReturn("{}")
        `when`(jwtEncoder.encode("{}")).thenReturn("access_jwt")
        `when`(secureRandomUtils.generateSecureToken(REFRESH_TOKEN_BYTE_LENGTH)).thenReturn("raw_refresh_token")
        `when`(tokenHasher.hash("raw_refresh_token")).thenReturn("hashed_refresh_token")

        val result = service.requestAccessToken(CredentialData("user@example.com", "secret"))

        assertEquals("access_jwt", result.accessToken)
        assertEquals("raw_refresh_token", result.refreshToken)

        val captor = ArgumentCaptor.forClass(RefreshToken::class.java)
        verify(refreshTokenRepository).save(capture(captor, dummyRefreshToken))
        assertEquals("hashed_refresh_token", captor.value.tokenHash)
        assertNotEquals("raw_refresh_token", captor.value.tokenHash)
        assertEquals(10L, captor.value.userId)
    }

    @Test
    fun testRequestAccessToken_ByCredential_BlockedUser_ThrowsUnAuthorized() {
        val blockedUser = User(userId = 10L, email = "blocked@example.com", hashPassword = "hash", isBlocked = true)
        `when`(userRepository.getUser("blocked@example.com")).thenReturn(blockedUser)
        `when`(passwordCrypto.matchPassword("secret", "hash")).thenReturn(true)

        assertThrows(UnAuthorizedException::class.java) {
            service.requestAccessToken(CredentialData("blocked@example.com", "secret"))
        }
        verify(refreshTokenRepository, never()).save(anyObject(dummyRefreshToken))
    }

    @Test
    fun testRequestAccessToken_ByCredential_UserNotFound_ThrowsUnAuthorized() {
        `when`(userRepository.getUser("missing@example.com")).thenReturn(null)

        assertThrows(UnAuthorizedException::class.java) {
            service.requestAccessToken(CredentialData("missing@example.com", "secret"))
        }
        verify(passwordCrypto).matchDummyPassword("secret")
        verify(refreshTokenRepository, never()).save(anyObject(dummyRefreshToken))
    }

    @Test
    fun testRequestAccessToken_ByRefreshToken_RotatesTokenAtomically() {
        val existingToken = RefreshToken(tokenHash = "old_hash", userId = 10L, createdAt = 1000L)
        val user = User(userId = 10L, email = "user@example.com", isBlocked = false)

        `when`(tokenHasher.hash("old_raw")).thenReturn("old_hash")
        `when`(refreshTokenRepository.consume("old_hash")).thenReturn(existingToken)
        `when`(userRepository.getUserById(10L)).thenReturn(user)
        `when`(jsonMapper.toJson(anyObject(dummyAccessPayload))).thenReturn("{}")
        `when`(jwtEncoder.encode("{}")).thenReturn("new_access_jwt")
        `when`(secureRandomUtils.generateSecureToken(REFRESH_TOKEN_BYTE_LENGTH)).thenReturn("new_raw")
        `when`(tokenHasher.hash("new_raw")).thenReturn("new_hash")

        val result = service.requestAccessToken("old_raw")

        assertEquals("new_access_jwt", result.accessToken)
        assertEquals("new_raw", result.refreshToken)

        verify(refreshTokenRepository).consume("old_hash")
        val captor = ArgumentCaptor.forClass(RefreshToken::class.java)
        verify(refreshTokenRepository).save(capture(captor, dummyRefreshToken))
        assertEquals("new_hash", captor.value.tokenHash)
        assertEquals(10L, captor.value.userId)
    }

    @Test
    fun testRequestAccessToken_ByRefreshToken_Blank_ThrowsUnAuthorized() {
        assertThrows(UnAuthorizedException::class.java) {
            service.requestAccessToken("   ")
        }
        verify(tokenHasher, never()).hash(anyStringVal())
        verify(refreshTokenRepository, never()).consume(anyStringVal())
    }

    @Test
    fun testRequestAccessToken_ByRefreshToken_NotFoundOrExpiredOrLegacyJwt_ThrowsUnAuthorized() {
        `when`(tokenHasher.hash("invalid_or_legacy")).thenReturn("invalid_hash")
        `when`(refreshTokenRepository.consume("invalid_hash")).thenReturn(null)

        assertThrows(UnAuthorizedException::class.java) {
            service.requestAccessToken("invalid_or_legacy")
        }
        verify(userRepository, never()).getUserById(anyLong())
        verify(refreshTokenRepository, never()).save(anyObject(dummyRefreshToken))
    }

    @Test
    fun testRequestAccessToken_ByRefreshToken_BlockedUserAfterConsume_ThrowsUnAuthorized() {
        val existingToken = RefreshToken(tokenHash = "old_hash", userId = 10L, createdAt = 1000L)
        val blockedUser = User(userId = 10L, email = "user@example.com", isBlocked = true)

        `when`(tokenHasher.hash("old_raw")).thenReturn("old_hash")
        `when`(refreshTokenRepository.consume("old_hash")).thenReturn(existingToken)
        `when`(userRepository.getUserById(10L)).thenReturn(blockedUser)

        assertThrows(UnAuthorizedException::class.java) {
            service.requestAccessToken("old_raw")
        }
        verify(refreshTokenRepository, never()).save(anyObject(dummyRefreshToken))
    }

    @Test
    fun testRequestAccessTokenWithGoogleToken_ExistingUser_IssuesTokensOnce() {
        val googleUser = User(email = "g@example.com", displayName = "Google User", emailverified = true)
        val existingUser = User(userId = 20L, email = "g@example.com", isBlocked = false)

        `when`(googleUtil.verifyToken("google_id_token")).thenReturn(googleUser)
        `when`(userRepository.getUser("g@example.com")).thenReturn(existingUser)
        `when`(jsonMapper.toJson(anyObject(dummyAccessPayload))).thenReturn("{}")
        `when`(jwtEncoder.encode("{}")).thenReturn("access_jwt")
        `when`(secureRandomUtils.generateSecureToken(REFRESH_TOKEN_BYTE_LENGTH)).thenReturn("raw_rt")
        `when`(tokenHasher.hash("raw_rt")).thenReturn("hash_rt")

        val result = service.requestAccessTokenWithGoogleToken("google_id_token")

        assertEquals("access_jwt", result?.accessToken)
        assertEquals("raw_rt", result?.refreshToken)
        verify(refreshTokenRepository).save(anyObject(dummyRefreshToken))
        verify(refreshTokenRepository, never()).consume(anyStringVal())
    }

    @Test
    fun testRequestAccessTokenWithGoogleToken_InvalidToken_ReturnsNull() {
        `when`(googleUtil.verifyToken("bad_token")).thenReturn(null)

        val result = service.requestAccessTokenWithGoogleToken("bad_token")

        assertNull(result)
        verify(refreshTokenRepository, never()).save(anyObject(dummyRefreshToken))
    }

    @Test
    fun testRequestAccessTokenWithGoogleToken_BlockedUser_ThrowsUnAuthorized() {
        val googleUser = User(email = "g@example.com", displayName = "Google User", emailverified = true)
        val blockedUser = User(userId = 20L, email = "g@example.com", isBlocked = true)

        `when`(googleUtil.verifyToken("google_id_token")).thenReturn(googleUser)
        `when`(userRepository.getUser("g@example.com")).thenReturn(blockedUser)

        assertThrows(UnAuthorizedException::class.java) {
            service.requestAccessTokenWithGoogleToken("google_id_token")
        }
        verify(refreshTokenRepository, never()).save(anyObject(dummyRefreshToken))
    }

    @Test
    fun testRequestAccessTokenWithGoogleToken_NewUser_CreatesUserAndIssuesTokens() {
        val googleUser = User(email = "new@example.com", displayName = "New User", emailverified = true)
        val savedUser = User(userId = 30L, email = "new@example.com", displayName = "New User", isBlocked = false)

        `when`(googleUtil.verifyToken("google_id_token")).thenReturn(googleUser)
        `when`(userRepository.getUser("new@example.com")).thenReturn(null)
        `when`(passwordCrypto.generateNewPassword(12)).thenReturn("random12")
        `when`(passwordCrypto.hashPassword("random12")).thenReturn("hashed_random12")
        `when`(userRepository.save(anyObject(dummyUser))).thenReturn(savedUser)
        `when`(jsonMapper.toJson(anyObject(dummyAccessPayload))).thenReturn("{}")
        `when`(jwtEncoder.encode("{}")).thenReturn("access_jwt")
        `when`(secureRandomUtils.generateSecureToken(REFRESH_TOKEN_BYTE_LENGTH)).thenReturn("raw_rt")
        `when`(tokenHasher.hash("raw_rt")).thenReturn("hash_rt")

        val result = service.requestAccessTokenWithGoogleToken("google_id_token")

        assertEquals("access_jwt", result?.accessToken)
        assertEquals("raw_rt", result?.refreshToken)
        verify(refreshTokenRepository).save(anyObject(dummyRefreshToken))
    }

    @Test
    fun testRequestAccessToken_ByCredential_WrongPassword_ThrowsUnAuthorized() {
        val user = User(userId = 10L, email = "user@example.com", hashPassword = "hash", isBlocked = false)
        `when`(userRepository.getUser("user@example.com")).thenReturn(user)
        `when`(passwordCrypto.matchPassword("wrong", "hash")).thenReturn(false)

        assertThrows(UnAuthorizedException::class.java) {
            service.requestAccessToken(CredentialData("user@example.com", "wrong"))
        }
        verify(refreshTokenRepository, never()).save(anyObject(dummyRefreshToken))
    }

    @Test
    fun testRequestAccessToken_ByRefreshToken_UserNotFoundAfterConsume_ThrowsUnAuthorized() {
        val existingToken = RefreshToken(tokenHash = "old_hash", userId = 10L, createdAt = 1000L)
        `when`(tokenHasher.hash("old_raw")).thenReturn("old_hash")
        `when`(refreshTokenRepository.consume("old_hash")).thenReturn(existingToken)
        `when`(userRepository.getUserById(10L)).thenReturn(null)

        assertThrows(UnAuthorizedException::class.java) {
            service.requestAccessToken("old_raw")
        }
        verify(refreshTokenRepository, never()).save(anyObject(dummyRefreshToken))
    }

    @Test
    fun testRequestAccessTokenWithGoogleToken_UnverifiedEmail_ThrowsUnAuthorized() {
        val unverifiedGoogleUser = User(email = "g@example.com", displayName = "Google User", emailverified = false)
        `when`(googleUtil.verifyToken("google_id_token")).thenReturn(unverifiedGoogleUser)

        assertThrows(UnAuthorizedException::class.java) {
            service.requestAccessTokenWithGoogleToken("google_id_token")
        }
        verify(refreshTokenRepository, never()).save(anyObject(dummyRefreshToken))
    }

    @Test
    fun testIssueTokens_EncodesAccessPayloadWithExpectedExpiration() {
        `when`(jsonMapper.toJson(anyObject(dummyAccessPayload))).thenReturn("{}")
        `when`(jwtEncoder.encode("{}")).thenReturn("access_jwt")
        `when`(secureRandomUtils.generateSecureToken(REFRESH_TOKEN_BYTE_LENGTH)).thenReturn("raw_rt")
        `when`(tokenHasher.hash("raw_rt")).thenReturn("hash_rt")

        val result = service.issueTokens(77L)

        assertEquals("access_jwt", result.accessToken)
        assertEquals("raw_rt", result.refreshToken)
        val payloadCaptor = ArgumentCaptor.forClass(AccessTokenPayload::class.java)
        verify(jsonMapper).toJson(capture(payloadCaptor, dummyAccessPayload))
        assertEquals(77L, payloadCaptor.value.userId)
        assertEquals(ACCESS_TOKEN_EXPIRED_DURATION, payloadCaptor.value.expireDate - payloadCaptor.value.issueDate)
    }

    @Test
    fun testLogout_ValidToken_HashesAndDeletes() {
        `when`(tokenHasher.hash("raw_rt")).thenReturn("hash_rt")

        service.logout("raw_rt")

        verify(refreshTokenRepository).delete("hash_rt")
    }

    @Test
    fun testLogout_BlankToken_ThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            service.logout("   ")
        }
        verify(refreshTokenRepository, never()).delete(anyStringVal())
    }
}
