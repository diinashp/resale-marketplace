package ru.shpakova.marketplace.grpc

import io.grpc.Status
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Component
import ru.shpakova.marketplace.contracts.listing.v1.GetListingRequest
import ru.shpakova.marketplace.contracts.listing.v1.ListingServiceGrpcKt
import ru.shpakova.marketplace.contracts.listing.v1.ListingSnapshot
import ru.shpakova.marketplace.contracts.listing.v1.MarkListingSoldRequest
import ru.shpakova.marketplace.contracts.listing.v1.ReleaseListingRequest
import ru.shpakova.marketplace.contracts.listing.v1.ReserveListingRequest
import ru.shpakova.marketplace.domain.listing.Listing
import ru.shpakova.marketplace.exceptions.InvalidStateTransitionException
import ru.shpakova.marketplace.exceptions.ListingNotFoundException
import ru.shpakova.marketplace.exceptions.ReservationIdConflictException
import ru.shpakova.marketplace.services.ListingReservationService
import java.util.UUID
import ru.shpakova.marketplace.contracts.listing.v1.ListingStatus as GrpcListingStatus

@Component
class ListingGrpcHandler(
    private val service: ListingReservationService,
) : ListingServiceGrpcKt.ListingServiceCoroutineImplBase() {
    private val logger = LoggerFactory.getLogger(ListingGrpcHandler::class.java)

    override suspend fun getListing(request: GetListingRequest): ListingSnapshot =
        execute { service.getListing(UUID.fromString(request.listingId)) }

    override suspend fun reserveListing(request: ReserveListingRequest): ListingSnapshot =
        execute {
            service.reserve(UUID.fromString(request.listingId), UUID.fromString(request.reservationId), UUID.fromString(request.buyerId))
        }

    override suspend fun releaseListing(request: ReleaseListingRequest): ListingSnapshot =
        execute { service.release(UUID.fromString(request.listingId), UUID.fromString(request.reservationId)) }

    override suspend fun markListingSold(request: MarkListingSoldRequest): ListingSnapshot =
        execute { service.markSold(UUID.fromString(request.listingId), UUID.fromString(request.reservationId)) }

    private suspend fun execute(action: () -> Listing): ListingSnapshot =
        withContext(Dispatchers.IO) {
            try {
                val listing = action()
                val response =
                    ListingSnapshot
                        .newBuilder()
                        .setId(listing.id.toString())
                        .setSellerId(listing.sellerId.toString())
                        .setStatus(GrpcListingStatus.valueOf("LISTING_STATUS_" + listing.status.name))
                listing.reservationId?.let { response.setReservationId(it.toString()) }
                response.build()
            } catch (error: CancellationException) {
                throw error
            } catch (error: ListingNotFoundException) {
                throw Status.NOT_FOUND.withDescription(error.message).asException()
            } catch (error: ReservationIdConflictException) {
                throw Status.ALREADY_EXISTS.withDescription(error.message).asException()
            } catch (error: DataIntegrityViolationException) {
                throw Status.ALREADY_EXISTS.withDescription("Reservation identifier is already used").asException()
            } catch (error: AccessDeniedException) {
                throw Status.PERMISSION_DENIED.withDescription(error.message).asException()
            } catch (error: IllegalArgumentException) {
                throw Status.INVALID_ARGUMENT.withDescription(error.message).asException()
            } catch (error: IllegalStateException) {
                throw Status.FAILED_PRECONDITION.withDescription(error.message).asException()
            } catch (error: InvalidStateTransitionException) {
                throw Status.FAILED_PRECONDITION.withDescription(error.message).asException()
            } catch (error: RuntimeException) {
                logger.error("Listing RPC failed", error)
                throw Status.INTERNAL.withDescription("Unable to process listing operation").asException()
            }
        }
}
