package ru.shpakova.marketplace

import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import ru.shpakova.marketplace.contracts.user.v1.GetOrCreateUserRequest
import ru.shpakova.marketplace.contracts.user.v1.UserServiceGrpcKt
import ru.shpakova.marketplace.grpc.GrpcServerLifecycle
import ru.shpakova.marketplace.repositories.jpa.UserJpaRepository
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@SpringBootTest(properties = ["grpc.port=0"])
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class UserGrpcIntegrationTest {
    @Autowired
    private lateinit var lifecycle: GrpcServerLifecycle

    @Autowired
    private lateinit var users: UserJpaRepository

    private lateinit var channel: ManagedChannel
    private lateinit var stub: UserServiceGrpcKt.UserServiceCoroutineStub

    @BeforeEach
    fun connect() {
        channel =
            ManagedChannelBuilder
                .forAddress("127.0.0.1", lifecycle.port)
                .usePlaintext()
                .build()
        stub = UserServiceGrpcKt.UserServiceCoroutineStub(channel)
    }

    @AfterEach
    fun disconnect() {
        channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
    }

    @Test
    fun repeatedCallsReturnTheSamePersistedUser() =
        runBlocking {
            val subject = "subject-${UUID.randomUUID()}"
            val request = request(subject)

            val first = stub.withDeadlineAfter(10, TimeUnit.SECONDS).getOrCreateUser(request)
            val second = stub.withDeadlineAfter(10, TimeUnit.SECONDS).getOrCreateUser(request)

            assertEquals(first.id, second.id)
            assertEquals(UUID.fromString(first.id), users.findByKeycloakSubject(subject)?.id)
        }

    @Test
    fun concurrentCallsCreateOnlyOneUser() =
        runBlocking {
            val subject = "concurrent-${UUID.randomUUID()}"
            val responses =
                (1..8)
                    .map {
                        async {
                            stub.withDeadlineAfter(10, TimeUnit.SECONDS).getOrCreateUser(request(subject))
                        }
                    }.awaitAll()

            assertEquals(1, responses.map { it.id }.distinct().size)
            assertEquals(1, users.findAll().count { it.keycloakSubject == subject })
        }

    @Test
    fun blankSubjectReturnsInvalidArgument() =
        runBlocking {
            val error =
                assertFailsWith<StatusException> {
                    stub.withDeadlineAfter(10, TimeUnit.SECONDS).getOrCreateUser(request(" "))
                }

            assertEquals(Status.Code.INVALID_ARGUMENT, error.status.code)
        }

    private fun request(subject: String): GetOrCreateUserRequest = GetOrCreateUserRequest.newBuilder().setKeycloakSubject(subject).build()

    companion object {
        @Container
        @JvmField
        val postgres = PostgreSQLContainer("postgres:17.11")

        @DynamicPropertySource
        @JvmStatic
        fun databaseProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", postgres::getJdbcUrl)
            registry.add("spring.datasource.username", postgres::getUsername)
            registry.add("spring.datasource.password", postgres::getPassword)
        }
    }
}
