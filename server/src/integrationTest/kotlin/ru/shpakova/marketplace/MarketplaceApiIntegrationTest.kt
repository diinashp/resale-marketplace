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
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.postgresql.PostgreSQLContainer
import ru.shpakova.marketplace.repositories.jpa.UserJpaRepository
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MarketplaceApiIntegrationTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var users: UserJpaRepository

    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
    private val json = JsonMapper.builder().build()

    @AfterAll
    fun stopInfrastructure() {
        jwks.stop(0)
        postgres.stop()
    }

    @Test
    fun createListingUsesJwtSubjectAndReusesLocalProfile() {
        // OIDC subjects are strings and need not be UUIDs.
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
        val response = request("POST", "/api/listing", Actor(), mapOf(
            "title" to " ", "description" to "x", "price" to -1,
        ))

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
        // Query parameters cannot impersonate the owner supplied by JWT.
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
        val endpoints = listOf(
            "POST" to "/api/listing", "PATCH" to "/api/listing/$id", "DELETE" to "/api/listing/$id",
            "POST" to "/api/listing/$id/restore", "GET" to "/api/listing/seller?status=AVAILABLE",
            "POST" to "/api/reservations", "GET" to "/api/reservations/$id",
            "GET" to "/api/reservations/buyer", "GET" to "/api/reservations/seller",
            "POST" to "/api/reservations/$id/cancel", "POST" to "/api/reservations/$id/confirm-receipt",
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
        val invalidTokens = mapOf(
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
        val responses = concurrently { index ->
            request("POST", "/api/reservations", buyers[index], mapOf("listingId" to listingId))
        }

        assertEquals(listOf(201, 409), responses.map { it.statusCode() }.sorted())
        assertEquals(1, body(get("/api/reservations/seller", seller)).size())
    }

    @Test
    fun simultaneousFirstRequestsReuseOneLocalProfile() {
        val seller = Actor()
        val responses = concurrently { index ->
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

    private fun createListing(seller: Actor, title: String = "Test item", price: Int = 25): JsonNode {
        val response = request("POST", "/api/listing", seller, listingJson(title, price))
        assertEquals(201, response.statusCode(), response.body())
        return body(response)
    }

    private fun createReservation(buyer: Actor, listingId: String): JsonNode {
        val response = request("POST", "/api/reservations", buyer, mapOf("listingId" to listingId))
        assertEquals(201, response.statusCode(), response.body())
        return body(response)
    }

    private fun listingJson(title: String = "Test item", price: Int = 25) =
        mapOf("title" to title, "description" to "Test item", "price" to price)

    private fun get(path: String, actor: Actor? = null) = request("GET", path, actor)

    private fun request(
        method: String,
        path: String,
        actor: Actor? = null,
        data: Map<String, Any>? = null,
        bearer: String? = actor?.jwt,
    ): HttpResponse<String> {
        val builder = HttpRequest.newBuilder(URI("http://localhost:$port$path"))
            .timeout(Duration.ofSeconds(30))
            .header("Content-Type", "application/json")
        if (bearer != null) builder.header("Authorization", "Bearer $bearer")
        val publisher = data?.let { HttpRequest.BodyPublishers.ofString(json.writeValueAsString(it)) }
            ?: HttpRequest.BodyPublishers.noBody()
        return http.send(builder.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun body(response: HttpResponse<String>): JsonNode = json.readTree(response.body())
    private fun hasId(items: JsonNode, id: String) = items.any { it.path("id").asString() == id }

    private fun assertForbidden(response: HttpResponse<String>) {
        assertEquals(403, response.statusCode(), response.body())
        assertEquals("FORBIDDEN", body(response).path("error").asString())
    }

    private fun concurrently(action: (Int) -> HttpResponse<String>): List<HttpResponse<String>> {
        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        return try {
            val attempts = (0..1).map { index ->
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

    private data class Actor(val subject: String = "test-${UUID.randomUUID()}") {
        val jwt = token(subject)
    }

    companion object {
        private const val API_AUDIENCE = "resale-marketplace-api"
        private val signingKey = RSAKeyGenerator(2048).keyID("integration-test-key").generate()
        private val postgres = PostgreSQLContainer("postgres:17-alpine").apply { start() }
        private val jwks = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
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
            val claims = JWTClaimsSet.Builder()
                .issuer(issuer)
                .issueTime(Date.from(Instant.now().minusSeconds(600)))
                .notBeforeTime(Date.from(notBefore))
                .expirationTime(Date.from(expiresAt))
            if (subject != null) claims.subject(subject)
            if (audience != null) claims.audience(audience)
            return SignedJWT(
                JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).keyID(key.keyID).build(),
                claims.build(),
            ).apply { sign(RSASSASigner(key)) }.serialize()
        }

        @JvmStatic
        @DynamicPropertySource
        fun databaseAndJwtProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", postgres::getJdbcUrl)
            registry.add("spring.datasource.username", postgres::getUsername)
            registry.add("spring.datasource.password", postgres::getPassword)
            registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri") { issuerUri }
            registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri") { "http://127.0.0.1:${jwks.address.port}/certs" }
            // audiences remains configured by application.properties: exercise Boot's actual validator.
        }
    }
}
