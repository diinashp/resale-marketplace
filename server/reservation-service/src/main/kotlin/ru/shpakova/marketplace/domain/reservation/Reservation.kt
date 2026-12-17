package ru.shpakova.marketplace.domain.reservation

import ru.shpakova.marketplace.domain.reservation.enums.ReservationStatus
import java.time.Instant
import java.util.UUID

data class Reservation(
    val id: UUID = UUID.randomUUID(),
    val listingId: UUID,
    val buyerId: UUID,
    val sellerId: UUID,
    val status: ReservationStatus = ReservationStatus.ACTIVE,
    val createdAt: Instant = Instant.now(),
    val updatedAt: Instant = createdAt,
    val failureCode: String? = null,
) {
    init {
        require(buyerId != sellerId) { "Seller cannot reserve their own listing" }
    }
}
