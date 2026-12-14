package ru.shpakova.marketplace.domain.listing

import java.math.BigDecimal
import java.util.UUID

class ListingFilter(
    val sellerId: UUID? = null,
    val minPrice: BigDecimal? = null,
    val maxPrice: BigDecimal? = null,
) {}