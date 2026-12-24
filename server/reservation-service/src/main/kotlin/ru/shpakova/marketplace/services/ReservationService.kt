package ru.shpakova.marketplace.services

import io.grpc.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import ru.shpakova.marketplace.clients.ListingGateway
import ru.shpakova.marketplace.domain.reservation.Reservation
import ru.shpakova.marketplace.domain.reservation.enums.ReservationStatus
import java.util.UUID

@Service
class ReservationService(
    private val store: ReservationStore,
    private val listings: ListingGateway,
    private val processor: ReservationProcessor,
) {
    suspend fun placeReservation(
        actorUserId: UUID,
        listingId: UUID,
        idempotencyKey: UUID? = null,
    ): Reservation {
        val id =
            idempotencyKey?.let {
                UUID.nameUUIDFromBytes((actorUserId.toString() + ":" + it.toString()).toByteArray(Charsets.UTF_8))
            } ?: UUID.randomUUID()
        val existing = withContext(Dispatchers.IO) { store.find(id) }
        if (existing != null) {
            check(existing.buyerId == actorUserId && existing.listingId == listingId) {
                "Idempotency key was already used with different data"
            }
        } else {
            val listing = listings.getListing(listingId)
            if (actorUserId == listing.sellerId) throw AccessDeniedException("Seller cannot reserve their own listing")
            withContext(Dispatchers.IO) { store.create(id, listingId, actorUserId, listing.sellerId) }
        }
        val reservation = processor.process(id)
        if (reservation.status == ReservationStatus.FAILED) throw failure(reservation)
        return reservation
    }

    suspend fun cancelReservation(
        actorUserId: UUID,
        reservationId: UUID,
    ): Reservation = finish(actorUserId, reservationId, ReservationOperation.CANCEL)

    suspend fun confirmReceipt(
        actorUserId: UUID,
        reservationId: UUID,
    ): Reservation = finish(actorUserId, reservationId, ReservationOperation.COMPLETE)

    suspend fun getReservation(
        actorUserId: UUID,
        reservationId: UUID,
    ): Reservation {
        val reservation = withContext(Dispatchers.IO) { store.get(reservationId) }
        if (actorUserId != reservation.sellerId && actorUserId != reservation.buyerId) {
            throw AccessDeniedException("You cannot view reservation")
        }
        return reservation
    }

    suspend fun getBuyerReservations(buyerId: UUID): List<Reservation> = withContext(Dispatchers.IO) { store.forBuyer(buyerId) }

    suspend fun getSellerReservations(sellerId: UUID): List<Reservation> = withContext(Dispatchers.IO) { store.forSeller(sellerId) }

    private suspend fun finish(
        actor: UUID,
        id: UUID,
        operation: ReservationOperation,
    ): Reservation {
        withContext(Dispatchers.IO) { store.prepare(id, actor, operation) }
        val reservation = processor.process(id)
        if (reservation.status == ReservationStatus.ACTIVE && reservation.failureCode != null) throw failure(reservation)
        return reservation
    }

    private fun failure(reservation: Reservation): Exception {
        val code = runCatching { Status.Code.valueOf(reservation.failureCode ?: "INTERNAL") }.getOrDefault(Status.Code.INTERNAL)
        return Status.fromCode(code).withDescription("Reservation operation was rejected").asException()
    }
}
