package ru.shpakova.marketplace.persistence.jpa.mappers

import ru.shpakova.marketplace.domain.user.User
import ru.shpakova.marketplace.persistence.jpa.entities.UserJpaEntity

fun User.toJpaEntity(): UserJpaEntity{
    return UserJpaEntity(
        id = id,
        keycloakSubject = keycloakSubject,
    )
}

fun UserJpaEntity.toDomain(): User {
    return User(
        id = id,
        keycloakSubject = keycloakSubject,
    )
}