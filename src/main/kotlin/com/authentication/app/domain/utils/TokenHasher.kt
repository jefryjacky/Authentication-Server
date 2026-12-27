package com.authentication.app.domain.utils

interface TokenHasher {
    fun hash(token: String): String
}
