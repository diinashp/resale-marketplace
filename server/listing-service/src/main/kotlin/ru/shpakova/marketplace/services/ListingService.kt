package ru.shpakova.marketplace.services

import jakarta.transaction.Transactional
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import ru.shpakova.marketplace.domain.listing.Listing
import ru.shpakova.marketplace.domain.listing.ListingFilter
import ru.shpakova.marketplace.domain.listing.enums.ListingStatus
import ru.shpakova.marketplace.domain.listing.markAsDeleted
import ru.shpakova.marketplace.domain.listing.restoreListing
import ru.shpakova.marketplace.exceptions.ListingNotFoundException
import ru.shpakova.marketplace.repositories.ListingRepository
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

@Service
class ListingService(
    private val listingRepository: ListingRepository,
) {
    private val logger = LoggerFactory.getLogger(ListingService::class.java)

    fun createListing(
        actorUserId: UUID,
        title: String,
        description: String,
        price: BigDecimal,
    ): Listing {
        val listing = Listing(UUID.randomUUID(), actorUserId, title, description, price)
        listingRepository.save(listing)
        logger.info("Listing created: listingId={}, sellerId={}", listing.id, actorUserId)

        return listing
    }

    fun getListing(
        actorUserId: UUID?,
        listingId: UUID,
    ): Listing {
        val listing = listingRepository.getById(listingId) ?: throw ListingNotFoundException(listingId)

        if (listing.status == ListingStatus.RESERVED) {
            if (actorUserId == null) {
                throw ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authentication is required to view a reserved listing",
                )
            }

            if (actorUserId != listing.sellerId) {
                throw AccessDeniedException(
                    "Only the seller can view a reserved listing",
                )
            }
        }

        check(listing.status != ListingStatus.DELETED) {
            "Deleted listing cannot be viewed"
        }

        return listing
    }

    fun filterAvailableListings(
        listingFilter: ListingFilter,
        pageSize: Int,
        pageNumber: Int,
    ): List<Listing> {
        if (pageSize <= 0 || pageNumber < 0) {
            throw IllegalArgumentException("Page size must be positive and page number must be non-negative")
        }

        return listingRepository.filterAvailableListings(listingFilter, pageSize, pageNumber)
    }

    fun getSellerListingsByStatus(
        sellerId: UUID,
        status: ListingStatus,
    ): List<Listing> = listingRepository.getAllBySellerIdAndStatus(sellerId, status)

    @Transactional
    fun updateListing(
        actorUserId: UUID,
        listingId: UUID,
        title: String? = null,
        description: String? = null,
        price: BigDecimal? = null,
    ): Listing {
        if (title == null && description == null && price == null) {
            throw IllegalArgumentException("At least one field must be provided for update")
        }

        val listing = listingRepository.getByIdForUpdate(listingId) ?: throw ListingNotFoundException(listingId)

        if (actorUserId != listing.sellerId) {
            throw AccessDeniedException(
                "Seller can only update their own listings",
            )
        }

        if (listing.status != ListingStatus.AVAILABLE) {
            throw IllegalStateException("Only available listings can be updated")
        }

        if (title != null && (title.isBlank() || title.length > 50)) {
            throw IllegalArgumentException("Title must not be blank and must be at most 50 characters")
        }

        if (price != null && price < BigDecimal.ZERO) {
            throw IllegalArgumentException("Price cannot be negative")
        }

        val newListing =
            listing.copy(
                title = title ?: listing.title,
                description = description ?: listing.description,
                price = price ?: listing.price,
            )

        listingRepository.save(newListing)
        return newListing
    }

    @Transactional
    fun deleteListing(
        actorUserId: UUID,
        listingId: UUID,
    ) {
        val listing = listingRepository.getByIdForUpdate(listingId) ?: throw ListingNotFoundException(listingId)

        if (actorUserId != listing.sellerId) {
            throw AccessDeniedException(
                "Seller can only delete their own listings",
            )
        }

        val deletedListing =
            listing
                .copy(deletedAt = Instant.now())
                .markAsDeleted()
        listingRepository.save(deletedListing)
        logger.info("Listing deleted: listingId={}, sellerId={}", listingId, actorUserId)
    }

    @Transactional
    fun restoreListing(
        actorUserId: UUID,
        listingId: UUID,
    ): Listing {
        val listing = listingRepository.getByIdForUpdate(listingId) ?: throw ListingNotFoundException(listingId)

        if (actorUserId != listing.sellerId) {
            throw AccessDeniedException(
                "Seller can only restore their own listings",
            )
        }

        val restoredListing =
            listing
                .copy(deletedAt = null)
                .restoreListing()
        listingRepository.save(restoredListing)
        logger.info("Listing restored: listingId={}, sellerId={}", listingId, actorUserId)
        return restoredListing
    }
}
