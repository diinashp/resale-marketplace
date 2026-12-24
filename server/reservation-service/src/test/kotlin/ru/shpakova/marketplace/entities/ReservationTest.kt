package ru.shpakova.marketplace.domain.reservation

import ru.shpakova.marketplace.domain.reservation.enums.ReservationStatus
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ReservationTest {
    @Test
    fun newReservationStartsAsActive() {
        assertEquals(ReservationStatus.ACTIVE, reservation().status)
    }

    @Test
    fun sellerCannotReserveTheirOwnListing() {
        val sameUserId = UUID.randomUUID()

        assertFailsWith<IllegalArgumentException> {
            Reservation(
                listingId = UUID.randomUUID(),
                buyerId = sameUserId,
                sellerId = sameUserId,
            )
        }
    }

    private fun reservation() =
        Reservation(
            listingId = UUID.randomUUID(),
            buyerId = UUID.randomUUID(),
            sellerId = UUID.randomUUID(),
        )
}
