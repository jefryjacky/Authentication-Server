package com.authentication.app.domain.repository

import com.authentication.app.domain.entity.RefreshToken

interface RefreshTokenRepository {
    fun save(refreshToken: RefreshToken)
    fun consume(tokenHash: String): RefreshToken?
    fun delete(tokenHash: String)
    fun deleteAllByUserId(userId: Long)
}
