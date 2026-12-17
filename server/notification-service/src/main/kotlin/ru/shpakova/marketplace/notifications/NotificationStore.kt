package ru.shpakova.marketplace.notifications

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.shpakova.marketplace.contracts.events.v1.ReservationEvent
import ru.shpakova.marketplace.contracts.events.v1.ReservationEventType
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

data class NotificationResponse(
    val id: UUID,
    val eventId: UUID,
    val reservationId: UUID,
    val listingId: UUID,
    val eventSequence: Long,
    val type: String,
    val message: String,
    val createdAt: Instant,
)

@Service
class NotificationStore(
    private val jdbc: JdbcTemplate,
) {
    @Transactional(timeout = 5)
    fun accept(event: ReservationEvent) {
        require(event.schemaVersion == 1 && event.sequence > 0) { "Unsupported reservation event schema" }
        val eventId = UUID.fromString(event.eventId)
        val reservationId = UUID.fromString(event.reservationId)
        val listingId = UUID.fromString(event.listingId)
        val buyerId = UUID.fromString(event.buyerId)
        val sellerId = UUID.fromString(event.sellerId)
        require(buyerId != sellerId) { "Reservation participants must differ" }
        val occurredAt = Timestamp.from(Instant.parse(event.occurredAt))
        val message =
            when (event.type) {
                ReservationEventType.RESERVATION_CREATED -> "Бронирование создано"
                ReservationEventType.RESERVATION_CANCELLED -> "Бронирование отменено"
                ReservationEventType.RESERVATION_COMPLETED -> "Получение товара подтверждено"
                else -> throw IllegalArgumentException("Unsupported reservation event type")
            }
        val inserted =
            jdbc.update(
                "INSERT INTO processed_event (event_id) VALUES (?) ON CONFLICT (event_id) DO NOTHING",
                eventId,
            )
        if (inserted == 0) return
        for (recipient in listOf(buyerId, sellerId)) {
            val id = UUID.nameUUIDFromBytes((eventId.toString() + ":" + recipient).toByteArray(Charsets.UTF_8))
            jdbc.update(
                """INSERT INTO notification
                   (id, event_id, user_id, reservation_id, listing_id, event_sequence, event_type, message, created_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id,
                eventId,
                recipient,
                reservationId,
                listingId,
                event.sequence,
                event.type.name,
                message,
                occurredAt,
            )
        }
    }

    @Transactional(readOnly = true, timeout = 5)
    fun list(
        userId: UUID,
        pageSize: Int,
        pageNumber: Int,
    ): List<NotificationResponse> {
        require(pageSize in 1..100 && pageNumber >= 0) { "Invalid pagination" }
        return jdbc.query(
            """SELECT id, event_id, reservation_id, listing_id, event_sequence, event_type, message, created_at
               FROM notification WHERE user_id = ?
               ORDER BY created_at DESC, event_sequence DESC, id DESC LIMIT ? OFFSET ?""",
            RowMapper { row, _ ->
                NotificationResponse(
                    row.getObject("id", UUID::class.java),
                    row.getObject("event_id", UUID::class.java),
                    row.getObject("reservation_id", UUID::class.java),
                    row.getObject("listing_id", UUID::class.java),
                    row.getLong("event_sequence"),
                    row.getString("event_type"),
                    row.getString("message"),
                    row.getTimestamp("created_at").toInstant(),
                )
            },
            userId,
            pageSize,
            pageNumber.toLong() * pageSize,
        )
    }
}
