package ru.shpakova.marketplace.clients

import io.grpc.Server
import io.grpc.ServerBuilder
import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import ru.shpakova.marketplace.contracts.user.v1.GetOrCreateUserRequest
import ru.shpakova.marketplace.contracts.user.v1.UserResponse
import ru.shpakova.marketplace.contracts.user.v1.UserServiceGrpcKt
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class UserGrpcClientTest {
    private val expectedId = UUID.randomUUID()
    private lateinit var server: Server
    private lateinit var client: UserGrpcClient

    @BeforeTest
    fun startServer() {
        val handler =
            object : UserServiceGrpcKt.UserServiceCoroutineImplBase() {
                override suspend fun getOrCreateUser(request: GetOrCreateUserRequest): UserResponse {
                    when (request.keycloakSubject) {
                        "known-subject" -> Unit
                        "slow" -> delay(10_000)
                        else -> throw Status.INVALID_ARGUMENT.asException()
                    }

                    return UserResponse.newBuilder().setId(expectedId.toString()).build()
                }
            }

        server =
            ServerBuilder
                .forPort(0)
                .addService(handler)
                .build()
                .start()
        client = UserGrpcClient("127.0.0.1", server.port, GrpcRetryPolicy(500, 3, 10))
    }

    @AfterTest
    fun stopServer() {
        client.close()
        server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
    }

    @Test
    fun returnsUserIdOverGrpc() =
        runBlocking {
            assertEquals(expectedId, client.getOrCreateUser("known-subject"))
        }

    @Test
    fun preservesRemoteErrorStatus() =
        runBlocking {
            val error =
                assertFailsWith<StatusException> {
                    client.getOrCreateUser("invalid")
                }

            assertEquals(Status.Code.INVALID_ARGUMENT, error.status.code)
        }

    @Test
    fun limitsWaitingForSlowService() =
        runBlocking {
            val error =
                assertFailsWith<StatusException> {
                    client.getOrCreateUser("slow")
                }

            assertEquals(Status.Code.DEADLINE_EXCEEDED, error.status.code)
        }
}
