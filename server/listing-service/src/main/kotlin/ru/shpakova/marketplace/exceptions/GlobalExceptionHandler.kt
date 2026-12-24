package ru.shpakova.marketplace.exceptions

import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import org.springframework.dao.DataAccessException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.AccessDeniedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class GlobalExceptionHandler {
    @ExceptionHandler(value = [ListingNotFoundException::class])
    @ResponseStatus(HttpStatus.NOT_FOUND)
    fun handleNotFound(exception: RuntimeException): Map<String, Any> =
        mapOf(
            "status" to 404,
            "error" to "NOT_FOUND",
            "message" to (exception.message ?: "Resource not found"),
        )

    @ExceptionHandler(IllegalArgumentException::class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    fun handleInvalidArgument(exception: IllegalArgumentException): Map<String, Any> =
        mapOf(
            "status" to 400,
            "error" to "BAD_REQUEST",
            "message" to (exception.message ?: "Invalid request"),
        )

    @ExceptionHandler(IllegalStateException::class)
    @ResponseStatus(HttpStatus.CONFLICT)
    fun handleInvalidState(exception: IllegalStateException): Map<String, Any> =
        mapOf(
            "status" to 409,
            "error" to "CONFLICT",
            "message" to (exception.message ?: "Operation conflicts with the current state"),
        )

    @ExceptionHandler(MethodArgumentNotValidException::class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    fun handleValidation(exception: MethodArgumentNotValidException): Map<String, Any> {
        val message =
            exception.bindingResult.fieldErrors
                .joinToString("; ") { fieldError -> "${fieldError.field}: ${fieldError.defaultMessage ?: "Invalid value"}" }
                .ifBlank { "Request validation failed" }

        return mapOf(
            "status" to 400,
            "error" to "BAD_REQUEST",
            "message" to message,
        )
    }

    @ExceptionHandler(InvalidStateTransitionException::class)
    @ResponseStatus(HttpStatus.CONFLICT)
    fun handleInvalidStateTransition(exception: InvalidStateTransitionException): Map<String, Any> =
        mapOf(
            "status" to 409,
            "error" to "CONFLICT",
            "message" to (exception.message ?: "Invalid state transition"),
        )

    @ExceptionHandler(AccessDeniedException::class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    fun handleAccessDenied(exception: AccessDeniedException): Map<String, Any> =
        mapOf(
            "status" to 403,
            "error" to "FORBIDDEN",
            "message" to (exception.message ?: "Access denied"),
        )

    @ExceptionHandler(StatusException::class, StatusRuntimeException::class)
    fun handleGrpc(exception: Exception): ResponseEntity<Map<String, Any>> {
        val status = Status.fromThrowable(exception)
        val http =
            when (status.code) {
                Status.Code.INVALID_ARGUMENT -> HttpStatus.BAD_REQUEST
                Status.Code.NOT_FOUND -> HttpStatus.NOT_FOUND
                Status.Code.PERMISSION_DENIED -> HttpStatus.FORBIDDEN
                Status.Code.UNAUTHENTICATED -> HttpStatus.UNAUTHORIZED
                Status.Code.FAILED_PRECONDITION, Status.Code.ALREADY_EXISTS, Status.Code.ABORTED -> HttpStatus.CONFLICT
                Status.Code.UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE
                Status.Code.DEADLINE_EXCEEDED -> HttpStatus.GATEWAY_TIMEOUT
                else -> HttpStatus.INTERNAL_SERVER_ERROR
            }
        val message = if (http.is5xxServerError) "Unable to complete request" else status.description ?: http.reasonPhrase
        return ResponseEntity.status(http).body(
            mapOf("status" to http.value(), "error" to http.name, "message" to message),
        )
    }

    @ExceptionHandler(DataAccessException::class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    fun handleStorageFailure(): Map<String, Any> =
        mapOf("status" to 503, "error" to "SERVICE_UNAVAILABLE", "message" to "Storage is temporarily unavailable")
}
