package ru.shpakova.marketplace.repositories

import ru.shpakova.marketplace.domain.user.User
import java.util.UUID

interface UserRepository {
    fun getByKeycloakSubject(keycloakSubject: String): User?

    fun createIfAbsent(
        id: UUID,
        keycloakSubject: String,
    ): Int
}
