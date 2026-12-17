package ru.shpakova.marketplace.mappers

import ru.shpakova.marketplace.domain.listing.Listing
import ru.shpakova.marketplace.dto.listing.ListingResponse

fun Listing.toResponse() =
    ListingResponse(
        id = id,
        sellerId = sellerId,
        title = title,
        description = description,
        price = price,
        status = status,
    )
