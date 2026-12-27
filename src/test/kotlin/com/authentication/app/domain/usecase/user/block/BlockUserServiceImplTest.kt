package com.authentication.app.domain.usecase.user.block

import com.authentication.app.domain.entity.User
import com.authentication.app.domain.repository.RefreshTokenRepository
import com.authentication.app.domain.repository.UserRepository
import com.authentication.app.domain.usecase.user.getuser.GetUserService
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.Mockito.`when`
import org.mockito.Mockito.anyLong
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.junit.jupiter.MockitoExtension

@ExtendWith(MockitoExtension::class)
class BlockUserServiceImplTest {

    @Mock
    private lateinit var userRepository: UserRepository

    @Mock
    private lateinit var getUserService: GetUserService

    @Mock
    private lateinit var refreshTokenRepository: RefreshTokenRepository

    @InjectMocks
    private lateinit var service: BlockUserServiceImpl

    @Test
    fun testExecute_ValidAdminRequest_BlocksUserAndRevokesAllTokens() {
        val targetUser = User(userId = 99L, email = "target@example.com")
        `when`(getUserService.execute("admin_jwt", 99L)).thenReturn(targetUser)

        service.execute("admin_jwt", 99L)

        val order = inOrder(userRepository, refreshTokenRepository)
        order.verify(userRepository).updateUserBlocked(99L)
        order.verify(refreshTokenRepository).deleteAllByUserId(99L)
    }

    @Test
    fun testExecute_Unauthorized_DoesNotBlockOrRevokeTokens() {
        `when`(getUserService.execute("user_jwt", 99L)).thenAnswer { throw IllegalAccessException("unauthorized") }

        assertThrows(IllegalAccessException::class.java) {
            service.execute("user_jwt", 99L)
        }
        verify(userRepository, never()).updateUserBlocked(anyLong())
        verify(refreshTokenRepository, never()).deleteAllByUserId(anyLong())
    }

    @Test
    fun testExecute_UserNotFound_DoesNotBlockOrRevokeTokens() {
        `when`(getUserService.execute("admin_jwt", 99L)).thenAnswer { throw IllegalArgumentException("not found") }

        assertThrows(IllegalArgumentException::class.java) {
            service.execute("admin_jwt", 99L)
        }
        verify(userRepository, never()).updateUserBlocked(anyLong())
        verify(refreshTokenRepository, never()).deleteAllByUserId(anyLong())
    }
}
