package com.authentication.app.controller.oauth

import com.authentication.app.controller.oauth.model.LogoutRequest
import com.authentication.app.domain.usecase.oauth.OAuthService
import com.authentication.app.domain.usecase.oauth.UnAuthorizedException
import com.authentication.app.domain.usecase.oauth.ouputdata.TokenData
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.Mockito
import org.mockito.Mockito.`when`
import org.mockito.Mockito.anyString
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.junit.jupiter.MockitoExtension
import org.springframework.http.HttpStatus
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.server.ResponseStatusException

@ExtendWith(MockitoExtension::class)
class OAuthControllerTest {

    @Mock
    private lateinit var service: OAuthService

    @InjectMocks
    private lateinit var controller: OAuthController

    @Test
    fun testLogout_ValidRefreshToken_InvokesService() {
        controller.logout(LogoutRequest(refreshToken = "raw_token"))

        verify(service).logout("raw_token")
    }

    @Test
    fun testLogout_NullOrBlankOrOversizedRefreshToken_ThrowsBadRequest() {
        val nullException = assertThrows(ResponseStatusException::class.java) {
            controller.logout(LogoutRequest(refreshToken = null))
        }
        assertEquals(HttpStatus.BAD_REQUEST, nullException.status)

        val emptyException = assertThrows(ResponseStatusException::class.java) {
            controller.logout(LogoutRequest(refreshToken = ""))
        }
        assertEquals(HttpStatus.BAD_REQUEST, emptyException.status)

        val blankException = assertThrows(ResponseStatusException::class.java) {
            controller.logout(LogoutRequest(refreshToken = "   "))
        }
        assertEquals(HttpStatus.BAD_REQUEST, blankException.status)

        val oversizedException = assertThrows(ResponseStatusException::class.java) {
            controller.logout(LogoutRequest(refreshToken = "a".repeat(513)))
        }
        assertEquals(HttpStatus.BAD_REQUEST, oversizedException.status)

        verify(service, never()).logout(anyString())
    }

    @Test
    fun testLogout_ServiceThrowsIllegalArgumentException_MapsToBadRequest() {
        Mockito.doThrow(IllegalArgumentException("refresh token is blank")).`when`(service).logout("bad_token")

        val exception = assertThrows(ResponseStatusException::class.java) {
            controller.logout(LogoutRequest(refreshToken = "bad_token"))
        }
        assertEquals(HttpStatus.BAD_REQUEST, exception.status)
    }

    @Test
    fun testLogoutRequest_JacksonDeserialization() {
        val mapper = ObjectMapper().registerKotlinModule()

        val withToken = mapper.readValue("""{"refresh_token":"raw_token"}""", LogoutRequest::class.java)
        assertEquals("raw_token", withToken.refreshToken)

        val emptyJson = mapper.readValue("""{}""", LogoutRequest::class.java)
        assertNull(emptyJson.refreshToken)
    }

    @Test
    fun testRequestAccessToken_RefreshTokenGrant_ReturnsRotatedTokens() {
        val map = LinkedMultiValueMap<String, String>().apply {
            add("grant_type", "refresh_token")
            add("refresh_token", "old_raw_token")
        }
        `when`(service.requestAccessToken("old_raw_token"))
            .thenReturn(TokenData("new_access_jwt", "new_raw_token", 900000L))

        val response = controller.requestAccessToken(map)

        assertEquals("new_access_jwt", response.accessToken)
        assertEquals("new_raw_token", response.refreshToken)
        assertEquals(900000L, response.expiredDate)
    }

    @Test
    fun testRequestAccessToken_RefreshTokenGrant_OversizedToken_ThrowsBadRequest() {
        val map = LinkedMultiValueMap<String, String>().apply {
            add("grant_type", "refresh_token")
            add("refresh_token", "a".repeat(513))
        }

        val exception = assertThrows(ResponseStatusException::class.java) {
            controller.requestAccessToken(map)
        }
        assertEquals(HttpStatus.BAD_REQUEST, exception.status)
        verify(service, never()).requestAccessToken(anyString())
    }

    @Test
    fun testRequestAccessToken_RefreshTokenGrant_UnauthorizedMapsTo401() {
        val map = LinkedMultiValueMap<String, String>().apply {
            add("grant_type", "refresh_token")
            add("refresh_token", "invalid_token")
        }
        `when`(service.requestAccessToken("invalid_token")).thenThrow(UnAuthorizedException())

        val exception = assertThrows(ResponseStatusException::class.java) {
            controller.requestAccessToken(map)
        }
        assertEquals(HttpStatus.UNAUTHORIZED, exception.status)
    }
}
