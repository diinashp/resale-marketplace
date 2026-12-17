package ru.shpakova.marketplace.domain.listing

import ru.shpakova.marketplace.domain.listing.enums.ListingStatus
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

data class Listing(
    val id: UUID = UUID.randomUUID(),
    val sellerId: UUID,
    val title: String,
    val description: String,
    val price: BigDecimal,
    val status: ListingStatus = ListingStatus.AVAILABLE,
    val deletedAt: Instant? = null,
    val reservationId: UUID? = null,
) {
    init {
        require(title.isNotBlank()) { "Title cannot be blank" }
        require(price >= BigDecimal.ZERO) { "Price cannot be negative" }
    }
}
