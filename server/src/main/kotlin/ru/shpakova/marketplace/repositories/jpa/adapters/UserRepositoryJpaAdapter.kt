package ru.shpakova.marketplace.repositories.jpa.adapters

import org.springframework.stereotype.Repository
import ru.shpakova.marketplace.domain.user.User
import ru.shpakova.marketplace.persistence.jpa.mappers.toDomain
import ru.shpakova.marketplace.persistence.jpa.mappers.toJpaEntity
import ru.shpakova.marketplace.repositories.UserRepository
import ru.shpakova.marketplace.repositories.jpa.UserJpaRepository
import java.util.UUID

@Repository
class UserRepositoryJpaAdapter(
    private val userJpaRepository: UserJpaRepository
) : UserRepository {

    override fun createIfAbsent(id: UUID, keycloakSubject: String): Int {
        return userJpaRepository.createIfAbsent(id, keycloakSubject)
    }

    override fun getByKeycloakSubject(keycloakSubject: String): User? {
        return userJpaRepository
            .findByKeycloakSubject(keycloakSubject)
            ?.toDomain()
    }
}