package ru.shpakova.marketplace.persistence.jpa.entities

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.util.UUID

enum class BindingStatus { ACTIVE, RELEASED, SOLD }

@Entity
@Table(name = "listing_reservation")
class ListingReservationJpaEntity(
    @field:Id
    var reservationId: UUID,
    var listingId: UUID,
    var buyerId: UUID?,
    @field:Enumerated(EnumType.STRING)
    var status: BindingStatus,
)
