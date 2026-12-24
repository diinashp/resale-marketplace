package ru.shpakova.marketplace.services

import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.shpakova.marketplace.domain.listing.Listing
import ru.shpakova.marketplace.domain.listing.markAsSold
import ru.shpakova.marketplace.domain.listing.releaseReservation
import ru.shpakova.marketplace.domain.listing.reserveListing
import ru.shpakova.marketplace.exceptions.ListingNotFoundException
import ru.shpakova.marketplace.exceptions.ReservationIdConflictException
import ru.shpakova.marketplace.persistence.jpa.entities.BindingStatus
import ru.shpakova.marketplace.persistence.jpa.entities.ListingReservationJpaEntity
import ru.shpakova.marketplace.repositories.ListingRepository
import ru.shpakova.marketplace.repositories.jpa.ListingReservationJpaRepository
import java.util.UUID

@Service
class ListingReservationService(
    private val listings: ListingRepository,
    private val bindings: ListingReservationJpaRepository,
) {
    @Transactional(readOnly = true)
    fun getListing(id: UUID): Listing = listings.getById(id) ?: throw ListingNotFoundException(id)

    @Transactional
    fun reserve(
        listingId: UUID,
        reservationId: UUID,
        buyerId: UUID,
    ): Listing {
        val listing = lockedListing(listingId)
        if (listing.sellerId == buyerId) throw AccessDeniedException("Seller cannot reserve their own listing")
        val previous = bindings.findById(reservationId).orElse(null)
        if (previous != null) {
            if (previous.listingId != listingId) throw ReservationIdConflictException()
            check(previous.status != BindingStatus.RELEASED) { "Reservation has already been released" }
            if (previous.buyerId != buyerId) throw ReservationIdConflictException()
            return listing
        }
        val updated = listing.reserveListing().copy(reservationId = reservationId)
        listings.save(updated)
        bindings.save(ListingReservationJpaEntity(reservationId, listingId, buyerId, BindingStatus.ACTIVE))
        return updated
    }

    @Transactional
    fun release(
        listingId: UUID,
        reservationId: UUID,
    ): Listing {
        val listing = lockedListing(listingId)
        val binding = bindings.findById(reservationId).orElse(null)
        if (binding == null) {
            bindings.save(ListingReservationJpaEntity(reservationId, listingId, null, BindingStatus.RELEASED))
            return listing
        }
        check(binding.listingId == listingId) { "Reservation belongs to another listing" }
        if (binding.status == BindingStatus.RELEASED) return listing
        check(binding.status == BindingStatus.ACTIVE && listing.reservationId == reservationId) {
            "Listing does not have this active reservation"
        }
        val updated = listing.releaseReservation().copy(reservationId = null)
        listings.save(updated)
        binding.status = BindingStatus.RELEASED
        bindings.save(binding)
        return updated
    }

    @Transactional
    fun markSold(
        listingId: UUID,
        reservationId: UUID,
    ): Listing {
        val listing = lockedListing(listingId)
        val binding = binding(listingId, reservationId)
        if (binding.status == BindingStatus.SOLD) return listing
        check(binding.status == BindingStatus.ACTIVE && listing.reservationId == reservationId) {
            "Listing does not have this active reservation"
        }
        val updated = listing.markAsSold()
        listings.save(updated)
        binding.status = BindingStatus.SOLD
        bindings.save(binding)
        return updated
    }

    private fun lockedListing(id: UUID): Listing = listings.getByIdForUpdate(id) ?: throw ListingNotFoundException(id)

    private fun binding(
        listingId: UUID,
        reservationId: UUID,
    ): ListingReservationJpaEntity {
        val binding = checkNotNull(bindings.findById(reservationId).orElse(null)) { "Reservation is not bound to a listing" }
        check(binding.listingId == listingId) { "Reservation belongs to another listing" }
        return binding
    }
}
