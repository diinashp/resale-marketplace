package ru.shpakova.marketplace.persistence.jpa.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.util.UUID

@Entity
@Table(name = "app_user")
class UserJpaEntity(
    @field:Id
    var id: UUID,

    @field:Column(
        name = "keycloak_subject",
        nullable = false,
        unique = true,
    )
    var keycloakSubject: String,
) {}