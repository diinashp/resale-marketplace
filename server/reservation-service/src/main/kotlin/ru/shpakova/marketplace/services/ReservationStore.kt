package ru.shpakova.marketplace.services

import ru.shpakova.marketplace.domain.reservation.Reservation
import java.util.UUID

interface ReservationStore {
    fun find(id: UUID): Reservation?

    fun get(id: UUID): Reservation

    fun forBuyer(id: UUID): List<Reservation>

    fun forSeller(id: UUID): List<Reservation>

    fun create(
        id: UUID,
        listingId: UUID,
        buyerId: UUID,
        sellerId: UUID,
    ): Reservation

    fun prepare(
        id: UUID,
        actor: UUID,
        operation: ReservationOperation,
    ): Reservation

    fun claim(id: UUID): ReservationWork?

    fun complete(work: ReservationWork): Reservation

    fun postpone(
        work: ReservationWork,
        code: String,
    ): Reservation

    fun reject(
        work: ReservationWork,
        code: String,
    ): Reservation

    fun dueIds(limit: Int): List<UUID>
}
