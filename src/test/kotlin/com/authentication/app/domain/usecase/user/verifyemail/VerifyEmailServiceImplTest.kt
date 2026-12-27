package com.authentication.app.domain.usecase.user.verifyemail

import com.authentication.app.domain.entity.EmailVerificationPayload
import com.authentication.app.domain.entity.User
import com.authentication.app.domain.repository.UserRepository
import com.authentication.app.domain.usecase.oauth.OAuthService
import com.authentication.app.domain.usecase.oauth.ouputdata.TokenData
import com.authentication.app.domain.utils.Encryptor
import com.authentication.app.domain.utils.JsonMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.Mockito.`when`
import org.mockito.Mockito.anyLong
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.junit.jupiter.MockitoExtension

@ExtendWith(MockitoExtension::class)
class VerifyEmailServiceImplTest {

    @Mock
    private lateinit var userRepository: UserRepository

    @Mock
    private lateinit var encryptor: Encryptor

    @Mock
    private lateinit var jsonMapper: JsonMapper

    @Mock
    private lateinit var oAuthService: OAuthService

    @InjectMocks
    private lateinit var service: VerifyEmailServiceImpl

    @Test
    fun testVerify_ValidTokenAndUnblockedUser_MarksVerifiedAndIssuesTokens() {
        val futureTime = System.currentTimeMillis() + 60_000L
        val payload = EmailVerificationPayload("EMAIL_VERIFICATION", 42L, futureTime)
        val user = User(userId = 42L, email = "user@example.com", isBlocked = false)
        val expectedToken = TokenData("access_jwt", "raw_rt", futureTime)

        `when`(encryptor.decrypt("enc_token")).thenReturn("{}")
        `when`(jsonMapper.parseJsonToEmailVerificationPayload("{}")).thenReturn(payload)
        `when`(userRepository.getUserById(42L)).thenReturn(user)
        `when`(oAuthService.issueTokens(42L)).thenReturn(expectedToken)

        val result = service.verify("enc_token")

        assertEquals(expectedToken, result)
        verify(userRepository).updateEmailVerified(42L)
        verify(oAuthService).issueTokens(42L)
    }

    @Test
    fun testVerify_ExpiredToken_ThrowsIllegalArgumentException() {
        val pastTime = System.currentTimeMillis() - 60_000L
        val payload = EmailVerificationPayload("EMAIL_VERIFICATION", 42L, pastTime)

        `when`(encryptor.decrypt("enc_token")).thenReturn("{}")
        `when`(jsonMapper.parseJsonToEmailVerificationPayload("{}")).thenReturn(payload)

        assertThrows(IllegalArgumentException::class.java) {
            service.verify("enc_token")
        }
        verify(userRepository, never()).updateEmailVerified(anyLong())
        verify(oAuthService, never()).issueTokens(anyLong())
    }

    @Test
    fun testVerify_BlockedUser_ThrowsIllegalArgumentException() {
        val futureTime = System.currentTimeMillis() + 60_000L
        val payload = EmailVerificationPayload("EMAIL_VERIFICATION", 42L, futureTime)
        val blockedUser = User(userId = 42L, email = "user@example.com", isBlocked = true)

        `when`(encryptor.decrypt("enc_token")).thenReturn("{}")
        `when`(jsonMapper.parseJsonToEmailVerificationPayload("{}")).thenReturn(payload)
        `when`(userRepository.getUserById(42L)).thenReturn(blockedUser)

        assertThrows(IllegalArgumentException::class.java) {
            service.verify("enc_token")
        }
        verify(userRepository, never()).updateEmailVerified(anyLong())
        verify(oAuthService, never()).issueTokens(anyLong())
    }

    @Test
    fun testVerify_UserNotFound_ThrowsIllegalArgumentException() {
        val futureTime = System.currentTimeMillis() + 60_000L
        val payload = EmailVerificationPayload("EMAIL_VERIFICATION", 42L, futureTime)

        `when`(encryptor.decrypt("enc_token")).thenReturn("{}")
        `when`(jsonMapper.parseJsonToEmailVerificationPayload("{}")).thenReturn(payload)
        `when`(userRepository.getUserById(42L)).thenReturn(null)

        assertThrows(IllegalArgumentException::class.java) {
            service.verify("enc_token")
        }
        verify(userRepository, never()).updateEmailVerified(anyLong())
        verify(oAuthService, never()).issueTokens(anyLong())
    }

    @Test
    fun testVerify_AlreadyVerifiedUser_ThrowsIllegalArgumentException() {
        val futureTime = System.currentTimeMillis() + 60_000L
        val payload = EmailVerificationPayload("EMAIL_VERIFICATION", 42L, futureTime)
        val verifiedUser = User(userId = 42L, email = "user@example.com", isBlocked = false, emailverified = true)

        `when`(encryptor.decrypt("enc_token")).thenReturn("{}")
        `when`(jsonMapper.parseJsonToEmailVerificationPayload("{}")).thenReturn(payload)
        `when`(userRepository.getUserById(42L)).thenReturn(verifiedUser)

        assertThrows(IllegalArgumentException::class.java) {
            service.verify("enc_token")
        }
        verify(userRepository, never()).updateEmailVerified(anyLong())
        verify(oAuthService, never()).issueTokens(anyLong())
    }

    @Test
    fun testVerify_WrongTokenType_ThrowsIllegalArgumentException() {
        val futureTime = System.currentTimeMillis() + 60_000L
        val payload = EmailVerificationPayload("RESET_PASSWORD", 42L, futureTime)

        `when`(encryptor.decrypt("enc_token")).thenReturn("{}")
        `when`(jsonMapper.parseJsonToEmailVerificationPayload("{}")).thenReturn(payload)

        assertThrows(IllegalArgumentException::class.java) {
            service.verify("enc_token")
        }
        verify(userRepository, never()).updateEmailVerified(anyLong())
        verify(oAuthService, never()).issueTokens(anyLong())
    }
}
