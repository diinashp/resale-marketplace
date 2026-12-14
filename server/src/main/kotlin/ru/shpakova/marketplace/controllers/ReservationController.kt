package ru.shpakova.marketplace.controllers

import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import ru.shpakova.marketplace.dto.reservation.CreateReservationRequest
import ru.shpakova.marketplace.dto.reservation.ReservationResponse
import ru.shpakova.marketplace.mappers.toResponse
import ru.shpakova.marketplace.services.ReservationService
import ru.shpakova.marketplace.services.UserService
import java.util.UUID

@RestController
@RequestMapping("/api/reservations")
class ReservationController(
    private val reservationService: ReservationService,
    private val userService: UserService,
) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun placeReservation(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestBody createReservationRequestDto: CreateReservationRequest
    ): ReservationResponse {
        val keycloakSubject = jwt.subject
            ?: throw ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "JWT subject is missing",
            )
        val user = userService.getOrCreateByKeycloakSubject(keycloakSubject)

        val reservation = reservationService.placeReservation(
            user.id,
            createReservationRequestDto.listingId)
        return reservation.toResponse()
    }

    @PostMapping("/{reservationId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun cancelReservation(@AuthenticationPrincipal jwt: Jwt, @PathVariable reservationId: UUID) {
        val keycloakSubject = jwt.subject
            ?: throw ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "JWT subject is missing",
            )
        val user = userService.getOrCreateByKeycloakSubject(keycloakSubject)

        reservationService.cancelReservation(user.id, reservationId)
    }

    @PostMapping("/{reservationId}/confirm-receipt")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun confirmReceipt(@AuthenticationPrincipal jwt: Jwt, @PathVariable reservationId: UUID) {

        val keycloakSubject = jwt.subject
            ?: throw ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "JWT subject is missing",
            )
        val user = userService.getOrCreateByKeycloakSubject(keycloakSubject)

        reservationService.confirmReceipt(user.id, reservationId)
    }

    @GetMapping("/{reservationId}")
    fun getReservation(@AuthenticationPrincipal jwt: Jwt, @PathVariable reservationId: UUID): ReservationResponse {
        val keycloakSubject = jwt.subject
            ?: throw ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "JWT subject is missing",
            )

        val user = userService.getOrCreateByKeycloakSubject(keycloakSubject)

        val reservation = reservationService.getReservation(user.id, reservationId)
        return reservation.toResponse()
    }

    @GetMapping("/buyer")
    fun getBuyerReservations(@AuthenticationPrincipal jwt: Jwt): List<ReservationResponse> {
        val keycloakSubject = jwt.subject
            ?: throw ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "JWT subject is missing",
            )

        val user = userService.getOrCreateByKeycloakSubject(keycloakSubject)

        return reservationService.getBuyerReservations(user.id).map { it.toResponse() }
    }

    @GetMapping("/seller")
    fun getSellerReservations(@AuthenticationPrincipal jwt: Jwt): List<ReservationResponse> {
        val keycloakSubject = jwt.subject
            ?: throw ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "JWT subject is missing",
            )

        val user = userService.getOrCreateByKeycloakSubject(keycloakSubject)
        return reservationService.getSellerReservations(user.id).map { it.toResponse() }
    }
}