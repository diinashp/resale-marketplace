package ru.shpakova.marketplace.repositories.jpa

import org.springframework.data.jpa.repository.JpaRepository
import ru.shpakova.marketplace.persistence.jpa.entities.ListingReservationJpaEntity
import java.util.UUID

interface ListingReservationJpaRepository : JpaRepository<ListingReservationJpaEntity, UUID>
