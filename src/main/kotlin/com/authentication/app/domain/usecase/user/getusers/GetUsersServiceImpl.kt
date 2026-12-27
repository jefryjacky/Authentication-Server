package com.authentication.app.domain.usecase.user.getusers

import com.authentication.app.domain.entity.Role
import com.authentication.app.domain.entity.TokenType
import com.authentication.app.domain.entity.User
import com.authentication.app.domain.repository.UserRepository
import com.authentication.app.domain.utils.JWTEncoder
import com.authentication.app.domain.utils.JsonMapper
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

@Service
class GetUsersServiceImpl:GetUsersService {
    @Autowired
    private lateinit var userRepository: UserRepository
    @Autowired
    private lateinit var jwtEncoder: JWTEncoder
    @Autowired
    private lateinit var jsonMapper: JsonMapper

    override fun execute(token: String?, email:String, page:Int, limit:Int): Pair<List<User>, Int> {
        if (token.isNullOrBlank()) {
            throw IllegalAccessException()
        } else {
            val payload = try {
                val payloadJsonString = jwtEncoder.decodeToString(token)
                jsonMapper.parseJsonToAccessTokenPayload(payloadJsonString)
            } catch (e: Exception) {
                throw IllegalAccessException()
            }
            if (payload.type == TokenType.ACCESS && payload.expireDate > System.currentTimeMillis()) {
                val userId = payload.userId
                val user = userRepository.getUserById(userId)
                if (user != null && user.role == Role.ADMIN && !user.isBlocked) {
                    return userRepository.getUsers(email, page, limit)
                }
            }
            throw IllegalAccessException()
        }
    }
}