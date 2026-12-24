package ru.shpakova.marketplace.services

import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.stereotype.Service
import ru.shpakova.marketplace.clients.GrpcRetryPolicy
import ru.shpakova.marketplace.clients.ListingGateway
import ru.shpakova.marketplace.domain.reservation.Reservation
import java.util.UUID

@Service
class ReservationProcessor(
    private val store: ReservationStore,
    private val listings: ListingGateway,
) {
    suspend fun process(id: UUID): Reservation {
        val work =
            withContext(Dispatchers.IO) { store.claim(id) }
                ?: return withContext(Dispatchers.IO) { store.get(id) }
        try {
            val row = work.reservation
            when (work.operation) {
                ReservationOperation.CREATE -> listings.reserve(row.listingId, row.id, row.buyerId)
                ReservationOperation.CANCEL -> listings.release(row.listingId, row.id)
                ReservationOperation.COMPLETE -> listings.markSold(row.listingId, row.id)
            }
            return withContext(Dispatchers.IO) { store.complete(work) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (error !is StatusException && error !is StatusRuntimeException) throw error
            val code = Status.fromThrowable(error).code.name
            return withContext(Dispatchers.IO) {
                if (GrpcRetryPolicy.isRetryable(error)) store.postpone(work, code) else store.reject(work, code)
            }
        }
    }
}
