package ru.shpakova.marketplace.clients

import io.grpc.ManagedChannelBuilder
import io.grpc.Status
import ru.shpakova.marketplace.contracts.user.v1.GetOrCreateUserRequest
import ru.shpakova.marketplace.contracts.user.v1.UserServiceGrpcKt
import java.util.UUID
import java.util.concurrent.TimeUnit

class UserGrpcClient(
    host: String,
    port: Int,
    private val retry: GrpcRetryPolicy = GrpcRetryPolicy(),
) : AutoCloseable {
    private val channel =
        ManagedChannelBuilder
            .forAddress(host, port)
            .usePlaintext()
            .build()

    private val stub =
        UserServiceGrpcKt.UserServiceCoroutineStub(channel)

    suspend fun getOrCreateUser(subject: String): UUID {
        val request =
            GetOrCreateUserRequest
                .newBuilder()
                .setKeycloakSubject(subject)
                .build()

        val response =
            retry.execute { timeout ->
                stub.withDeadlineAfter(timeout, TimeUnit.MILLISECONDS).getOrCreateUser(request)
            }
        return try {
            UUID.fromString(response.id)
        } catch (_: IllegalArgumentException) {
            throw Status.DATA_LOSS.withDescription("Invalid user service response").asException()
        }
    }

    override fun close() {
        channel.shutdown()

        try {
            if (!channel.awaitTermination(5, TimeUnit.SECONDS)) {
                channel.shutdownNow()
            }
        } catch (_: InterruptedException) {
            channel.shutdownNow()
            Thread.currentThread().interrupt()
        }
    }
}
