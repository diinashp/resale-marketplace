package ru.shpakova.marketplace.domain.user

import java.util.UUID

data class User (
    val id: UUID,
    val keycloakSubject: String,
){}