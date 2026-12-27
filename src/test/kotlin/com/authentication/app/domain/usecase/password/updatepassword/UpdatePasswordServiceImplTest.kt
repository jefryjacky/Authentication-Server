package com.authentication.app.domain.usecase.password.updatepassword

import com.authentication.app.domain.repository.RefreshTokenRepository
import com.authentication.app.domain.repository.UserRepository
import com.authentication.app.domain.utils.PasswordCrypto
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.Mockito.`when`
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.junit.jupiter.MockitoExtension
import org.springframework.transaction.support.TransactionSynchronizationManager

@ExtendWith(MockitoExtension::class)
class UpdatePasswordServiceImplTest {

    @Mock
    private lateinit var passwordCrypto: PasswordCrypto

    @Mock
    private lateinit var userRepository: UserRepository

    @Mock
    private lateinit var refreshTokenRepository: RefreshTokenRepository

    @InjectMocks
    private lateinit var service: UpdatePasswordServiceImpl

    @Test
    fun testUpdatePassword_HashesPasswordUpdatesDbAndRevokesAllTokens() {
        `when`(passwordCrypto.hashPassword("newSecret")).thenReturn("hashedNewSecret")

        service.updatePassword(42L, "newSecret")

        val order = inOrder(userRepository, refreshTokenRepository)
        order.verify(userRepository).updatePassword("hashedNewSecret", 42L)
        order.verify(refreshTokenRepository).deleteAllByUserId(42L)
    }

    @Test
    fun testUpdatePassword_WithActiveTransaction_RevokesTokensInAfterCommit() {
        `when`(passwordCrypto.hashPassword("newSecret")).thenReturn("hashedNewSecret")
        TransactionSynchronizationManager.initSynchronization()
        TransactionSynchronizationManager.setActualTransactionActive(true)
        try {
            service.updatePassword(42L, "newSecret")

            verify(userRepository).updatePassword("hashedNewSecret", 42L)
            verify(refreshTokenRepository, never()).deleteAllByUserId(42L)

            TransactionSynchronizationManager.getSynchronizations().forEach { it.afterCommit() }

            verify(refreshTokenRepository).deleteAllByUserId(42L)
        } finally {
            TransactionSynchronizationManager.clear()
        }
    }

    @Test
    fun testUpdatePassword_AfterCommitRedisFailure_IsSwallowedSafely() {
        `when`(passwordCrypto.hashPassword("newSecret")).thenReturn("hashedNewSecret")
        doThrow(RuntimeException("redis down")).`when`(refreshTokenRepository).deleteAllByUserId(42L)
        TransactionSynchronizationManager.initSynchronization()
        TransactionSynchronizationManager.setActualTransactionActive(true)
        try {
            service.updatePassword(42L, "newSecret")
            TransactionSynchronizationManager.getSynchronizations().forEach { it.afterCommit() }

            verify(refreshTokenRepository).deleteAllByUserId(42L)
        } finally {
            TransactionSynchronizationManager.clear()
        }
    }
}
