package com.authentication.app.domain.usecase.user.getuser

import com.authentication.app.domain.entity.AccessTokenPayload
import com.authentication.app.domain.entity.Role
import com.authentication.app.domain.entity.TokenType
import com.authentication.app.domain.entity.User
import com.authentication.app.domain.repository.UserRepository
import com.authentication.app.domain.utils.JWTEncoder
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
class GetUserServiceImplTest {

    @Mock
    private lateinit var userRepository: UserRepository

    @Mock
    private lateinit var jwtEncoder: JWTEncoder

    @Mock
    private lateinit var jsonMapper: JsonMapper

    @InjectMocks
    private lateinit var service: GetUserServiceImpl

    @Test
    fun testExecute_ValidNonExpiredToken_ReturnsUser() {
        val now = System.currentTimeMillis()
        val payload = AccessTokenPayload(10L, now, TokenType.ACCESS, now + 60_000L)
        val user = User(userId = 10L, email = "user@example.com", isBlocked = false, role = Role.USER)

        `when`(jwtEncoder.decodeToString("valid_jwt")).thenReturn("{}")
        `when`(jsonMapper.parseJsonToAccessTokenPayload("{}")).thenReturn(payload)
        `when`(userRepository.getUserById(10L)).thenReturn(user)

        val result = service.execute("valid_jwt", null)

        assertEquals(user, result)
    }

    @Test
    fun testExecute_ExpiredToken_ThrowsIllegalAccessException() {
        val now = System.currentTimeMillis()
        val payload = AccessTokenPayload(10L, now - 120_000L, TokenType.ACCESS, now - 60_000L)

        `when`(jwtEncoder.decodeToString("expired_jwt")).thenReturn("{}")
        `when`(jsonMapper.parseJsonToAccessTokenPayload("{}")).thenReturn(payload)

        assertThrows(IllegalAccessException::class.java) {
            service.execute("expired_jwt", null)
        }
        verify(userRepository, never()).getUserById(anyLong())
    }

    @Test
    fun testExecute_MalformedToken_ThrowsIllegalAccessException() {
        `when`(jwtEncoder.decodeToString("bad_jwt")).thenThrow(IllegalArgumentException("invalid token"))

        assertThrows(IllegalAccessException::class.java) {
            service.execute("bad_jwt", null)
        }
        verify(userRepository, never()).getUserById(anyLong())
    }
}
