package ru.shpakova.marketplace.mappers

import ru.shpakova.marketplace.domain.reservation.Reservation
import ru.shpakova.marketplace.dto.reservation.ReservationResponse

fun Reservation.toResponse() =
    ReservationResponse(
        id = id,
        listingId = listingId,
        buyerId = buyerId,
        sellerId = sellerId,
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt,
        failureCode = failureCode,
    )
