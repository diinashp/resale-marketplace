package ru.shpakova.marketplace.domain.listing.states

import ru.shpakova.marketplace.domain.listing.Listing
import ru.shpakova.marketplace.domain.listing.enums.ListingStatus
import ru.shpakova.marketplace.exceptions.InvalidStateTransitionException

class ListingDeletedState() : ListingState {
    override fun listingStatus(): ListingStatus {
        return ListingStatus.DELETED
    }

    override fun reserveListing(listing: Listing): Listing {
        throw InvalidStateTransitionException("Cannot reserve listing: it has already deleted")
    }

    override fun releaseReservation(listing: Listing): Listing {
        throw InvalidStateTransitionException("Cannot release reservation: listing has already deleted")
    }

    override fun markAsSold(listing: Listing): Listing {
        throw InvalidStateTransitionException("Cannot mark listing as sold: it has already deleted")
    }

    override fun markAsDeleted(listing: Listing): Listing{
        throw InvalidStateTransitionException("Cannot mark listing as deleted: it is already deleted")
    }

    override fun restoreListing(listing: Listing): Listing{
        return listing.copy(status = ListingStatus.AVAILABLE)
    }
}