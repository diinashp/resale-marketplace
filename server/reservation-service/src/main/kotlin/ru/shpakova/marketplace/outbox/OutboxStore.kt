package ru.shpakova.marketplace.outbox

import java.util.UUID

data class OutboxMessage(
    val eventId: UUID,
    val reservationId: UUID,
    val payload: ByteArray,
    val token: UUID,
    val attempt: Int,
)

interface OutboxStore {
    fun dueIds(limit: Int): List<UUID>

    fun claim(id: UUID): OutboxMessage?

    fun published(message: OutboxMessage)

    fun retry(message: OutboxMessage)
}

fun interface ReservationEventPublisher {
    suspend fun publish(message: OutboxMessage)
}
