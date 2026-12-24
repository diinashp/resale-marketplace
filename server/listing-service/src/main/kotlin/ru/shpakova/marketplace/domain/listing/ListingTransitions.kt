package ru.shpakova.marketplace.domain.listing

import ru.shpakova.marketplace.domain.listing.enums.ListingStatus
import ru.shpakova.marketplace.domain.listing.states.ListingAvailableState
import ru.shpakova.marketplace.domain.listing.states.ListingDeletedState
import ru.shpakova.marketplace.domain.listing.states.ListingReservedState
import ru.shpakova.marketplace.domain.listing.states.ListingSoldState
import ru.shpakova.marketplace.domain.listing.states.ListingState

private fun Listing.currentState(): ListingState =
    when (status) {
        ListingStatus.AVAILABLE -> ListingAvailableState()
        ListingStatus.RESERVED -> ListingReservedState()
        ListingStatus.SOLD -> ListingSoldState()
        ListingStatus.DELETED -> ListingDeletedState()
    }

fun Listing.reserveListing(): Listing = currentState().reserveListing(this)

fun Listing.releaseReservation(): Listing = currentState().releaseReservation(this)

fun Listing.markAsSold(): Listing = currentState().markAsSold(this)

fun Listing.markAsDeleted(): Listing = currentState().markAsDeleted(this)

fun Listing.restoreListing(): Listing = currentState().restoreListing(this)
