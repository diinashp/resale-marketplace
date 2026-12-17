package ru.shpakova.marketplace.outbox

import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "reservation_outbox")
class OutboxJpaEntity(
    @field:Id
    var eventId: UUID,
    var reservationId: UUID,
    var eventSequence: Long,
    var payload: ByteArray,
    var createdAt: Instant,
    var publishedAt: Instant? = null,
    var leaseToken: UUID? = null,
    var leaseUntil: Instant? = null,
    var nextAttemptAt: Instant = Instant.now(),
    var attemptCount: Int = 0,
)
