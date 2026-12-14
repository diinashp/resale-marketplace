package ru.shpakova.marketplace.services

import org.slf4j.LoggerFactory
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.shpakova.marketplace.domain.listing.markAsSold
import ru.shpakova.marketplace.domain.listing.releaseReservation
import ru.shpakova.marketplace.domain.listing.reserveListing
import ru.shpakova.marketplace.domain.reservation.Reservation
import ru.shpakova.marketplace.domain.reservation.cancelReservation
import ru.shpakova.marketplace.domain.reservation.completeReservation
import ru.shpakova.marketplace.exceptions.ListingNotFoundException
import ru.shpakova.marketplace.exceptions.ReservationNotFoundException
import ru.shpakova.marketplace.repositories.ListingRepository
import ru.shpakova.marketplace.repositories.ReservationRepository
import java.time.Instant
import java.util.UUID


@Service
class ReservationService(
    private val reservationRepository: ReservationRepository,
    private val listingRepository: ListingRepository,
) {
    private val logger = LoggerFactory.getLogger(ReservationService::class.java)

    @Transactional
    fun placeReservation(actorUserId: UUID, listingId: UUID): Reservation {
        val listing = listingRepository.getByIdForUpdate(listingId) ?: throw ListingNotFoundException(listingId)

        if (actorUserId == listing.sellerId) {
            throw AccessDeniedException(
                "Seller cannot reserve their own listing"
            )
        }

        val reservation = Reservation(UUID.randomUUID(), listingId, actorUserId, listing.sellerId)

        val updatedListing = listing.reserveListing()

        listingRepository.save(updatedListing)
        reservationRepository.save(reservation)
        logger.info(
            "Reservation placed: reservationId={}, listingId={}, buyerId={}",
            reservation.id,
            listingId,
            actorUserId,
        )

        return reservation
    }

    @Transactional
    fun cancelReservation(actorUserId: UUID, reservationId: UUID){
        val reservation = reservationRepository.getByIdForUpdate(reservationId) ?: throw ReservationNotFoundException(reservationId)
        val listing = listingRepository.getByIdForUpdate(reservation.listingId) ?: throw ListingNotFoundException(reservation.listingId)

        if (actorUserId != reservation.sellerId && actorUserId != reservation.buyerId) {
            throw AccessDeniedException(
                "You cannot cancel reservation"
            )
        }

        val updatedListing = listing.releaseReservation()
        val updatedReservation = reservation.copy(updatedAt = Instant.now()).cancelReservation()

        listingRepository.save(updatedListing)
        reservationRepository.save(updatedReservation)
        logger.info(
            "Reservation cancelled: reservationId={}, listingId={}, actorUserId={}",
            reservationId,
            reservation.listingId,
            actorUserId,
        )
    }

    @Transactional
    fun confirmReceipt(actorUserId: UUID, reservationId: UUID){
        val reservation = reservationRepository.getByIdForUpdate(reservationId) ?: throw ReservationNotFoundException(reservationId)
        val listing = listingRepository.getByIdForUpdate(reservation.listingId) ?: throw ListingNotFoundException(reservation.listingId)

        if (actorUserId != reservation.buyerId) {
            throw AccessDeniedException(
                "You cannot confirm receipt"
            )
        }

        val updatedListing = listing.markAsSold()
        val updatedReservation = reservation.copy(updatedAt = Instant.now()).completeReservation()

        listingRepository.save(updatedListing)
        reservationRepository.save(updatedReservation)
        logger.info(
            "Receipt confirmed: reservationId={}, listingId={}, buyerId={}",
            reservationId,
            reservation.listingId,
            actorUserId,
        )
    }

    fun getReservation(actorUserId: UUID, reservationId: UUID): Reservation {
        val reservation = reservationRepository.getById(reservationId) ?: throw ReservationNotFoundException(reservationId)

        if (actorUserId != reservation.sellerId && actorUserId != reservation.buyerId) {
            throw AccessDeniedException(
                "You cannot view reservation"
            )
        }

        return reservation
    }

    fun getBuyerReservations(buyerId: UUID): List<Reservation> {
        return reservationRepository.getAllByBuyerId(buyerId)
    }

    fun getSellerReservations(sellerId: UUID): List<Reservation> {
        return reservationRepository.getAllBySellerId(sellerId)
    }
}
