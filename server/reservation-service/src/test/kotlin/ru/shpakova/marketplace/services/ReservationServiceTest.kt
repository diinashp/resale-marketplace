package ru.shpakova.marketplace.services

import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.runBlocking
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.security.access.AccessDeniedException
import ru.shpakova.marketplace.clients.ListingGateway
import ru.shpakova.marketplace.clients.ListingInfo
import ru.shpakova.marketplace.domain.reservation.Reservation
import ru.shpakova.marketplace.domain.reservation.enums.ReservationStatus
import ru.shpakova.marketplace.exceptions.ReservationNotFoundException
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReservationServiceTest {
    private val seller = UUID.randomUUID()
    private val buyer = UUID.randomUUID()
    private val listingId = UUID.randomUUID()
    private val store = FakeStore()
    private val gateway = FakeListings()
    private val service = ReservationService(store, gateway, ReservationProcessor(store, gateway))

    @Test
    fun storesIntentBeforeSendingReserve() =
        runBlocking {
            val reservation = service.placeReservation(buyer, listingId)
            assertEquals(reservation.id, gateway.activeReservation)
            assertEquals(ReservationStatus.ACTIVE, reservation.status)
            assertTrue(gateway.intentExistedBeforeReserve)
        }

    @Test
    fun ownListingIsRejectedWithoutWritingAnything() =
        runBlocking {
            assertFailsWith<AccessDeniedException> { service.placeReservation(seller, listingId) }
            assertNull(gateway.activeReservation)
            assertTrue(store.rows.isEmpty())
        }

    @Test
    fun missingListingDoesNotCreateAnIntent() =
        runBlocking {
            assertFailsWith<StatusException> { service.placeReservation(buyer, UUID.randomUUID()) }
            assertTrue(store.rows.isEmpty())
        }

    @Test
    fun lostReplyKeepsIntentAndReusesReservationId() =
        runBlocking {
            gateway.loseReply = true
            val key = UUID.randomUUID()
            val pending = service.placeReservation(buyer, listingId, key)
            assertEquals(ReservationStatus.PENDING, pending.status)
            assertEquals(pending.id, gateway.activeReservation)
            val recovered = service.placeReservation(buyer, listingId, key)
            assertEquals(pending.id, recovered.id)
            assertEquals(ReservationStatus.ACTIVE, recovered.status)
            assertEquals(1, store.rows.size)
            assertEquals(1, gateway.requestIds.distinct().size)
        }

    @Test
    fun databaseFailureAfterRemoteSuccessCanBeRecovered() =
        runBlocking {
            store.failCompletion = true
            val key = UUID.randomUUID()
            assertFailsWith<DataAccessResourceFailureException> { service.placeReservation(buyer, listingId, key) }
            assertEquals(
                ReservationStatus.PENDING,
                store.rows.values
                    .single()
                    .status,
            )
            store.expireClaims()
            val restarted = ReservationService(store, gateway, ReservationProcessor(store, gateway))
            val recovered = restarted.placeReservation(buyer, listingId, key)
            assertEquals(ReservationStatus.ACTIVE, recovered.status)
            assertEquals(gateway.activeReservation, recovered.id)
            assertEquals(1, store.rows.size)
        }

    @Test
    fun permanentRejectionIsNotRetriedAsANewReservation() =
        runBlocking {
            val first = service.placeReservation(buyer, listingId)
            val key = UUID.randomUUID()
            val secondBuyer = UUID.randomUUID()
            repeat(2) {
                assertFailsWith<StatusException> { service.placeReservation(secondBuyer, listingId, key) }
            }
            assertEquals(first.id, gateway.activeReservation)
            assertEquals(1, store.rows.values.count { it.status == ReservationStatus.ACTIVE })
            assertEquals(1, store.rows.values.count { it.status == ReservationStatus.FAILED })
        }

    private inner class FakeListings : ListingGateway {
        var activeReservation: UUID? = null
        var loseReply = false
        var intentExistedBeforeReserve = false
        val requestIds = mutableListOf<UUID>()

        override suspend fun getListing(id: UUID): ListingInfo {
            if (id != listingId) throw Status.NOT_FOUND.asException()
            return ListingInfo(id, seller)
        }

        override suspend fun reserve(
            listingId: UUID,
            reservationId: UUID,
            buyerId: UUID,
        ) {
            requestIds.add(reservationId)
            intentExistedBeforeReserve = store.rows[reservationId]?.status == ReservationStatus.PENDING
            if (activeReservation != null && activeReservation != reservationId) throw Status.FAILED_PRECONDITION.asException()
            activeReservation = reservationId
            if (loseReply) {
                loseReply = false
                throw Status.UNAVAILABLE.asException()
            }
        }

        override suspend fun release(
            listingId: UUID,
            reservationId: UUID,
        ) {
            activeReservation = null
        }

        override suspend fun markSold(
            listingId: UUID,
            reservationId: UUID,
        ) = Unit
    }

    private class FakeStore : ReservationStore {
        val rows = linkedMapOf<UUID, Reservation>()
        private val claims = mutableMapOf<UUID, UUID>()
        var failCompletion = false

        fun expireClaims() {
            claims.clear()
        }

        override fun find(id: UUID): Reservation? = rows[id]

        override fun get(id: UUID): Reservation = rows[id] ?: throw ReservationNotFoundException(id)

        override fun forBuyer(id: UUID): List<Reservation> = rows.values.filter { it.buyerId == id }

        override fun forSeller(id: UUID): List<Reservation> = rows.values.filter { it.sellerId == id }

        override fun create(
            id: UUID,
            listingId: UUID,
            buyerId: UUID,
            sellerId: UUID,
        ): Reservation = rows.getOrPut(id) { Reservation(id, listingId, buyerId, sellerId, ReservationStatus.PENDING) }

        override fun prepare(
            id: UUID,
            actor: UUID,
            operation: ReservationOperation,
        ): Reservation = error("Action preparation is exercised against PostgreSQL in integrationTest")

        override fun claim(id: UUID): ReservationWork? {
            val row = get(id)
            val operation = ReservationOperation.forStatus(row.status) ?: return null
            if (claims.containsKey(id)) return null
            val token = UUID.randomUUID()
            claims[id] = token
            return ReservationWork(row, operation, token, 1)
        }

        override fun complete(work: ReservationWork): Reservation {
            if (failCompletion) {
                failCompletion = false
                throw DataAccessResourceFailureException("Database unavailable")
            }
            return update(work, work.operation.completed, null)
        }

        override fun postpone(
            work: ReservationWork,
            code: String,
        ): Reservation = update(work, work.operation.pending, code)

        override fun reject(
            work: ReservationWork,
            code: String,
        ): Reservation = update(work, ReservationStatus.FAILED, code)

        override fun dueIds(limit: Int): List<UUID> = emptyList()

        private fun update(
            work: ReservationWork,
            status: ReservationStatus,
            code: String?,
        ): Reservation {
            val row = get(work.reservation.id)
            if (claims[row.id] != work.token) return row
            claims.remove(row.id)
            return row.copy(status = status, failureCode = code).also { rows[row.id] = it }
        }
    }
}
