package ru.shpakova.marketplace.repositories.jpa

import jakarta.transaction.Transactional
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import ru.shpakova.marketplace.persistence.jpa.entities.UserJpaEntity
import java.util.UUID

interface UserJpaRepository : JpaRepository<UserJpaEntity, UUID> {
    @Modifying
    @Transactional
    @Query(
        value = """
        INSERT INTO app_user (id, keycloak_subject)
        VALUES (:id, :keycloakSubject)
        ON CONFLICT (keycloak_subject) DO NOTHING
    """,
        nativeQuery = true,
    )
    fun createIfAbsent(
        @Param("id") id: UUID,
        @Param("keycloakSubject") keycloakSubject: String,
    ): Int

    fun findByKeycloakSubject(keycloakSubject: String): UserJpaEntity?
}
