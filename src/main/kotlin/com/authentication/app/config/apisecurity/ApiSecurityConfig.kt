package com.authentication.app.config.apisecurity

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Configuration
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.access.ExceptionTranslationFilter
import org.springframework.security.web.authentication.Http403ForbiddenEntryPoint
import org.springframework.web.cors.CorsConfiguration
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.annotation.PostConstruct

/**
 * Created by Jefry Jacky on 25/12/20.
 */
@Configuration
@EnableWebSecurity
class ApiSecurityConfig: WebSecurityConfigurerAdapter() {

    @Value("\${api.key}")
    private var apiKey:String = ""
    @Value("\${allow.origin}")
    private var allowOrigin:String = ""

    @PostConstruct
    fun validateApiKey() {
        require(apiKey.isNotBlank()) { "api.key must not be blank" }
    }

    override fun configure(http: HttpSecurity) {
        val filter = ApiKeyFilter("API-KEY")
        filter.setAuthenticationManager(AuthenticationManager {
            val requestApiKey = it.principal as? String
            if (requestApiKey.isNullOrBlank() ||
                !MessageDigest.isEqual(
                    requestApiKey.toByteArray(StandardCharsets.UTF_8),
                    apiKey.toByteArray(StandardCharsets.UTF_8)
                )
            ) {
                throw BadCredentialsException("The API Key was not found or not the expected value")
            }
            it.isAuthenticated = true
            return@AuthenticationManager it
        })
        
      http.antMatcher("/api/**")
            .cors().configurationSource {
                val cors = CorsConfiguration()
                cors.allowedOrigins = listOf(allowOrigin)
                cors.allowedMethods = listOf("GET","POST", "PUT", "DELETE", "OPTIONS")
                cors.allowedHeaders = listOf("*")
                return@configurationSource cors
            }.and()
                .csrf().disable()
                .sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                .and()
                .addFilter(filter)
                .addFilterBefore(ExceptionTranslationFilter(Http403ForbiddenEntryPoint()), filter.javaClass)
                .authorizeRequests()
                .anyRequest()
                .authenticated()
    }
}