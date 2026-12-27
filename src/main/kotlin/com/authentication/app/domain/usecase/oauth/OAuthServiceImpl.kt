package com.authentication.app.domain.usecase.oauth

import com.authentication.app.domain.ACCESS_TOKEN_EXPIRED_DURATION
import com.authentication.app.domain.REFRESH_TOKEN_BYTE_LENGTH
import com.authentication.app.domain.entity.AccessTokenPayload
import com.authentication.app.domain.entity.RefreshToken
import com.authentication.app.domain.entity.User
import com.authentication.app.domain.repository.RefreshTokenRepository
import com.authentication.app.domain.repository.UserRepository
import com.authentication.app.domain.usecase.oauth.inputdata.CredentialData
import com.authentication.app.domain.usecase.oauth.ouputdata.TokenData
import com.authentication.app.domain.utils.GoogleUtil
import com.authentication.app.domain.utils.JWTEncoder
import com.authentication.app.domain.utils.JsonMapper
import com.authentication.app.domain.utils.PasswordCrypto
import com.authentication.app.domain.utils.SecureRandomUtils
import com.authentication.app.domain.utils.TokenHasher
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

/**
 * Created by Jefry Jacky on 06/09/20.
 */
@Service
class OAuthServiceImpl : OAuthService {
    @Autowired
    private lateinit var passwordCrypto: PasswordCrypto

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtEncoder: JWTEncoder

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Autowired
    private lateinit var googleUtil: GoogleUtil

    @Autowired
    private lateinit var secureRandomUtils: SecureRandomUtils

    @Autowired
    private lateinit var tokenHasher: TokenHasher

    @Autowired
    private lateinit var refreshTokenRepository: RefreshTokenRepository

    override fun requestAccessToken(credential: CredentialData): TokenData {
        val user = userRepository.getUser(credential.email)
        if (user == null) {
            passwordCrypto.matchDummyPassword(credential.password)
            throw UnAuthorizedException()
        }
        val matched = passwordCrypto.matchPassword(credential.password, user.hashPassword)
        if (!matched || user.isBlocked) {
            throw UnAuthorizedException()
        }
        return issueTokens(user.userId)
    }

    override fun requestAccessToken(refreshTokenString: String): TokenData {
        if (refreshTokenString.isBlank()) {
            throw UnAuthorizedException()
        }
        val tokenHash = tokenHasher.hash(refreshTokenString)
        val existingToken = refreshTokenRepository.consume(tokenHash) ?: throw UnAuthorizedException()
        val user = userRepository.getUserById(existingToken.userId)
        if (user == null || user.isBlocked) {
            throw UnAuthorizedException()
        }
        return issueTokens(user.userId)
    }

    override fun requestAccessTokenWithGoogleToken(token: String): TokenData? {
        val user = googleUtil.verifyToken(token) ?: return null
        if (!user.emailverified) {
            throw UnAuthorizedException()
        }
        var existingUser = userRepository.getUser(user.email)
        if (existingUser == null) {
            val newUser = User(
                email = user.email,
                displayName = user.displayName,
                hashPassword = passwordCrypto.hashPassword(passwordCrypto.generateNewPassword(12)),
                emailverified = user.emailverified
            )
            existingUser = userRepository.save(newUser)
        }
        if (existingUser.isBlocked) {
            throw UnAuthorizedException()
        }
        return issueTokens(existingUser.userId)
    }

    override fun issueTokens(userId: Long): TokenData {
        val issueDate = System.currentTimeMillis()
        val expiredDate = issueDate + ACCESS_TOKEN_EXPIRED_DURATION
        val payload = AccessTokenPayload(userId, issueDate, expireDate = expiredDate)
        val jwt = jwtEncoder.encode(jsonMapper.toJson(payload))
        val rawRefreshToken = secureRandomUtils.generateSecureToken(REFRESH_TOKEN_BYTE_LENGTH)
        val tokenHash = tokenHasher.hash(rawRefreshToken)
        refreshTokenRepository.save(RefreshToken(tokenHash, userId, issueDate))
        return TokenData(jwt, rawRefreshToken, expiredDate)
    }

    override fun logout(refreshToken: String) {
        if (refreshToken.isBlank()) {
            throw IllegalArgumentException("refresh token is blank")
        }
        val tokenHash = tokenHasher.hash(refreshToken)
        refreshTokenRepository.delete(tokenHash)
    }
}
