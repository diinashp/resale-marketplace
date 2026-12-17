package ru.shpakova.marketplace.clients

import java.util.UUID

data class ListingInfo(
    val id: UUID,
    val sellerId: UUID,
)

interface ListingGateway {
    suspend fun getListing(id: UUID): ListingInfo

    suspend fun reserve(
        listingId: UUID,
        reservationId: UUID,
        buyerId: UUID,
    )

    suspend fun release(
        listingId: UUID,
        reservationId: UUID,
    )

    suspend fun markSold(
        listingId: UUID,
        reservationId: UUID,
    )
}
