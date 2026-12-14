package ru.shpakova.marketplace.dto.listing

import java.math.BigDecimal

class UpdateListingRequest(
    val title: String? = null,
    val description: String? = null,
    val price: BigDecimal? = null,
) {}