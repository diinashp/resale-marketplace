package ru.shpakova.marketplace.notifications

import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import org.springframework.dao.DataAccessException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class NotificationExceptionHandler {
    @ExceptionHandler(IllegalArgumentException::class)
    fun invalidRequest(error: IllegalArgumentException): ResponseEntity<Map<String, Any>> =
        response(HttpStatus.BAD_REQUEST, error.message ?: "Invalid request")

    @ExceptionHandler(DataAccessException::class)
    fun storageUnavailable(): ResponseEntity<Map<String, Any>> =
        response(HttpStatus.SERVICE_UNAVAILABLE, "Storage is temporarily unavailable")

    @ExceptionHandler(StatusException::class, StatusRuntimeException::class)
    fun remoteFailure(error: Exception): ResponseEntity<Map<String, Any>> {
        val status = Status.fromThrowable(error)
        val http =
            when (status.code) {
                Status.Code.INVALID_ARGUMENT -> HttpStatus.BAD_REQUEST
                Status.Code.UNAUTHENTICATED -> HttpStatus.UNAUTHORIZED
                Status.Code.PERMISSION_DENIED -> HttpStatus.FORBIDDEN
                Status.Code.UNAVAILABLE, Status.Code.RESOURCE_EXHAUSTED -> HttpStatus.SERVICE_UNAVAILABLE
                Status.Code.DEADLINE_EXCEEDED -> HttpStatus.GATEWAY_TIMEOUT
                else -> HttpStatus.INTERNAL_SERVER_ERROR
            }
        return response(http, if (http.is5xxServerError) "Unable to complete request" else status.description ?: http.reasonPhrase)
    }

    private fun response(
        status: HttpStatus,
        message: String,
    ): ResponseEntity<Map<String, Any>> =
        ResponseEntity.status(status).body(mapOf("status" to status.value(), "error" to status.name, "message" to message))
}
