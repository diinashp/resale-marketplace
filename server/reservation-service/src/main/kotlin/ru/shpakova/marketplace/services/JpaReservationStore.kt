package ru.shpakova.marketplace.services

import org.springframework.beans.factory.annotation.Value
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.shpakova.marketplace.domain.reservation.Reservation
import ru.shpakova.marketplace.domain.reservation.enums.ReservationStatus
import ru.shpakova.marketplace.exceptions.ReservationNotFoundException
import ru.shpakova.marketplace.outbox.ReservationOutboxWriter
import ru.shpakova.marketplace.persistence.jpa.entities.ReservationJpaEntity
import ru.shpakova.marketplace.persistence.jpa.mappers.toDomain
import ru.shpakova.marketplace.repositories.jpa.ReservationJpaRepository
import java.time.Instant
import java.util.UUID

@Service
class JpaReservationStore(
    private val repository: ReservationJpaRepository,
    private val outbox: ReservationOutboxWriter,
    @param:Value("\${reservation.workflow.lease-ms:30000}") private val leaseMillis: Long,
    @param:Value("\${reservation.workflow.retry-base-ms:1000}") private val retryBaseMillis: Long,
    @param:Value("\${reservation.workflow.retry-max-ms:60000}") private val retryMaxMillis: Long,
) : ReservationStore {
    init {
        require(leaseMillis > 0 && retryBaseMillis > 0 && retryMaxMillis >= retryBaseMillis)
    }

    @Transactional(readOnly = true, timeout = 5)
    override fun find(id: UUID): Reservation? = repository.findById(id).orElse(null)?.toDomain()

    @Transactional(readOnly = true, timeout = 5)
    override fun get(id: UUID): Reservation = find(id) ?: throw ReservationNotFoundException(id)

    @Transactional(readOnly = true, timeout = 5)
    override fun forBuyer(id: UUID): List<Reservation> =
        repository.getAllByBuyerId(id).filter { it.status != ReservationStatus.FAILED }.map { it.toDomain() }

    @Transactional(readOnly = true, timeout = 5)
    override fun forSeller(id: UUID): List<Reservation> =
        repository.getAllBySellerId(id).filter { it.status != ReservationStatus.FAILED }.map { it.toDomain() }

    @Transactional(timeout = 5)
    override fun create(
        id: UUID,
        listingId: UUID,
        buyerId: UUID,
        sellerId: UUID,
    ): Reservation {
        val now = Instant.now()
        repository.insertPending(id, listingId, buyerId, sellerId, now, now.plusSeconds(5))
        val row = repository.findById(id).orElseThrow { ReservationNotFoundException(id) }
        check(row.buyerId == buyerId && row.listingId == listingId && row.sellerId == sellerId) {
            "Idempotency key was already used with different data"
        }
        return row.toDomain()
    }

    @Transactional(timeout = 5)
    override fun prepare(
        id: UUID,
        actor: UUID,
        operation: ReservationOperation,
    ): Reservation {
        require(operation != ReservationOperation.CREATE)
        val row = locked(id)
        if (operation == ReservationOperation.COMPLETE) {
            if (actor != row.buyerId) throw AccessDeniedException("Only the buyer can confirm receipt")
        } else if (actor != row.buyerId && actor != row.sellerId) {
            throw AccessDeniedException("Only reservation participants can cancel")
        }
        if (row.status == operation.completed || row.status == operation.pending) return row.toDomain()
        check(
            row.status == ReservationStatus.ACTIVE ||
                (row.status == ReservationStatus.PENDING && operation == ReservationOperation.CANCEL),
        ) {
            "Reservation cannot start this operation in its current state"
        }
        row.status = operation.pending
        row.leaseToken = null
        row.leaseUntil = null
        row.attemptCount = 0
        row.failureCode = null
        row.nextAttemptAt = Instant.now().plusSeconds(5)
        return save(row)
    }

    @Transactional(timeout = 5)
    override fun claim(id: UUID): ReservationWork? {
        val row = locked(id)
        val operation = ReservationOperation.forStatus(row.status) ?: return null
        val now = Instant.now()
        if (row.leaseUntil?.isAfter(now) == true) return null
        if (row.attemptCount > 0 && row.nextAttemptAt.isAfter(now)) return null
        row.leaseToken = UUID.randomUUID()
        row.leaseUntil = now.plusMillis(leaseMillis)
        row.attemptCount += 1
        save(row)
        return ReservationWork(row.toDomain(), operation, checkNotNull(row.leaseToken), row.attemptCount)
    }

    @Transactional(timeout = 5)
    override fun complete(work: ReservationWork): Reservation {
        val row = locked(work.reservation.id)
        if (owns(row, work)) {
            row.status = work.operation.completed
            outbox.append(row, work.operation)
            row.failureCode = null
            clearLease(row)
            return save(row)
        }
        return row.toDomain()
    }

    @Transactional(timeout = 5)
    override fun postpone(
        work: ReservationWork,
        code: String,
    ): Reservation {
        val row = locked(work.reservation.id)
        if (owns(row, work)) {
            row.failureCode = code
            val delay = (retryBaseMillis * (1L shl (work.attempt - 1).coerceIn(0, 6))).coerceAtMost(retryMaxMillis)
            row.nextAttemptAt = Instant.now().plusMillis(delay)
            clearLease(row)
            return save(row)
        }
        return row.toDomain()
    }

    @Transactional(timeout = 5)
    override fun reject(
        work: ReservationWork,
        code: String,
    ): Reservation {
        val row = locked(work.reservation.id)
        if (owns(row, work)) {
            row.status = if (work.operation == ReservationOperation.CREATE) ReservationStatus.FAILED else ReservationStatus.ACTIVE
            row.failureCode = code
            clearLease(row)
            return save(row)
        }
        return row.toDomain()
    }

    @Transactional(readOnly = true, timeout = 5)
    override fun dueIds(limit: Int): List<UUID> = repository.findDueIds(limit)

    private fun locked(id: UUID): ReservationJpaEntity = repository.findByIdForUpdate(id) ?: throw ReservationNotFoundException(id)

    private fun owns(
        row: ReservationJpaEntity,
        work: ReservationWork,
    ): Boolean = row.leaseToken == work.token && row.status == work.operation.pending

    private fun clearLease(row: ReservationJpaEntity) {
        row.leaseToken = null
        row.leaseUntil = null
    }

    private fun save(row: ReservationJpaEntity): Reservation {
        row.updatedAt = Instant.now()
        return repository.save(row).toDomain()
    }
}
