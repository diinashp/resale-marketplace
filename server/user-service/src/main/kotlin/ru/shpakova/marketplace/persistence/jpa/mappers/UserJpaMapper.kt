package ru.shpakova.marketplace.persistence.jpa.mappers

import ru.shpakova.marketplace.domain.user.User
import ru.shpakova.marketplace.persistence.jpa.entities.UserJpaEntity

fun User.toJpaEntity(): UserJpaEntity =
    UserJpaEntity(
        id = id,
        keycloakSubject = keycloakSubject,
    )

fun UserJpaEntity.toDomain(): User =
    User(
        id = id,
        keycloakSubject = keycloakSubject,
    )
