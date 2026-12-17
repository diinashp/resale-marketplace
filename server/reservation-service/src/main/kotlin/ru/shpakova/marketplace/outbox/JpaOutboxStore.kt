package ru.shpakova.marketplace.outbox

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class JpaOutboxStore(
    private val repository: OutboxJpaRepository,
    @param:Value("\${outbox.lease-ms:30000}") private val leaseMillis: Long,
    @param:Value("\${outbox.retry-base-ms:1000}") private val retryBaseMillis: Long,
    @param:Value("\${outbox.retry-max-ms:60000}") private val retryMaxMillis: Long,
) : OutboxStore {
    init {
        require(leaseMillis > 0 && retryBaseMillis > 0 && retryMaxMillis >= retryBaseMillis)
    }

    @Transactional(readOnly = true, timeout = 5)
    override fun dueIds(limit: Int): List<UUID> = repository.findDueIds(limit)

    @Transactional(timeout = 5)
    override fun claim(id: UUID): OutboxMessage? {
        val row = repository.locked(id) ?: return null
        val now = Instant.now()
        if (row.publishedAt != null || row.leaseUntil?.isAfter(now) == true || row.nextAttemptAt.isAfter(now)) return null
        if (repository.existsByReservationIdAndEventSequenceLessThanAndPublishedAtIsNull(row.reservationId, row.eventSequence)) return null
        row.leaseToken = UUID.randomUUID()
        row.leaseUntil = now.plusMillis(leaseMillis)
        row.attemptCount += 1
        repository.save(row)
        return OutboxMessage(row.eventId, row.reservationId, row.payload, checkNotNull(row.leaseToken), row.attemptCount)
    }

    @Transactional(timeout = 5)
    override fun published(message: OutboxMessage) {
        val row = repository.locked(message.eventId) ?: return
        if (row.leaseToken != message.token || row.publishedAt != null) return
        row.publishedAt = Instant.now()
        row.leaseToken = null
        row.leaseUntil = null
        repository.save(row)
    }

    @Transactional(timeout = 5)
    override fun retry(message: OutboxMessage) {
        val row = repository.locked(message.eventId) ?: return
        if (row.leaseToken != message.token || row.publishedAt != null) return
        val delay = (retryBaseMillis * (1L shl (message.attempt - 1).coerceIn(0, 6))).coerceAtMost(retryMaxMillis)
        row.nextAttemptAt = Instant.now().plusMillis(delay)
        row.leaseToken = null
        row.leaseUntil = null
        repository.save(row)
    }
}
