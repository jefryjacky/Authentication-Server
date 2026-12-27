package com.authentication.app.utils

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Test

class PasswordCyptoImplTest {

    private val passwordCrypto = PasswordCyptoImpl()

    @Test
    fun testMatchDummyPassword_ExecutesBcryptSafelyWithoutException() {
        assertDoesNotThrow {
            passwordCrypto.matchDummyPassword("any-password")
        }
    }
}
