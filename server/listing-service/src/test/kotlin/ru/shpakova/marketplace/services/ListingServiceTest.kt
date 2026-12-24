package ru.shpakova.marketplace.services

import org.springframework.http.HttpStatus
import org.springframework.security.access.AccessDeniedException
import org.springframework.web.server.ResponseStatusException
import ru.shpakova.marketplace.domain.listing.Listing
import ru.shpakova.marketplace.domain.listing.ListingFilter
import ru.shpakova.marketplace.domain.listing.enums.ListingStatus
import ru.shpakova.marketplace.domain.listing.markAsDeleted
import ru.shpakova.marketplace.domain.listing.reserveListing
import ru.shpakova.marketplace.exceptions.ListingNotFoundException
import ru.shpakova.marketplace.repositories.ListingRepository
import java.math.BigDecimal
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ListingServiceTest {
    private val listings = FakeListingRepository()
    private val listingService = ListingService(listings)

    @Test
    fun createListingSavesItForTheActingSeller() {
        val sellerId = UUID.randomUUID()

        val created = listingService.createListing(sellerId, "Book", "Used book", BigDecimal("12.50"))

        assertEquals(sellerId, created.sellerId)
        assertEquals(created, listings.getById(created.id))
    }

    @Test
    fun getListingReportsMissingId() {
        val missingId = UUID.randomUUID()

        assertFailsWith<ListingNotFoundException> { listingService.getListing(null, missingId) }
    }

    @Test
    fun sellerListingsAreFilteredBySellerAndStatus() {
        val sellerId = UUID.randomUUID()
        val available = listing(sellerId)
        val reserved = listing(sellerId).reserveListing()
        val anotherSeller = listing(UUID.randomUUID())
        listOf(available, reserved, anotherSeller).forEach(listings::save)

        val result = listingService.getSellerListingsByStatus(sellerId, ListingStatus.AVAILABLE)

        assertEquals(listOf(available), result)
    }

    @Test
    fun sellerCannotDeleteAnotherSellersListing() {
        val ownerId = UUID.randomUUID()
        val listing = listing(ownerId)
        listings.save(listing)

        assertFailsWith<AccessDeniedException> {
            listingService.deleteListing(UUID.randomUUID(), listing.id)
        }
        assertEquals(listing, listings.getById(listing.id))
    }

    @Test
    fun availableListingCanBeViewedWithoutAuthentication() {
        val listing = listing(UUID.randomUUID())
        listings.save(listing)

        assertEquals(listing, listingService.getListing(null, listing.id))
    }

    @Test
    fun reservedListingRequiresAuthenticationAndCanOnlyBeViewedBySeller() {
        val listing = listing(UUID.randomUUID()).reserveListing()
        listings.save(listing)

        val exception =
            assertFailsWith<ResponseStatusException> {
                listingService.getListing(null, listing.id)
            }
        assertEquals(HttpStatus.UNAUTHORIZED, exception.statusCode)
        assertFailsWith<AccessDeniedException> {
            listingService.getListing(UUID.randomUUID(), listing.id)
        }
        assertEquals(listing, listingService.getListing(listing.sellerId, listing.id))
    }

    @Test
    fun anotherSellerCannotUpdateOrRestoreListing() {
        val listing = listing(UUID.randomUUID())
        listings.save(listing)
        val outsider = UUID.randomUUID()

        assertFailsWith<AccessDeniedException> {
            listingService.updateListing(outsider, listing.id, title = "Changed")
        }
        val deleted = listing.markAsDeleted()
        listings.save(deleted)
        assertFailsWith<AccessDeniedException> {
            listingService.restoreListing(outsider, listing.id)
        }
        assertEquals(deleted, listings.getById(listing.id))
    }

    private fun listing(sellerId: UUID) =
        Listing(
            sellerId = sellerId,
            title = "Book",
            description = "Used book",
            price = BigDecimal("10.00"),
        )

    private class FakeListingRepository : ListingRepository {
        private val data = linkedMapOf<UUID, Listing>()

        override fun save(listing: Listing) {
            data[listing.id] = listing
        }

        override fun getById(id: UUID): Listing? = data[id]

        override fun getByIdForUpdate(id: UUID): Listing? = data[id]

        override fun getAllBySellerIdAndStatus(
            sellerId: UUID,
            status: ListingStatus,
        ) = data.values.filter { it.sellerId == sellerId && it.status == status }

        override fun filterAvailableListings(
            listingFilter: ListingFilter,
            pageSize: Int,
            pageNumber: Int,
        ): List<Listing> = error("Filtering is covered by API integration tests")
    }
}
