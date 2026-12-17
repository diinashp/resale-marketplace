package ru.shpakova.marketplace.repositories.jpa

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import ru.shpakova.marketplace.persistence.jpa.entities.ReservationJpaEntity
import java.time.Instant
import java.util.UUID

interface ReservationJpaRepository : JpaRepository<ReservationJpaEntity, UUID> {
    @Modifying
    @Query(
        value = """
            INSERT INTO reservation (id, listing_id, buyer_id, seller_id, status, created_at, updated_at, next_attempt_at)
            VALUES (:id, :listingId, :buyerId, :sellerId, 'PENDING', :now, :now, :due)
            ON CONFLICT (id) DO NOTHING
        """,
        nativeQuery = true,
    )
    fun insertPending(
        @Param("id") id: UUID,
        @Param("listingId") listingId: UUID,
        @Param("buyerId") buyerId: UUID,
        @Param("sellerId") sellerId: UUID,
        @Param("now") now: Instant,
        @Param("due") due: Instant,
    ): Int

    @Query(
        value = """
            SELECT id FROM reservation
            WHERE status IN ('PENDING', 'CANCELLING', 'COMPLETING')
              AND next_attempt_at <= CURRENT_TIMESTAMP
              AND (lease_until IS NULL OR lease_until <= CURRENT_TIMESTAMP)
            ORDER BY created_at LIMIT :batchSize
        """,
        nativeQuery = true,
    )
    fun findDueIds(
        @Param("batchSize") batchSize: Int,
    ): List<UUID>

    fun getAllByBuyerId(buyerId: UUID): List<ReservationJpaEntity>

    fun getAllBySellerId(sellerId: UUID): List<ReservationJpaEntity>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select reservation from ReservationJpaEntity reservation where reservation.id = :id")
    fun findByIdForUpdate(id: UUID): ReservationJpaEntity?
}
