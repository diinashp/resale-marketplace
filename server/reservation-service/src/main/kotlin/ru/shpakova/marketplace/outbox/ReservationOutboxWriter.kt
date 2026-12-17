package ru.shpakova.marketplace.outbox

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import ru.shpakova.marketplace.contracts.events.v1.ReservationEvent
import ru.shpakova.marketplace.contracts.events.v1.ReservationEventType
import ru.shpakova.marketplace.persistence.jpa.entities.ReservationJpaEntity
import ru.shpakova.marketplace.services.ReservationOperation
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@Component
class ReservationOutboxWriter(
    private val jdbc: JdbcTemplate,
) {
    @Transactional(propagation = Propagation.MANDATORY)
    fun append(
        row: ReservationJpaEntity,
        operation: ReservationOperation,
    ) {
        row.eventSequence += 1
        val now = Instant.now()
        val id = UUID.nameUUIDFromBytes((row.id.toString() + ":" + row.eventSequence).toByteArray(Charsets.UTF_8))
        val type =
            when (operation) {
                ReservationOperation.CREATE -> ReservationEventType.RESERVATION_CREATED
                ReservationOperation.CANCEL -> ReservationEventType.RESERVATION_CANCELLED
                ReservationOperation.COMPLETE -> ReservationEventType.RESERVATION_COMPLETED
            }
        val payload =
            ReservationEvent
                .newBuilder()
                .setEventId(id.toString())
                .setReservationId(row.id.toString())
                .setListingId(row.listingId.toString())
                .setBuyerId(row.buyerId.toString())
                .setSellerId(row.sellerId.toString())
                .setType(type)
                .setOccurredAt(now.toString())
                .setSequence(row.eventSequence)
                .setSchemaVersion(1)
                .build()
                .toByteArray()
        jdbc.update(
            """INSERT INTO reservation_outbox (event_id, reservation_id, event_sequence, payload, created_at)
               VALUES (?, ?, ?, ?, ?)""",
            id,
            row.id,
            row.eventSequence,
            payload,
            Timestamp.from(now),
        )
    }
}
