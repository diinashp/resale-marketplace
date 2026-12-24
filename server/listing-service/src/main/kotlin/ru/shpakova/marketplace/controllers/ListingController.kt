package ru.shpakova.marketplace.controllers

import io.swagger.v3.oas.annotations.security.SecurityRequirements
import jakarta.validation.Valid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import ru.shpakova.marketplace.clients.UserGrpcClient
import ru.shpakova.marketplace.domain.listing.ListingFilter
import ru.shpakova.marketplace.domain.listing.enums.ListingStatus
import ru.shpakova.marketplace.dto.listing.CreateListingRequest
import ru.shpakova.marketplace.dto.listing.ListingResponse
import ru.shpakova.marketplace.dto.listing.UpdateListingRequest
import ru.shpakova.marketplace.mappers.toResponse
import ru.shpakova.marketplace.services.ListingService
import java.math.BigDecimal
import java.util.UUID

@RestController
@RequestMapping("/api/listing")
class ListingController(
    private val listingService: ListingService,
    private val userService: UserGrpcClient,
) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createListing(
        @AuthenticationPrincipal jwt: Jwt,
        @Valid @RequestBody createListingRequestDto: CreateListingRequest,
    ): ListingResponse =
        withContext(Dispatchers.IO) {
            val keycloakSubject =
                jwt.subject
                    ?: throw ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "JWT subject is missing",
                    )
            val user = userService.getOrCreateUser(keycloakSubject)

            val listing =
                listingService.createListing(
                    user,
                    createListingRequestDto.title,
                    createListingRequestDto.description,
                    createListingRequestDto.price,
                )
            return@withContext listing.toResponse()
        }

    @SecurityRequirements
    @GetMapping("/{listingId}")
    suspend fun getListing(
        @AuthenticationPrincipal jwt: Jwt?,
        @PathVariable listingId: UUID,
    ): ListingResponse =
        withContext(Dispatchers.IO) {
            val actorUserId =
                jwt?.let { token ->
                    val keycloakSubject =
                        token.subject
                            ?: throw ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "JWT subject is missing",
                            )

                    userService.getOrCreateUser(keycloakSubject)
                }

            return@withContext listingService.getListing(actorUserId, listingId).toResponse()
        }

    @GetMapping("/seller")
    suspend fun getSellerListingsByStatus(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestParam status: ListingStatus,
    ): List<ListingResponse> =
        withContext(Dispatchers.IO) {
            val keycloakSubject =
                jwt.subject
                    ?: throw ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "JWT subject is missing",
                    )

            val user = userService.getOrCreateUser(keycloakSubject)

            return@withContext listingService.getSellerListingsByStatus(user, status).map { it.toResponse() }
        }

    @SecurityRequirements
    @GetMapping
    suspend fun filterAvailableListings(
        @RequestParam sellerId: UUID?,
        @RequestParam minPrice: BigDecimal?,
        @RequestParam maxPrice: BigDecimal?,
        @RequestParam(defaultValue = "20") pageSize: Int,
        @RequestParam(defaultValue = "0") pageNumber: Int,
    ): List<ListingResponse> =
        withContext(Dispatchers.IO) {
            val listingFilter = ListingFilter(sellerId, minPrice, maxPrice)
            return@withContext listingService.filterAvailableListings(listingFilter, pageSize, pageNumber).map { it.toResponse() }
        }

    @PatchMapping("/{listingId}")
    suspend fun updateListing(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable listingId: UUID,
        @RequestBody updateListingRequest: UpdateListingRequest,
    ): ListingResponse =
        withContext(Dispatchers.IO) {
            val keycloakSubject =
                jwt.subject
                    ?: throw ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "JWT subject is missing",
                    )
            val user = userService.getOrCreateUser(keycloakSubject)

            val listing =
                listingService.updateListing(
                    user,
                    listingId,
                    updateListingRequest.title,
                    updateListingRequest.description,
                    updateListingRequest.price,
                )
            return@withContext listing.toResponse()
        }

    @DeleteMapping("/{listingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun deleteListing(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable listingId: UUID,
    ) = withContext(Dispatchers.IO) {
        val keycloakSubject =
            jwt.subject
                ?: throw ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "JWT subject is missing",
                )
        val user = userService.getOrCreateUser(keycloakSubject)

        listingService.deleteListing(user, listingId)
    }

    @PostMapping("/{listingId}/restore")
    suspend fun restoreListing(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable listingId: UUID,
    ): ListingResponse =
        withContext(Dispatchers.IO) {
            val keycloakSubject =
                jwt.subject
                    ?: throw ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "JWT subject is missing",
                    )
            val user = userService.getOrCreateUser(keycloakSubject)

            val listing = listingService.restoreListing(user, listingId)
            return@withContext listing.toResponse()
        }
}
