package ru.shpakova.marketplace

import io.grpc.ManagedChannelBuilder
import io.grpc.ServerBuilder
import io.grpc.Status
import kotlinx.coroutines.CompletableDeferred
import ru.shpakova.marketplace.contracts.listing.v1.GetListingRequest
import ru.shpakova.marketplace.contracts.listing.v1.ListingServiceGrpcKt
import ru.shpakova.marketplace.contracts.listing.v1.ListingSnapshot
import ru.shpakova.marketplace.contracts.listing.v1.MarkListingSoldRequest
import ru.shpakova.marketplace.contracts.listing.v1.ReleaseListingRequest
import ru.shpakova.marketplace.contracts.listing.v1.ReserveListingRequest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

internal class ListingFaultProxy(
    targetPort: Int,
) : AutoCloseable {
    enum class Method { RESERVE, RELEASE, COMPLETE }

    class Fault(
        val method: Method,
        val listingId: String,
        val before: Boolean,
        val unavailable: Boolean,
    ) {
        val reached = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()

        @Volatile
        var reservationId: String? = null
    }

    private val fault = AtomicReference<Fault?>()
    private val counts = ConcurrentHashMap<String, AtomicInteger>()
    private val channel = ManagedChannelBuilder.forAddress("127.0.0.1", targetPort).usePlaintext().build()
    private val stub = ListingServiceGrpcKt.ListingServiceCoroutineStub(channel)
    private val handler =
        object : ListingServiceGrpcKt.ListingServiceCoroutineImplBase() {
            override suspend fun getListing(request: GetListingRequest): ListingSnapshot =
                stub.withDeadlineAfter(2, TimeUnit.SECONDS).getListing(request)

            override suspend fun reserveListing(request: ReserveListingRequest): ListingSnapshot =
                invoke(Method.RESERVE, request.listingId, request.reservationId) {
                    stub.withDeadlineAfter(2, TimeUnit.SECONDS).reserveListing(request)
                }

            override suspend fun releaseListing(request: ReleaseListingRequest): ListingSnapshot =
                invoke(Method.RELEASE, request.listingId, request.reservationId) {
                    stub.withDeadlineAfter(2, TimeUnit.SECONDS).releaseListing(request)
                }

            override suspend fun markListingSold(request: MarkListingSoldRequest): ListingSnapshot =
                invoke(Method.COMPLETE, request.listingId, request.reservationId) {
                    stub.withDeadlineAfter(2, TimeUnit.SECONDS).markListingSold(request)
                }
        }
    private val server =
        ServerBuilder
            .forPort(0)
            .addService(handler)
            .build()
            .start()
    val port: Int get() = server.port

    fun pause(
        method: Method,
        listingId: String,
        before: Boolean = false,
    ): Fault = Fault(method, listingId, before, false).also { fault.set(it) }

    fun unavailable(
        method: Method,
        listingId: String,
    ) {
        fault.set(Fault(method, listingId, true, true))
    }

    fun clear() {
        fault.getAndSet(null)?.release?.complete(Unit)
    }

    fun callCount(
        method: Method,
        listingId: String,
    ): Int = counts[method.name + listingId]?.get() ?: 0

    private suspend fun invoke(
        method: Method,
        listingId: String,
        reservationId: String,
        call: suspend () -> ListingSnapshot,
    ): ListingSnapshot {
        counts.computeIfAbsent(method.name + listingId) { AtomicInteger() }.incrementAndGet()
        val candidate = fault.get()
        val selected =
            candidate?.takeIf {
                it.method == method && it.listingId == listingId && (it.unavailable || fault.compareAndSet(it, null))
            }
        if (selected?.unavailable == true) throw Status.UNAVAILABLE.withDescription("Test service outage").asException()
        if (selected != null) {
            selected.reservationId = reservationId
            if (selected.before) {
                selected.reached.countDown()
                selected.release.await()
            }
        }
        val response = call()
        if (selected != null && !selected.before) {
            selected.reached.countDown()
            selected.release.await()
        }
        return response
    }

    override fun close() {
        clear()
        server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
        channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
    }
}
