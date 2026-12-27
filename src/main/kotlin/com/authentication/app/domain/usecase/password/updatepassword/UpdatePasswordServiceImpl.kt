package com.authentication.app.domain.usecase.password.updatepassword

import com.authentication.app.domain.repository.RefreshTokenRepository
import com.authentication.app.domain.repository.UserRepository
import com.authentication.app.domain.usecase.password.UpdatePasswordService
import com.authentication.app.domain.utils.PasswordCrypto
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

/**
 * Created by Jefry Jacky on 03/10/20.
 */
@Service
internal class UpdatePasswordServiceImpl: UpdatePasswordService {
    @Autowired
    private lateinit var passwordCrypto: PasswordCrypto
    @Autowired
    private lateinit var userRepository: UserRepository
    @Autowired
    private lateinit var refreshTokenRepository: RefreshTokenRepository

    private val logger = LoggerFactory.getLogger(UpdatePasswordServiceImpl::class.java)

    @Transactional
    override fun updatePassword(userId: Long, newPassword: String) {
        val newPasswordHashed = passwordCrypto.hashPassword(newPassword)
        userRepository.updatePassword(newPasswordHashed, userId)
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() {
                    try {
                        refreshTokenRepository.deleteAllByUserId(userId)
                    } catch (e: Exception) {
                        logger.error("Failed to revoke refresh tokens after password update for userId={}", userId, e)
                    }
                }
            })
        } else {
            refreshTokenRepository.deleteAllByUserId(userId)
        }
    }
}