package ru.shpakova.marketplace.controllers

import io.swagger.v3.oas.annotations.security.SecurityRequirements
import jakarta.validation.Valid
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
import ru.shpakova.marketplace.domain.listing.ListingFilter
import ru.shpakova.marketplace.dto.listing.CreateListingRequest
import ru.shpakova.marketplace.dto.listing.ListingResponse
import ru.shpakova.marketplace.domain.listing.enums.ListingStatus
import ru.shpakova.marketplace.dto.listing.UpdateListingRequest
import ru.shpakova.marketplace.mappers.toResponse
import ru.shpakova.marketplace.services.ListingService
import ru.shpakova.marketplace.services.UserService
import java.math.BigDecimal
import java.util.UUID

@RestController
@RequestMapping("/api/listing")
class ListingController(
    private val listingService: ListingService,
    private val userService: UserService,
) {

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun createListing(
        @AuthenticationPrincipal jwt: Jwt,
        @Valid @RequestBody createListingRequestDto: CreateListingRequest
    ) : ListingResponse {
        val keycloakSubject = jwt.subject
            ?: throw ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "JWT subject is missing",
            )
        val user = userService.getOrCreateByKeycloakSubject(keycloakSubject)

        val listing = listingService.createListing(
            user.id,
            createListingRequestDto.title,
            createListingRequestDto.description,
            createListingRequestDto.price
        )
       return listing.toResponse()
    }

    @SecurityRequirements
    @GetMapping("/{listingId}")
    fun getListing(@AuthenticationPrincipal jwt: Jwt?, @PathVariable listingId: UUID): ListingResponse {
        val actorUserId = jwt?.let { token ->
            val keycloakSubject = token.subject
                ?: throw ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "JWT subject is missing",
                )

            userService.getOrCreateByKeycloakSubject(keycloakSubject).id
        }

        return listingService.getListing(actorUserId, listingId).toResponse()
    }

    @GetMapping("/seller")
    fun getSellerListingsByStatus(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestParam status: ListingStatus,
    ): List<ListingResponse>{
        val keycloakSubject = jwt.subject
            ?: throw ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "JWT subject is missing",
            )

        val user = userService.getOrCreateByKeycloakSubject(keycloakSubject)

        return listingService.getSellerListingsByStatus(user.id, status).map{it.toResponse()}
    }

    @SecurityRequirements
    @GetMapping
    fun filterAvailableListings(
        @RequestParam sellerId: UUID?,
        @RequestParam minPrice: BigDecimal?,
        @RequestParam maxPrice: BigDecimal?,
        @RequestParam(defaultValue = "20") pageSize: Int,
        @RequestParam(defaultValue = "0") pageNumber: Int
    ): List<ListingResponse> {
        val listingFilter = ListingFilter(sellerId, minPrice, maxPrice)
        return listingService.filterAvailableListings(listingFilter, pageSize, pageNumber).map{it.toResponse()}
    }

    @PatchMapping("/{listingId}")
    fun updateListing(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable listingId: UUID,
        @RequestBody updateListingRequest: UpdateListingRequest
    ): ListingResponse {
        val keycloakSubject = jwt.subject
            ?: throw ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "JWT subject is missing",
            )
        val user = userService.getOrCreateByKeycloakSubject(keycloakSubject)

        val listing = listingService.updateListing(
            user.id,
            listingId,
            updateListingRequest.title,
            updateListingRequest.description,
            updateListingRequest.price
        )
        return listing.toResponse()
    }

    @DeleteMapping("/{listingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteListing(@AuthenticationPrincipal jwt: Jwt, @PathVariable listingId: UUID) {
        val keycloakSubject = jwt.subject
            ?: throw ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "JWT subject is missing",
            )
        val user = userService.getOrCreateByKeycloakSubject(keycloakSubject)

        listingService.deleteListing(user.id, listingId)
    }

    @PostMapping("/{listingId}/restore")
    fun restoreListing(@AuthenticationPrincipal jwt: Jwt, @PathVariable listingId: UUID) : ListingResponse {
        val keycloakSubject = jwt.subject
            ?: throw ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "JWT subject is missing",
            )
        val user = userService.getOrCreateByKeycloakSubject(keycloakSubject)

        val listing = listingService.restoreListing(user.id, listingId)
        return listing.toResponse()
    }
}