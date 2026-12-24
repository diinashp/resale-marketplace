package ru.shpakova.marketplace.controllers

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import ru.shpakova.marketplace.clients.UserGrpcClient
import ru.shpakova.marketplace.domain.reservation.enums.ReservationStatus
import ru.shpakova.marketplace.dto.reservation.CreateReservationRequest
import ru.shpakova.marketplace.dto.reservation.ReservationResponse
import ru.shpakova.marketplace.mappers.toResponse
import ru.shpakova.marketplace.services.ReservationOperation
import ru.shpakova.marketplace.services.ReservationService
import java.net.URI
import java.util.UUID

@RestController
@RequestMapping("/api/reservations")
class ReservationController(
    private val reservationService: ReservationService,
    private val userService: UserGrpcClient,
) {
    @Operation(
        summary = "Создать бронирование",
        description = "Idempotency-Key — UUID для безопасного повтора. При ответе 202 проверяйте результат по URL из Location.",
    )
    @ApiResponses(
        ApiResponse(
            responseCode = "201",
            description = "Результат создания или повторного запроса",
            content = [Content(schema = Schema(implementation = ReservationResponse::class))],
        ),
        ApiResponse(
            responseCode = "202",
            description = "Операция сохранена и выполняется",
            content = [Content(schema = Schema(implementation = ReservationResponse::class))],
        ),
    )
    @PostMapping
    suspend fun placeReservation(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestBody createReservationRequestDto: CreateReservationRequest,
        @RequestHeader(name = "Idempotency-Key", required = false) idempotencyKey: UUID?,
    ): ResponseEntity<ReservationResponse> {
        val keycloakSubject =
            jwt.subject
                ?: throw ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "JWT subject is missing",
                )
        val user = userService.getOrCreateUser(keycloakSubject)

        val reservation =
            reservationService.placeReservation(
                user,
                createReservationRequestDto.listingId,
                idempotencyKey,
            )
        val status = if (ReservationOperation.forStatus(reservation.status) == null) HttpStatus.CREATED else HttpStatus.ACCEPTED
        return ResponseEntity
            .status(status)
            .location(URI.create("/api/reservations/" + reservation.id))
            .body(reservation.toResponse())
    }

    @Operation(
        summary = "Отменить бронирование",
        description = "При ответе 202 проверяйте состояние через GET /api/reservations/{reservationId}.",
    )
    @ApiResponses(
        ApiResponse(responseCode = "204", description = "Операция завершена", content = [Content()]),
        ApiResponse(
            responseCode = "202",
            description = "Операция сохранена и выполняется",
            content = [Content(schema = Schema(implementation = ReservationResponse::class))],
        ),
    )
    @PostMapping("/{reservationId}/cancel")
    suspend fun cancelReservation(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable reservationId: UUID,
    ): ResponseEntity<ReservationResponse> {
        val keycloakSubject =
            jwt.subject
                ?: throw ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "JWT subject is missing",
                )
        val user = userService.getOrCreateUser(keycloakSubject)

        val reservation = reservationService.cancelReservation(user, reservationId)
        return if (reservation.status == ReservationStatus.CANCELLED) {
            ResponseEntity.noContent().build()
        } else {
            ResponseEntity.accepted().body(reservation.toResponse())
        }
    }

    @Operation(
        summary = "Подтвердить получение товара",
        description = "При ответе 202 проверяйте состояние через GET /api/reservations/{reservationId}.",
    )
    @ApiResponses(
        ApiResponse(responseCode = "204", description = "Операция завершена", content = [Content()]),
        ApiResponse(
            responseCode = "202",
            description = "Операция сохранена и выполняется",
            content = [Content(schema = Schema(implementation = ReservationResponse::class))],
        ),
    )
    @PostMapping("/{reservationId}/confirm-receipt")
    suspend fun confirmReceipt(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable reservationId: UUID,
    ): ResponseEntity<ReservationResponse> {
        val keycloakSubject =
            jwt.subject
                ?: throw ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "JWT subject is missing",
                )
        val user = userService.getOrCreateUser(keycloakSubject)

        val reservation = reservationService.confirmReceipt(user, reservationId)
        return if (reservation.status == ReservationStatus.COMPLETED) {
            ResponseEntity.noContent().build()
        } else {
            ResponseEntity.accepted().body(reservation.toResponse())
        }
    }

    @GetMapping("/{reservationId}")
    suspend fun getReservation(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable reservationId: UUID,
    ): ReservationResponse {
        val keycloakSubject =
            jwt.subject
                ?: throw ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "JWT subject is missing",
                )

        val user = userService.getOrCreateUser(keycloakSubject)

        val reservation = reservationService.getReservation(user, reservationId)
        return reservation.toResponse()
    }

    @GetMapping("/buyer")
    suspend fun getBuyerReservations(
        @AuthenticationPrincipal jwt: Jwt,
    ): List<ReservationResponse> {
        val keycloakSubject =
            jwt.subject
                ?: throw ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "JWT subject is missing",
                )

        val user = userService.getOrCreateUser(keycloakSubject)

        return reservationService.getBuyerReservations(user).map { it.toResponse() }
    }

    @GetMapping("/seller")
    suspend fun getSellerReservations(
        @AuthenticationPrincipal jwt: Jwt,
    ): List<ReservationResponse> {
        val keycloakSubject =
            jwt.subject
                ?: throw ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "JWT subject is missing",
                )

        val user = userService.getOrCreateUser(keycloakSubject)
        return reservationService.getSellerReservations(user).map { it.toResponse() }
    }
}
