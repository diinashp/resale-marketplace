package ru.shpakova.marketplace.outbox

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface OutboxJpaRepository : JpaRepository<OutboxJpaEntity, UUID> {
    @Query(
        value = """
            SELECT pending.event_id FROM reservation_outbox pending
            WHERE pending.published_at IS NULL AND pending.next_attempt_at <= CURRENT_TIMESTAMP
              AND (pending.lease_until IS NULL OR pending.lease_until <= CURRENT_TIMESTAMP)
              AND NOT EXISTS (
                SELECT 1 FROM reservation_outbox earlier
                WHERE earlier.reservation_id = pending.reservation_id
                  AND earlier.event_sequence < pending.event_sequence AND earlier.published_at IS NULL
              )
            ORDER BY pending.created_at LIMIT :batchSize
        """,
        nativeQuery = true,
    )
    fun findDueIds(
        @Param("batchSize") batchSize: Int,
    ): List<UUID>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select event from OutboxJpaEntity event where event.eventId = :id")
    fun locked(
        @Param("id") id: UUID,
    ): OutboxJpaEntity?

    fun existsByReservationIdAndEventSequenceLessThanAndPublishedAtIsNull(
        reservationId: UUID,
        eventSequence: Long,
    ): Boolean
}
