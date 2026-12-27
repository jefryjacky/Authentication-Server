package com.authentication.app.domain.entity

data class RefreshToken(
    val tokenHash: String,
    val userId: Long,
    val createdAt: Long
)
