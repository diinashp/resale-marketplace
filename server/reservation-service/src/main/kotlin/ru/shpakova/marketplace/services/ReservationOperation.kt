package ru.shpakova.marketplace.services

import ru.shpakova.marketplace.domain.reservation.Reservation
import ru.shpakova.marketplace.domain.reservation.enums.ReservationStatus
import java.util.UUID

enum class ReservationOperation(
    val pending: ReservationStatus,
    val completed: ReservationStatus,
) {
    CREATE(ReservationStatus.PENDING, ReservationStatus.ACTIVE),
    CANCEL(ReservationStatus.CANCELLING, ReservationStatus.CANCELLED),
    COMPLETE(ReservationStatus.COMPLETING, ReservationStatus.COMPLETED),
    ;

    companion object {
        fun forStatus(status: ReservationStatus): ReservationOperation? = entries.find { it.pending == status }
    }
}

data class ReservationWork(
    val reservation: Reservation,
    val operation: ReservationOperation,
    val token: UUID,
    val attempt: Int,
)
