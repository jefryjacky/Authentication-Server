package com.authentication.app.controller.oauth.model

import com.fasterxml.jackson.annotation.JsonProperty

data class LogoutRequest(
    @JsonProperty("refresh_token")
    val refreshToken: String? = null
)
