package ru.shpakova.marketplace.services

import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Service
import ru.shpakova.marketplace.domain.user.User
import ru.shpakova.marketplace.repositories.UserRepository
import java.util.UUID

@Service
class UserService(
    private val userRepository: UserRepository
) {
    fun getOrCreateByKeycloakSubject(keycloakSubject: String): User {
        val existingUser = userRepository.getByKeycloakSubject(keycloakSubject)

        if (existingUser != null) {
            return existingUser
        }

        val newUserId = UUID.randomUUID()

        userRepository.createIfAbsent(newUserId, keycloakSubject)

        return checkNotNull(
            userRepository.getByKeycloakSubject(keycloakSubject)
        ) {
            "Failed to retrieve user after creation"
        }
    }
}