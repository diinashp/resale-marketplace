package ru.shpakova.marketplace.clients

import io.grpc.ManagedChannelBuilder
import io.grpc.Status
import ru.shpakova.marketplace.contracts.listing.v1.GetListingRequest
import ru.shpakova.marketplace.contracts.listing.v1.ListingServiceGrpcKt
import ru.shpakova.marketplace.contracts.listing.v1.MarkListingSoldRequest
import ru.shpakova.marketplace.contracts.listing.v1.ReleaseListingRequest
import ru.shpakova.marketplace.contracts.listing.v1.ReserveListingRequest
import java.util.UUID
import java.util.concurrent.TimeUnit

class ListingGrpcClient(
    host: String,
    port: Int,
    private val retry: GrpcRetryPolicy = GrpcRetryPolicy(),
) : ListingGateway,
    AutoCloseable {
    private val channel = ManagedChannelBuilder.forAddress(host, port).usePlaintext().build()
    private val stub = ListingServiceGrpcKt.ListingServiceCoroutineStub(channel)

    private fun client(timeout: Long) = stub.withDeadlineAfter(timeout, TimeUnit.MILLISECONDS)

    override suspend fun getListing(id: UUID): ListingInfo {
        val request = GetListingRequest.newBuilder().setListingId(id.toString()).build()
        val response = retry.execute { client(it).getListing(request) }
        return try {
            ListingInfo(UUID.fromString(response.id), UUID.fromString(response.sellerId))
        } catch (_: IllegalArgumentException) {
            throw Status.DATA_LOSS.withDescription("Invalid listing service response").asException()
        }
    }

    override suspend fun reserve(
        listingId: UUID,
        reservationId: UUID,
        buyerId: UUID,
    ) {
        val request =
            ReserveListingRequest
                .newBuilder()
                .setListingId(listingId.toString())
                .setReservationId(reservationId.toString())
                .setBuyerId(buyerId.toString())
                .build()
        retry.execute { client(it).reserveListing(request) }
    }

    override suspend fun release(
        listingId: UUID,
        reservationId: UUID,
    ) {
        val request =
            ReleaseListingRequest
                .newBuilder()
                .setListingId(listingId.toString())
                .setReservationId(reservationId.toString())
                .build()
        retry.execute { client(it).releaseListing(request) }
    }

    override suspend fun markSold(
        listingId: UUID,
        reservationId: UUID,
    ) {
        val request =
            MarkListingSoldRequest
                .newBuilder()
                .setListingId(listingId.toString())
                .setReservationId(reservationId.toString())
                .build()
        retry.execute { client(it).markListingSold(request) }
    }

    override fun close() {
        channel.shutdown()
        try {
            if (!channel.awaitTermination(5, TimeUnit.SECONDS)) channel.shutdownNow()
        } catch (_: InterruptedException) {
            channel.shutdownNow()
            Thread.currentThread().interrupt()
        }
    }
}
