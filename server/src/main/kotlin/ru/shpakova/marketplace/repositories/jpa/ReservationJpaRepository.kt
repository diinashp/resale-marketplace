package ru.shpakova.marketplace.repositories.jpa

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import ru.shpakova.marketplace.persistence.jpa.entities.ReservationJpaEntity
import java.util.UUID

interface ReservationJpaRepository: JpaRepository<ReservationJpaEntity, UUID> {
    fun getAllByBuyerId(buyerId: UUID): List<ReservationJpaEntity>

    fun getAllBySellerId(sellerId: UUID): List<ReservationJpaEntity>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select reservation from ReservationJpaEntity reservation where reservation.id = :id")
    fun findByIdForUpdate(id: UUID): ReservationJpaEntity?
}