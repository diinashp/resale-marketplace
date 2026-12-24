package ru.shpakova.marketplace

import com.nimbusds.jose.JOSEObjectType
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import com.sun.net.httpserver.HttpServer
import org.apache.kafka.clients.admin.Admin
import org.apache.kafka.clients.admin.NewTopic
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.TopicPartition
import org.apache.kafka.common.serialization.ByteArraySerializer
import org.apache.kafka.common.serialization.StringSerializer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.TestMethodOrder
import org.testcontainers.DockerClientFactory
import org.testcontainers.kafka.KafkaContainer
import org.testcontainers.postgresql.PostgreSQLContainer
import ru.shpakova.marketplace.contracts.events.v1.ReservationEvent
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MarketplaceApiIntegrationTest {
    private val listingPort = freePort()
    private val reservationPort = freePort()
    private val notificationPort = freePort()
    private val userPort = freePort()
    private val listingGrpcPort = freePort()
    private val processes = mutableListOf<Process>()
    private lateinit var listingProcess: Process
    private lateinit var reservationProcess: Process
    private lateinit var proxy: ListingFaultProxy
    private val users = UsersProbe()

    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
    private val json = JsonMapper.builder().build()

    @BeforeAll
    fun startServices() {
        try {
            DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password).use { connection ->
                connection.createStatement().use { statement ->
                    for (name in listOf(
                        "marketplace_users",
                        "marketplace_listings",
                        "marketplace_reservations",
                        "marketplace_notifications",
                    )) {
                        statement.execute("CREATE DATABASE " + name)
                    }
                }
            }
            Admin.create(mapOf("bootstrap.servers" to kafka.bootstrapServers)).use { admin ->
                admin.createTopics(listOf(NewTopic("reservation-events", 3, 1))).all().get(20, TimeUnit.SECONDS)
            }
            startProcess("user-service", 0, userPort, "marketplace_users")
            listingProcess = startProcess("listing-service", listingPort, listingGrpcPort, "marketplace_listings")
            proxy = ListingFaultProxy(listingGrpcPort)
            reservationProcess = startProcess("reservation-service", reservationPort, 0, "marketplace_reservations")
            startProcess("notification-service", notificationPort, 0, "marketplace_notifications")
        } catch (error: Throwable) {
            processes.asReversed().forEach { stopProcess(it) }
            throw error
        }
    }

    private fun startProcess(
        module: String,
        httpPort: Int,
        grpcPort: Int,
        database: String,
    ): Process {
        val jar = checkNotNull(System.getProperty("services." + module + ".jar"))
        val logs = Path.of("build", "integration-services", module + ".log").toAbsolutePath()
        Files.createDirectories(logs.parent)
        val builder =
            ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx256m",
                "-jar",
                jar,
            ).redirectErrorStream(true).redirectOutput(logs.toFile())
        builder.environment().putAll(
            mapOf(
                "SPRING_DATASOURCE_URL" to databaseUrl(database),
                "SPRING_DATASOURCE_USERNAME" to postgres.username,
                "SPRING_DATASOURCE_PASSWORD" to postgres.password,
                "POSTGRES_PASSWORD" to postgres.password,
                "SERVER_PORT" to httpPort.toString(),
                "GRPC_PORT" to grpcPort.toString(),
                "USER_SERVICE_HOST" to "127.0.0.1",
                "USER_SERVICE_PORT" to userPort.toString(),
                "LISTING_SERVICE_HOST" to "127.0.0.1",
                "LISTING_SERVICE_PORT" to (if (module == "reservation-service") proxy.port else listingGrpcPort).toString(),
                "GRPC_CLIENT_TIMEOUT_MS" to "1000",
                "GRPC_CLIENT_MAX_ATTEMPTS" to "3",
                "RESERVATION_WORKFLOW_LEASE_MS" to "5000",
                "RESERVATION_WORKFLOW_RETRY_BASE_MS" to "100",
                "RESERVATION_WORKFLOW_RETRY_MAX_MS" to "1000",
                "RESERVATION_WORKFLOW_POLL_MS" to "200",
                "JWT_ISSUER_URI" to issuerUri,
                "KAFKA_BOOTSTRAP_SERVERS" to kafka.bootstrapServers,
                "KAFKA_DELIVERY_TIMEOUT_MS" to "1500",
                "KAFKA_REQUEST_TIMEOUT_MS" to "500",
                "KAFKA_MAX_BLOCK_MS" to "500",
                "OUTBOX_PUBLISH_TIMEOUT_MS" to "2500",
                "OUTBOX_LEASE_MS" to "5000",
                "OUTBOX_POLL_MS" to "200",
                "OUTBOX_RETRY_BASE_MS" to "100",
                "OUTBOX_RETRY_MAX_MS" to "1000",
                "KEYCLOAK_JWK_SET_URI" to "http://127.0.0.1:" + jwks.address.port + "/certs",
            ),
        )
        val process = builder.start()
        processes.add(process)
        val port = if (httpPort != 0) httpPort else grpcPort
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60)
        while (System.nanoTime() < deadline && process.isAlive) {
            try {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 200) }
                return process
            } catch (_: java.io.IOException) {
                Thread.sleep(100)
            }
        }
        error(module + " did not start:\n" + Files.readString(logs))
    }

    private fun stopProcess(process: Process) {
        process.destroy()
        if (!process.waitFor(25, TimeUnit.SECONDS)) {
            process.destroyForcibly().waitFor(5, TimeUnit.SECONDS)
        }
    }

    @AfterAll
    fun stopInfrastructure() {
        processes.asReversed().forEach { stopProcess(it) }
        if (this::proxy.isInitialized) proxy.close()
        jwks.stop(0)
        postgres.stop()
        kafka.stop()
    }

    @Test
    fun healthAndOpenApiAreAvailableWithoutAuthentication() {
        for (port in listOf(listingPort, reservationPort, notificationPort)) {
            fun read(path: String): HttpResponse<String> =
                http.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET().build(),
                    HttpResponse.BodyHandlers.ofString(),
                )
            val health = read("/actuator/health")
            assertEquals(200, health.statusCode(), health.body())
            assertEquals("UP", body(health).path("status").asString())
            assertFalse(body(health).has("components"))
            val docs = read("/v3/api-docs")
            assertEquals(200, docs.statusCode(), docs.body())
            val schema = body(docs)
            assertTrue(schema.path("components").path("securitySchemes").has("keycloak"))
            if (port == reservationPort) {
                val create = schema.path("paths").path("/api/reservations").path("post")
                assertTrue(create.path("responses").has("201"))
                assertTrue(create.path("responses").has("202"))
                assertTrue(create.path("parameters").any { it.path("name").asString() == "Idempotency-Key" })
            }
        }
    }

    @Test
    fun createListingUsesJwtSubjectAndReusesLocalProfile() {
        val seller = Actor()
        val first = createListing(seller, "Camera")
        val second = createListing(seller, "Book")
        val profile = users.findByKeycloakSubject(seller.subject)

        assertNotNull(profile)
        assertEquals(profile!!.id.toString(), first.path("sellerId").asString())
        assertEquals(first.path("sellerId"), second.path("sellerId"))
        assertEquals(1, users.findAll().count { it.keycloakSubject == seller.subject })
        assertEquals("AVAILABLE", first.path("status").asString())
        val fetched = get("/api/listing/${first.path("id").asString()}")
        assertEquals(200, fetched.statusCode())
        val fetchedListing = body(fetched)
        for (field in listOf("id", "sellerId", "title", "description", "status")) {
            assertEquals(first.path(field), fetchedListing.path(field), field)
        }
        assertEquals(25, fetchedListing.path("price").asInt())
    }

    @Test
    fun invalidListingRequestReturnsBadRequestForAuthenticatedUser() {
        val response =
            request(
                "POST",
                "/api/listing",
                Actor(),
                mapOf(
                    "title" to " ",
                    "description" to "x",
                    "price" to -1,
                ),
            )

        assertEquals(400, response.statusCode(), response.body())
        assertTrue(response.body().contains("title"), response.body())
        assertTrue(response.body().contains("price"), response.body())
    }

    @Test
    fun listingTitleLongerThan50CharactersReturnsBadRequest() {
        val response = request("POST", "/api/listing", Actor(), listingJson("x".repeat(51)))

        assertEquals(400, response.statusCode(), response.body())
        assertTrue(response.body().contains("title"), response.body())
    }

    @Test
    fun sellerFiltersOwnListingsWhilePublicSearchOnlyReturnsAvailableListings() {
        val seller = Actor()
        val buyer = Actor()
        val available = createListing(seller, "Available")
        val reserved = createListing(seller, "Reserved")
        val reservedId = reserved.path("id").asString()
        createReservation(buyer, reservedId)

        val own = get("/api/listing/seller?status=RESERVED", seller)
        assertEquals(200, own.statusCode(), own.body())
        assertTrue(hasId(body(own), reservedId))
        assertFalse(hasId(body(own), available.path("id").asString()))
        assertFalse(hasId(body(get("/api/listing/seller?status=RESERVED", buyer)), reservedId))

        val publicListings = get("/api/listing?sellerId=${available.path("sellerId").asString()}")
        assertEquals(200, publicListings.statusCode(), publicListings.body())
        assertTrue(hasId(body(publicListings), available.path("id").asString()))
        assertFalse(hasId(body(publicListings), reservedId))
    }

    @Test
    fun bookingCancellationAndReceiptConfirmationUpdateBothRecords() {
        val seller = Actor()
        val buyer = Actor()
        val listingId = createListing(seller, "Purchase").path("id").asString()
        val cancelled = createReservation(buyer, listingId)
        val cancelledId = cancelled.path("id").asString()

        assertEquals(204, request("POST", "/api/reservations/$cancelledId/cancel", seller).statusCode())
        assertEquals("CANCELLED", body(get("/api/reservations/$cancelledId", buyer)).path("status").asString())
        assertEquals("AVAILABLE", body(get("/api/listing/$listingId")).path("status").asString())

        val active = createReservation(buyer, listingId)
        val reservationId = active.path("id").asString()
        assertTrue(hasId(body(get("/api/reservations/buyer", buyer)), reservationId))
        assertTrue(hasId(body(get("/api/reservations/seller", seller)), reservationId))
        assertFalse(hasId(body(get("/api/reservations/buyer", seller)), reservationId))
        assertFalse(hasId(body(get("/api/reservations/seller", buyer)), reservationId))

        assertEquals(204, request("POST", "/api/reservations/$reservationId/confirm-receipt", buyer).statusCode())
        val completed = body(get("/api/reservations/$reservationId", buyer))
        assertEquals("COMPLETED", completed.path("status").asString())
        assertFalse(completed.path("createdAt").isMissingNode)
        assertFalse(completed.path("updatedAt").isMissingNode)
        assertEquals("SOLD", body(get("/api/listing/$listingId")).path("status").asString())
        assertTrue(hasId(body(get("/api/listing/seller?status=SOLD", seller)), listingId))
    }

    @Test
    fun reservedListingAndReservationEnforceDifferentVisibilityRules() {
        val seller = Actor()
        val buyer = Actor()
        val outsider = Actor()
        val listingId = createListing(seller).path("id").asString()
        val reservationId = createReservation(buyer, listingId).path("id").asString()

        assertEquals(401, get("/api/listing/$listingId").statusCode())
        assertEquals(200, get("/api/listing/$listingId", seller).statusCode())
        assertForbidden(get("/api/listing/$listingId", buyer))
        assertForbidden(get("/api/listing/$listingId", outsider))
        assertEquals(200, get("/api/reservations/$reservationId", seller).statusCode())
        assertEquals(200, get("/api/reservations/$reservationId", buyer).statusCode())
        assertForbidden(get("/api/reservations/$reservationId", outsider))
        assertForbidden(request("POST", "/api/reservations/$reservationId/cancel", outsider))
        assertForbidden(request("POST", "/api/reservations/$reservationId/confirm-receipt", outsider))
        assertForbidden(request("POST", "/api/reservations/$reservationId/confirm-receipt", seller))
        assertEquals(204, request("POST", "/api/reservations/$reservationId/cancel", buyer).statusCode())
        assertEquals("AVAILABLE", body(get("/api/listing/$listingId")).path("status").asString())
    }

    @Test
    fun sellerCannotReserveOwnListing() {
        val seller = Actor()
        val listingId = createListing(seller).path("id").asString()

        assertForbidden(request("POST", "/api/reservations", seller, mapOf("listingId" to listingId)))
        assertEquals("AVAILABLE", body(get("/api/listing/$listingId")).path("status").asString())
        assertEquals(0, body(get("/api/reservations/seller", seller)).size())
    }

    @Test
    fun onlyOwnerCanUpdateDeleteAndRestoreListing() {
        val seller = Actor()
        val outsider = Actor()
        val listing = createListing(seller)
        val id = listing.path("id").asString()
        val path = "/api/listing/$id"

        assertForbidden(request("PATCH", path, outsider, mapOf("price" to 99)))
        assertForbidden(request("DELETE", "$path?actorUserId=${listing.path("sellerId").asString()}", outsider))
        val updated = request("PATCH", path, seller, mapOf("price" to 99))
        assertEquals(200, updated.statusCode(), updated.body())
        assertEquals(99, body(updated).path("price").asInt())
        assertEquals(204, request("DELETE", path, seller).statusCode())
        assertEquals(409, get(path, seller).statusCode())
        assertTrue(hasId(body(get("/api/listing/seller?status=DELETED", seller)), id))
        assertFalse(hasId(body(get("/api/listing/seller?status=DELETED", outsider)), id))
        assertForbidden(request("POST", "$path/restore", outsider))
        val restored = request("POST", "$path/restore", seller)
        assertEquals(200, restored.statusCode(), restored.body())
        assertEquals("AVAILABLE", body(restored).path("status").asString())
        assertEquals(200, get(path).statusCode())
    }

    @Test
    fun protectedEndpointsRejectAnonymousRequests() {
        val id = UUID.randomUUID()
        val endpoints =
            listOf(
                "POST" to "/api/listing",
                "PATCH" to "/api/listing/$id",
                "DELETE" to "/api/listing/$id",
                "POST" to "/api/listing/$id/restore",
                "GET" to "/api/listing/seller?status=AVAILABLE",
                "POST" to "/api/reservations",
                "GET" to "/api/reservations/$id",
                "GET" to "/api/reservations/buyer",
                "GET" to "/api/reservations/seller",
                "POST" to "/api/reservations/$id/cancel",
                "POST" to "/api/reservations/$id/confirm-receipt",
            )
        for ((method, path) in endpoints) {
            val response = request(method, path)
            assertEquals(401, response.statusCode(), "$method $path: ${response.body()}")
        }
        assertEquals(200, get("/api/listing").statusCode())
        assertEquals(200, get("/v3/api-docs").statusCode())
    }

    @Test
    fun invalidJwtSignatureIssuerAudienceAndLifetimeAreRejected() {
        val subject = "invalid-${UUID.randomUUID()}"
        val now = Instant.now()
        val invalidTokens =
            mapOf(
                "malformed token" to "not-a-jwt",
                "wrong issuer" to token(subject, issuer = "https://other-issuer.example"),
                "wrong audience" to token(subject, audience = "another-api"),
                "missing audience" to token(subject, audience = null),
                "expired token" to token(subject, expiresAt = now.minusSeconds(300)),
                "future token" to token(subject, notBefore = now.plusSeconds(300)),
                "wrong signature" to token(subject, key = RSAKeyGenerator(2048).keyID(signingKey.keyID).generate()),
            )
        for ((label, jwt) in invalidTokens) {
            val response = request("GET", "/api/reservations/buyer", bearer = jwt)
            assertEquals(401, response.statusCode(), "$label: ${response.body()}")
        }
        assertEquals(null, users.findByKeycloakSubject(subject))
    }

    @Test
    fun signedTokenWithoutSubjectDoesNotCreateProfile() {
        val response = request("POST", "/api/listing", data = listingJson(), bearer = token(null))

        assertEquals(401, response.statusCode(), response.body())
    }

    @Test
    fun secondBookingOfReservedListingReturnsConflict() {
        val listingId = createListing(Actor()).path("id").asString()
        createReservation(Actor(), listingId)

        val response = request("POST", "/api/reservations", Actor(), mapOf("listingId" to listingId))
        assertEquals(409, response.statusCode(), response.body())
        assertEquals("CONFLICT", body(response).path("error").asString())
    }

    @Test
    fun simultaneousBookingsCreateOnlyOneReservation() {
        val seller = Actor()
        val listingId = createListing(seller).path("id").asString()
        val buyers = listOf(Actor(), Actor())
        val responses =
            concurrently { index ->
                request("POST", "/api/reservations", buyers[index], mapOf("listingId" to listingId))
            }

        assertEquals(listOf(201, 409), responses.map { it.statusCode() }.sorted())
        assertEquals(1, body(get("/api/reservations/seller", seller)).size())
    }

    @Test
    fun simultaneousFirstRequestsReuseOneLocalProfile() {
        val seller = Actor()
        val responses =
            concurrently { index ->
                request("POST", "/api/listing", seller, listingJson("Concurrent $index"))
            }

        responses.forEach { assertEquals(201, it.statusCode(), it.body()) }
        val owners = responses.map { body(it).path("sellerId").asString() }.toSet()
        assertEquals(1, owners.size)
        assertEquals(1, users.findAll().count { it.keycloakSubject == seller.subject })
        assertEquals(users.findByKeycloakSubject(seller.subject)!!.id.toString(), owners.single())
        assertNotEquals(body(responses[0]).path("id"), body(responses[1]).path("id"))
    }

    @Test
    fun publicFilteringSupportsSellerPriceAndPagination() {
        val seller = Actor()
        val cheap = createListing(seller, "Cheap", 10)
        val middle = createListing(seller, "Middle", 20)
        createListing(seller, "Expensive", 30)
        val sellerId = cheap.path("sellerId").asString()

        val filtered = get("/api/listing?sellerId=$sellerId&minPrice=15&maxPrice=25")
        assertEquals(200, filtered.statusCode(), filtered.body())
        assertEquals(1, body(filtered).size())
        assertEquals(middle.path("id"), body(filtered).path(0).path("id"))
        val page = get("/api/listing?sellerId=$sellerId&pageSize=1&pageNumber=1")
        assertEquals(200, page.statusCode(), page.body())
        assertEquals(middle.path("id"), body(page).path(0).path("id"))
        assertEquals(400, get("/api/listing?pageSize=0").statusCode())
        assertEquals(400, get("/api/listing?pageNumber=-1").statusCode())
    }

    @Test
    fun unknownListingReturnsNotFound() {
        val response = get("/api/listing/${UUID.randomUUID()}")

        assertEquals(404, response.statusCode())
        assertEquals("NOT_FOUND", body(response).path("error").asString())
    }

    @Test
    fun missingRemoteListingDoesNotCreateReservation() {
        val seller = Actor()
        val response = request("POST", "/api/reservations", seller, mapOf("listingId" to UUID.randomUUID().toString()))
        assertEquals(404, response.statusCode(), response.body())
        assertEquals(0, body(get("/api/reservations/buyer", seller)).size())
    }

    @Test
    fun concurrentCancellationAndConfirmationKeepStatesConsistent() {
        val seller = Actor()
        val buyer = Actor()
        val listingId = createListing(seller).path("id").asString()
        val reservationId = createReservation(buyer, listingId).path("id").asString()
        val responses =
            concurrently { index ->
                val operation = if (index == 0) "cancel" else "confirm-receipt"
                request("POST", "/api/reservations/" + reservationId + "/" + operation, buyer)
            }
        assertEquals(listOf(204, 409), responses.map { it.statusCode() }.sorted(), responses.map { it.body() }.toString())
        val status = body(get("/api/reservations/" + reservationId, buyer)).path("status").asString()
        val listingStatus = body(get("/api/listing/" + listingId, seller)).path("status").asString()
        assertEquals(if (status == "CANCELLED") "AVAILABLE" else "SOLD", listingStatus)
    }

    @Test
    @Order(Int.MAX_VALUE)
    fun unavailableListingServiceReturnsServiceUnavailable() {
        val listingId = createListing(Actor()).path("id").asString()
        stopProcess(listingProcess)
        val response = request("POST", "/api/reservations", Actor(), mapOf("listingId" to listingId))
        assertEquals(503, response.statusCode(), response.body())
    }

    @Test
    fun idempotencyKeyReusesReservationAndRejectsChangedPayload() {
        val seller = Actor()
        val buyer = Actor()
        val listingId = createListing(seller).path("id").asString()
        val key = UUID.randomUUID()
        val first = request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId), idempotencyKey = key)
        val replay = request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId), idempotencyKey = key)
        assertEquals(201, first.statusCode(), first.body())
        assertEquals(body(first).path("id"), body(replay).path("id"))
        assertEquals(1, body(get("/api/reservations/buyer", buyer)).size())
        val anotherId = createListing(seller).path("id").asString()
        val conflict = request("POST", "/api/reservations", buyer, mapOf("listingId" to anotherId), idempotencyKey = key)
        assertEquals(409, conflict.statusCode(), conflict.body())
        assertEquals("AVAILABLE", body(get("/api/listing/" + anotherId)).path("status").asString())
    }

    @Test
    fun concurrentRequestsWithSameKeyCreateOnlyOneReservation() {
        val seller = Actor()
        val buyer = Actor()
        val listingId = createListing(seller).path("id").asString()
        val key = UUID.randomUUID()
        val replies =
            concurrently {
                request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId), idempotencyKey = key)
            }
        replies.forEach { assertTrue(it.statusCode() in listOf(201, 202), it.body()) }
        val ids = replies.map { body(it).path("id").asString() }.toSet()
        assertEquals(1, ids.size)
        awaitReservation(ids.single(), buyer, "ACTIVE")
        assertEquals(1, body(get("/api/reservations/buyer", buyer)).size())
    }

    @Test
    fun deadlineAfterRemoteCommitDoesNotDuplicateReservation() {
        val seller = Actor()
        val buyer = Actor()
        val listingId = createListing(seller).path("id").asString()
        val fault = proxy.pause(ListingFaultProxy.Method.RESERVE, listingId)
        try {
            val response = request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId), idempotencyKey = UUID.randomUUID())
            assertEquals(201, response.statusCode(), response.body())
            assertTrue(proxy.callCount(ListingFaultProxy.Method.RESERVE, listingId) >= 2)
            assertEquals(1, body(get("/api/reservations/buyer", buyer)).size())
            assertEquals("RESERVED", body(get("/api/listing/" + listingId, seller)).path("status").asString())
        } finally {
            fault.release.complete(Unit)
            proxy.clear()
        }
    }

    @Test
    fun acceptedPendingReservationRecoversWhenDependencyReturns() {
        val seller = Actor()
        val buyer = Actor()
        val listingId = createListing(seller).path("id").asString()
        proxy.unavailable(ListingFaultProxy.Method.RESERVE, listingId)
        val response =
            try {
                request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId), idempotencyKey = UUID.randomUUID())
            } finally {
                proxy.clear()
            }
        assertEquals(202, response.statusCode(), response.body())
        assertEquals("PENDING", body(response).path("status").asString())
        val id = body(response).path("id").asString()
        awaitReservation(id, buyer, "ACTIVE")
        assertEquals("RESERVED", body(get("/api/listing/" + listingId, seller)).path("status").asString())
    }

    @Test
    fun cancellationBeforeDelayedReserveCannotResurrectTheBooking() {
        val seller = Actor()
        val buyer = Actor()
        val listingId = createListing(seller).path("id").asString()
        val fault = proxy.pause(ListingFaultProxy.Method.RESERVE, listingId, before = true)
        val pool = Executors.newSingleThreadExecutor()
        try {
            val pending =
                pool.submit<HttpResponse<String>> {
                    request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId), idempotencyKey = UUID.randomUUID())
                }
            assertTrue(fault.reached.await(10, TimeUnit.SECONDS))
            val id = checkNotNull(fault.reservationId)
            val cancel = request("POST", "/api/reservations/" + id + "/cancel", buyer)
            assertEquals(204, cancel.statusCode(), cancel.body())
            fault.release.complete(Unit)
            pending.get(15, TimeUnit.SECONDS)
            awaitReservation(id, buyer, "CANCELLED")
            assertEquals("AVAILABLE", body(get("/api/listing/" + listingId)).path("status").asString())
        } finally {
            fault.release.complete(Unit)
            proxy.clear()
            pool.shutdownNow()
        }
    }

    @Test
    fun processCrashAfterReserveCommitRecovers() {
        crashAfterCommit(ListingFaultProxy.Method.RESERVE)
    }

    @Test
    fun processCrashAfterReleaseCommitRecovers() {
        crashAfterCommit(ListingFaultProxy.Method.RELEASE)
    }

    @Test
    fun processCrashAfterSaleCommitRecovers() {
        crashAfterCommit(ListingFaultProxy.Method.COMPLETE)
    }

    private fun crashAfterCommit(method: ListingFaultProxy.Method) {
        val seller = Actor()
        val buyer = Actor()
        val listingId = createListing(seller).path("id").asString()
        val existingId =
            if (method == ListingFaultProxy.Method.RESERVE) {
                null
            } else {
                createReservation(buyer, listingId).path("id").asString()
            }
        val fault = proxy.pause(method, listingId)
        val pool = Executors.newSingleThreadExecutor()
        try {
            val inFlight =
                pool.submit<HttpResponse<String>> {
                    when (method) {
                        ListingFaultProxy.Method.RESERVE ->
                            request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId), idempotencyKey = UUID.randomUUID())
                        ListingFaultProxy.Method.RELEASE ->
                            request("POST", "/api/reservations/" + existingId + "/cancel", buyer)
                        ListingFaultProxy.Method.COMPLETE ->
                            request("POST", "/api/reservations/" + existingId + "/confirm-receipt", buyer)
                    }
                }
            assertTrue(fault.reached.await(10, TimeUnit.SECONDS))
            val id = checkNotNull(fault.reservationId)
            reservationProcess.destroyForcibly()
            assertTrue(reservationProcess.waitFor(5, TimeUnit.SECONDS))
            fault.release.complete(Unit)
            runCatching { inFlight.get(5, TimeUnit.SECONDS) }
            reservationProcess = startProcess("reservation-service", reservationPort, 0, "marketplace_reservations")
            val finalStatus =
                when (method) {
                    ListingFaultProxy.Method.RESERVE -> "ACTIVE"
                    ListingFaultProxy.Method.RELEASE -> "CANCELLED"
                    ListingFaultProxy.Method.COMPLETE -> "COMPLETED"
                }
            awaitReservation(id, buyer, finalStatus)
            val listingStatus =
                when (method) {
                    ListingFaultProxy.Method.RESERVE -> "RESERVED"
                    ListingFaultProxy.Method.RELEASE -> "AVAILABLE"
                    ListingFaultProxy.Method.COMPLETE -> "SOLD"
                }
            assertEquals(listingStatus, body(get("/api/listing/" + listingId, seller)).path("status").asString())
            assertEquals(1, body(get("/api/reservations/buyer", buyer)).size())
        } finally {
            fault.release.complete(Unit)
            proxy.clear()
            pool.shutdownNow()
        }
    }

    private fun awaitReservation(
        id: String,
        buyer: Actor,
        expected: String,
    ) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        var last = ""
        while (System.nanoTime() < deadline) {
            val response = get("/api/reservations/" + id, buyer)
            last = response.body()
            if (response.statusCode() == 200 && body(response).path("status").asString() == expected) return
            Thread.sleep(100)
        }
        error("Reservation did not reach " + expected + ": " + last)
    }

    @Test
    fun notificationsFollowBusinessEventsAndStayPrivate() {
        val seller = Actor()
        val buyer = Actor()
        val outsider = Actor()
        val listingId = createListing(seller).path("id").asString()
        val first = createReservation(buyer, listingId).path("id").asString()
        assertEquals("RESERVATION_CREATED", awaitNotifications(first, buyer, 1).single().path("type").asString())
        assertEquals(1, awaitNotifications(first, seller, 1).size)
        assertEquals(204, request("POST", "/api/reservations/" + first + "/cancel", buyer).statusCode())
        val cancelled = awaitNotifications(first, buyer, 2)
        assertEquals(setOf("RESERVATION_CREATED", "RESERVATION_CANCELLED"), cancelled.map { it.path("type").asString() }.toSet())
        assertEquals(setOf(1, 2), cancelled.map { it.path("eventSequence").asInt() }.toSet())
        val second = createReservation(buyer, listingId).path("id").asString()
        assertEquals(204, request("POST", "/api/reservations/" + second + "/confirm-receipt", buyer).statusCode())
        assertEquals(
            setOf("RESERVATION_CREATED", "RESERVATION_COMPLETED"),
            awaitNotifications(second, buyer, 2).map { it.path("type").asString() }.toSet(),
        )
        assertEquals(2, awaitNotifications(second, seller, 2).size)
        assertEquals(401, get("/api/notifications").statusCode())
        val otherId = users.findByKeycloakSubject(buyer.subject)!!.id
        assertEquals(0, body(get("/api/notifications?userId=" + otherId, outsider)).size())
        assertEquals(400, get("/api/notifications?pageSize=0", buyer).statusCode())
        assertEquals(1, body(get("/api/notifications?pageSize=1", buyer)).size())
    }

    @Test
    fun duplicateKafkaEventDoesNotCreateDuplicateNotifications() {
        val seller = Actor()
        val buyer = Actor()
        val listingId = createListing(seller).path("id").asString()
        val id = createReservation(buyer, listingId).path("id").asString()
        awaitNotifications(id, buyer, 1)
        awaitNotifications(id, seller, 1)
        val payload = outboxPayload(id)
        val event = ReservationEvent.parseFrom(payload)
        KafkaProducer<String, ByteArray>(
            mapOf(
                "bootstrap.servers" to kafka.bootstrapServers,
                "key.serializer" to StringSerializer::class.java.name,
                "value.serializer" to ByteArraySerializer::class.java.name,
                "delivery.timeout.ms" to 5000,
                "request.timeout.ms" to 1000,
                "max.block.ms" to 1000,
            ),
        ).use { producer ->
            producer.send(ProducerRecord("reservation-events", id, payload)).get(10, TimeUnit.SECONDS)
            val last = producer.send(ProducerRecord("reservation-events", id, payload)).get(10, TimeUnit.SECONDS)
            Admin
                .create(
                    mapOf(
                        "bootstrap.servers" to kafka.bootstrapServers,
                        "default.api.timeout.ms" to 3000,
                        "request.timeout.ms" to 3000,
                    ),
                ).use { admin ->
                    awaitCondition("notification consumer did not commit duplicates") {
                        val offsets =
                            admin
                                .listConsumerGroupOffsets("marketplace-notifications")
                                .partitionsToOffsetAndMetadata()
                                .get(5, TimeUnit.SECONDS)
                        (offsets[TopicPartition(last.topic(), last.partition())]?.offset() ?: 0L) > last.offset()
                    }
                }
        }
        assertEquals(1, notifications(id, buyer).size)
        assertEquals(1, notifications(id, seller).size)
        assertEquals(
            2L,
            databaseCount(
                "marketplace_notifications",
                "SELECT count(*) FROM notification WHERE event_id = ?",
                UUID.fromString(event.eventId),
            ),
        )
    }

    @Test
    fun businessStateAndOutboxRollBackTogether() {
        awaitCondition("existing outbox did not drain") {
            databaseCount("marketplace_reservations", "SELECT count(*) FROM reservation_outbox WHERE published_at IS NULL") == 0L
        }
        val seller = Actor()
        val buyer = Actor()
        val listingId = createListing(seller).path("id").asString()
        executeSql("marketplace_reservations", "ALTER TABLE reservation_outbox ADD CONSTRAINT test_block_outbox CHECK (false) NOT VALID")
        val id: String
        try {
            val response = request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId), idempotencyKey = UUID.randomUUID())
            assertEquals(503, response.statusCode(), response.body())
            id = reservationForListing(listingId)
            assertEquals("PENDING", body(get("/api/reservations/" + id, buyer)).path("status").asString())
            assertEquals(
                0L,
                databaseCount(
                    "marketplace_reservations",
                    "SELECT count(*) FROM reservation_outbox WHERE reservation_id = ?",
                    UUID.fromString(id),
                ),
            )
        } finally {
            executeSql("marketplace_reservations", "ALTER TABLE reservation_outbox DROP CONSTRAINT test_block_outbox")
        }
        awaitReservation(id, buyer, "ACTIVE")
        assertEquals(1, awaitNotifications(id, buyer, 1).size)
        assertEquals(
            1L,
            databaseCount(
                "marketplace_reservations",
                "SELECT count(*) FROM reservation_outbox WHERE reservation_id = ?",
                UUID.fromString(id),
            ),
        )
    }

    @Test
    @Order(Int.MAX_VALUE - 1)
    fun kafkaOutageAndPublisherRestartKeepTheEvent() {
        val seller = Actor()
        val buyer = Actor()
        val listingId = createListing(seller).path("id").asString()
        val key = UUID.randomUUID()
        val docker = DockerClientFactory.instance().client()
        docker.pauseContainerCmd(kafka.containerId).exec()
        var paused = true
        try {
            val created = request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId), idempotencyKey = key)
            assertEquals(201, created.statusCode(), created.body())
            val id = body(created).path("id").asString()
            awaitCondition("outbox did not start sending during Kafka outage") {
                databaseCount(
                    "marketplace_reservations",
                    "SELECT count(*) FROM reservation_outbox WHERE reservation_id = ? AND published_at IS NULL AND attempt_count > 0",
                    UUID.fromString(id),
                ) == 1L
            }
            assertTrue(notifications(id, buyer).isEmpty())
            reservationProcess.destroyForcibly()
            assertTrue(reservationProcess.waitFor(5, TimeUnit.SECONDS))
            docker.unpauseContainerCmd(kafka.containerId).exec()
            paused = false
            reservationProcess = startProcess("reservation-service", reservationPort, 0, "marketplace_reservations")
            assertEquals(1, awaitNotifications(id, buyer, 1).size)
            assertEquals(1, awaitNotifications(id, seller, 1).size)
            awaitCondition("outbox did not record Kafka acknowledgement") {
                databaseCount(
                    "marketplace_reservations",
                    "SELECT count(*) FROM reservation_outbox WHERE reservation_id = ? AND published_at IS NOT NULL",
                    UUID.fromString(id),
                ) == 1L
            }
            val replay = request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId), idempotencyKey = key)
            assertEquals(id, body(replay).path("id").asString())
            assertEquals(
                1L,
                databaseCount(
                    "marketplace_reservations",
                    "SELECT count(*) FROM reservation_outbox WHERE reservation_id = ?",
                    UUID.fromString(id),
                ),
            )
        } finally {
            if (paused) docker.unpauseContainerCmd(kafka.containerId).exec()
        }
    }

    private fun notifications(
        id: String,
        actor: Actor,
    ): List<JsonNode> {
        val response = get("/api/notifications?pageSize=100", actor)
        assertEquals(200, response.statusCode(), response.body())
        return body(response).filter { it.path("reservationId").asString() == id }
    }

    private fun awaitNotifications(
        id: String,
        actor: Actor,
        count: Int,
    ): List<JsonNode> {
        var result = emptyList<JsonNode>()
        awaitCondition("notifications did not arrive for " + id) {
            result = notifications(id, actor)
            result.size >= count
        }
        return result
    }

    private fun awaitCondition(
        message: String,
        condition: () -> Boolean,
    ) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25)
        while (System.nanoTime() < deadline) {
            if (condition()) return
            Thread.sleep(100)
        }
        error(message)
    }

    private fun databaseCount(
        database: String,
        sql: String,
        vararg parameters: Any,
    ): Long =
        DriverManager.getConnection(databaseUrl(database), postgres.username, postgres.password).use { connection ->
            connection.prepareStatement(sql).use { statement ->
                parameters.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
                statement.executeQuery().use { rows ->
                    check(rows.next())
                    rows.getLong(1)
                }
            }
        }

    private fun executeSql(
        database: String,
        sql: String,
    ) {
        DriverManager.getConnection(databaseUrl(database), postgres.username, postgres.password).use { connection ->
            connection.createStatement().use { it.execute(sql) }
        }
    }

    private fun reservationForListing(listingId: String): String =
        DriverManager.getConnection(databaseUrl("marketplace_reservations"), postgres.username, postgres.password).use { connection ->
            connection.prepareStatement("SELECT id FROM reservation WHERE listing_id = ?").use { statement ->
                statement.setObject(1, UUID.fromString(listingId))
                statement.executeQuery().use { rows ->
                    check(rows.next())
                    rows.getObject(1).toString()
                }
            }
        }

    private fun outboxPayload(reservationId: String): ByteArray =
        DriverManager.getConnection(databaseUrl("marketplace_reservations"), postgres.username, postgres.password).use { connection ->
            connection
                .prepareStatement(
                    "SELECT payload FROM reservation_outbox WHERE reservation_id = ? ORDER BY event_sequence LIMIT 1",
                ).use { statement ->
                    statement.setObject(1, UUID.fromString(reservationId))
                    statement.executeQuery().use { rows ->
                        check(rows.next())
                        rows.getBytes(1)
                    }
                }
        }

    private fun createListing(
        seller: Actor,
        title: String = "Test item",
        price: Int = 25,
    ): JsonNode {
        val response = request("POST", "/api/listing", seller, listingJson(title, price))
        assertEquals(201, response.statusCode(), response.body())
        return body(response)
    }

    private fun createReservation(
        buyer: Actor,
        listingId: String,
    ): JsonNode {
        val response = request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId))
        assertEquals(201, response.statusCode(), response.body())
        return body(response)
    }

    private fun listingJson(
        title: String = "Test item",
        price: Int = 25,
    ) = mapOf("title" to title, "description" to "Test item", "price" to price)

    private fun get(
        path: String,
        actor: Actor? = null,
    ) = request("GET", path, actor)

    private fun request(
        method: String,
        path: String,
        actor: Actor? = null,
        data: Map<String, Any>? = null,
        bearer: String? = actor?.jwt,
        idempotencyKey: UUID? = null,
    ): HttpResponse<String> {
        val builder =
            HttpRequest
                .newBuilder(
                    URI(
                        "http://localhost:" + (
                            when {
                                path.startsWith("/api/reservations") -> reservationPort
                                path.startsWith("/api/notifications") -> notificationPort
                                else -> listingPort
                            }
                        ) + path,
                    ),
                ).timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
        if (bearer != null) builder.header("Authorization", "Bearer $bearer")
        if (idempotencyKey != null) builder.header("Idempotency-Key", idempotencyKey.toString())
        val publisher =
            data?.let { HttpRequest.BodyPublishers.ofString(json.writeValueAsString(it)) }
                ?: HttpRequest.BodyPublishers.noBody()
        return http.send(builder.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun body(response: HttpResponse<String>): JsonNode = json.readTree(response.body())

    private fun hasId(
        items: JsonNode,
        id: String,
    ) = items.any { it.path("id").asString() == id }

    private fun assertForbidden(response: HttpResponse<String>) {
        assertEquals(403, response.statusCode(), response.body())
        assertEquals("FORBIDDEN", body(response).path("error").asString())
    }

    private fun concurrently(action: (Int) -> HttpResponse<String>): List<HttpResponse<String>> {
        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        return try {
            val attempts =
                (0..1).map { index ->
                    pool.submit<HttpResponse<String>> {
                        ready.countDown()
                        check(start.await(10, TimeUnit.SECONDS))
                        action(index)
                    }
                }
            assertTrue(ready.await(10, TimeUnit.SECONDS))
            start.countDown()
            attempts.map { it.get(40, TimeUnit.SECONDS) }
        } finally {
            start.countDown()
            pool.shutdownNow()
        }
    }

    private data class Actor(
        val subject: String = "test-${UUID.randomUUID()}",
    ) {
        val jwt = token(subject)
    }

    private data class Profile(
        val id: UUID,
        val keycloakSubject: String,
    )

    private class UsersProbe {
        fun findByKeycloakSubject(subject: String): Profile? = findAll().firstOrNull { it.keycloakSubject == subject }

        fun findAll(): List<Profile> =
            DriverManager.getConnection(databaseUrl("marketplace_users"), postgres.username, postgres.password).use { connection ->
                connection.createStatement().use { statement ->
                    statement.executeQuery("SELECT id, keycloak_subject FROM app_user").use { rows ->
                        buildList {
                            while (rows.next()) add(Profile(rows.getObject("id", UUID::class.java), rows.getString("keycloak_subject")))
                        }
                    }
                }
            }
    }

    companion object {
        private fun freePort(): Int = ServerSocket(0).use { it.localPort }

        private fun databaseUrl(name: String): String = postgres.jdbcUrl.substringBeforeLast("/") + "/" + name

        private const val API_AUDIENCE = "resale-marketplace-api"
        private val signingKey = RSAKeyGenerator(2048).keyID("integration-test-key").generate()
        private val postgres = PostgreSQLContainer("postgres:17-alpine").apply { start() }
        private val kafka =
            KafkaContainer("apache/kafka:4.1.2")
                .withEnv("KAFKA_HEAP_OPTS", "-Xms128m -Xmx256m")
                .withEnv("KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS", "0")
                .apply { start() }
        private val jwks =
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/certs") { exchange ->
                    val response = JWKSet(signingKey.toPublicJWK()).toString().toByteArray(Charsets.UTF_8)
                    exchange.responseHeaders.set("Content-Type", "application/json")
                    exchange.sendResponseHeaders(200, response.size.toLong())
                    exchange.responseBody.use { it.write(response) }
                }
                start()
            }
        private val issuerUri = "http://127.0.0.1:${jwks.address.port}/realms/test"

        private fun token(
            subject: String?,
            issuer: String = issuerUri,
            audience: String? = API_AUDIENCE,
            expiresAt: Instant = Instant.now().plusSeconds(600),
            notBefore: Instant = Instant.now().minusSeconds(600),
            key: RSAKey = signingKey,
        ): String {
            val claims =
                JWTClaimsSet
                    .Builder()
                    .issuer(issuer)
                    .issueTime(Date.from(Instant.now().minusSeconds(600)))
                    .notBeforeTime(Date.from(notBefore))
                    .expirationTime(Date.from(expiresAt))
            if (subject != null) claims.subject(subject)
            if (audience != null) claims.audience(audience)
            return SignedJWT(
                JWSHeader
                    .Builder(JWSAlgorithm.RS256)
                    .type(JOSEObjectType.JWT)
                    .keyID(key.keyID)
                    .build(),
                claims.build(),
            ).apply { sign(RSASSASigner(key)) }.serialize()
        }
    }
}
