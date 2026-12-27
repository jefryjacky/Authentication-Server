package com.authentication.app.domain.usecase.user.getusers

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
import org.mockito.Mockito.anyInt
import org.mockito.Mockito.anyLong
import org.mockito.Mockito.anyString
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.junit.jupiter.MockitoExtension

@ExtendWith(MockitoExtension::class)
class GetUsersServiceImplTest {

    @Mock
    private lateinit var userRepository: UserRepository

    @Mock
    private lateinit var jwtEncoder: JWTEncoder

    @Mock
    private lateinit var jsonMapper: JsonMapper

    @InjectMocks
    private lateinit var service: GetUsersServiceImpl

    @Test
    fun testExecute_ValidUnblockedAdminToken_ReturnsUsers() {
        val now = System.currentTimeMillis()
        val payload = AccessTokenPayload(1L, now, TokenType.ACCESS, now + 60_000L)
        val admin = User(userId = 1L, email = "admin@example.com", isBlocked = false, role = Role.ADMIN)
        val expected = Pair(listOf(admin), 1)

        `when`(jwtEncoder.decodeToString("admin_jwt")).thenReturn("{}")
        `when`(jsonMapper.parseJsonToAccessTokenPayload("{}")).thenReturn(payload)
        `when`(userRepository.getUserById(1L)).thenReturn(admin)
        `when`(userRepository.getUsers("", 1, 10)).thenReturn(expected)

        val result = service.execute("admin_jwt", "", 1, 10)

        assertEquals(expected, result)
    }

    @Test
    fun testExecute_ExpiredToken_ThrowsIllegalAccessException() {
        val now = System.currentTimeMillis()
        val payload = AccessTokenPayload(1L, now - 120_000L, TokenType.ACCESS, now - 60_000L)

        `when`(jwtEncoder.decodeToString("expired_jwt")).thenReturn("{}")
        `when`(jsonMapper.parseJsonToAccessTokenPayload("{}")).thenReturn(payload)

        assertThrows(IllegalAccessException::class.java) {
            service.execute("expired_jwt", "", 1, 10)
        }
        verify(userRepository, never()).getUserById(anyLong())
    }

    @Test
    fun testExecute_BlockedAdmin_ThrowsIllegalAccessException() {
        val now = System.currentTimeMillis()
        val payload = AccessTokenPayload(1L, now, TokenType.ACCESS, now + 60_000L)
        val blockedAdmin = User(userId = 1L, email = "admin@example.com", isBlocked = true, role = Role.ADMIN)

        `when`(jwtEncoder.decodeToString("admin_jwt")).thenReturn("{}")
        `when`(jsonMapper.parseJsonToAccessTokenPayload("{}")).thenReturn(payload)
        `when`(userRepository.getUserById(1L)).thenReturn(blockedAdmin)

        assertThrows(IllegalAccessException::class.java) {
            service.execute("admin_jwt", "", 1, 10)
        }
        verify(userRepository, never()).getUsers(anyString(), anyInt(), anyInt())
    }

    @Test
    fun testExecute_MalformedToken_ThrowsIllegalAccessException() {
        `when`(jwtEncoder.decodeToString("bad_jwt")).thenThrow(IllegalArgumentException("invalid token"))

        assertThrows(IllegalAccessException::class.java) {
            service.execute("bad_jwt", "", 1, 10)
        }
        verify(userRepository, never()).getUserById(anyLong())
    }
}
