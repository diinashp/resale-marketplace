package ru.shpakova.marketplace.repositories

import ru.shpakova.marketplace.domain.listing.Listing
import ru.shpakova.marketplace.domain.listing.ListingFilter
import ru.shpakova.marketplace.domain.listing.enums.ListingStatus
import java.util.UUID

interface ListingRepository {
    fun save(listing: Listing)

    fun getById(id: UUID): Listing?

    fun filterAvailableListings(
        listingFilter: ListingFilter,
        pageSize: Int,
        pageNumber: Int,
    ): List<Listing>

    fun getAllBySellerIdAndStatus(
        sellerId: UUID,
        status: ListingStatus,
    ): List<Listing>

    fun getByIdForUpdate(id: UUID): Listing?
}
