package ru.shpakova.marketplace.persistence.jpa.entities

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import ru.shpakova.marketplace.domain.reservation.enums.ReservationStatus
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "reservation")
class ReservationJpaEntity(
    @field:Id
    var id: UUID,
    var listingId: UUID,
    var buyerId: UUID,
    var sellerId: UUID,
    @field:Enumerated(EnumType.STRING)
    var status: ReservationStatus,
    var createdAt: Instant,
    var updatedAt: Instant,
    var failureCode: String? = null,
    var leaseToken: UUID? = null,
    var leaseUntil: Instant? = null,
    var nextAttemptAt: Instant = Instant.now(),
    var attemptCount: Int = 0,
    var eventSequence: Long = 0,
)
