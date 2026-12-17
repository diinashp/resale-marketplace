package ru.shpakova.marketplace.notifications

import io.swagger.v3.oas.annotations.Operation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import ru.shpakova.marketplace.clients.UserGrpcClient

@RestController
@RequestMapping("/api/notifications")
class NotificationController(
    private val users: UserGrpcClient,
    private val store: NotificationStore,
) {
    @Operation(
        summary = "Уведомления текущего пользователя",
        description = "Новые уведомления приходят асинхронно. Сначала возвращаются более новые события.",
    )
    @GetMapping
    suspend fun list(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestParam(defaultValue = "20") pageSize: Int,
        @RequestParam(defaultValue = "0") pageNumber: Int,
    ): List<NotificationResponse> {
        val subject = jwt.subject ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "JWT subject is missing")
        val userId = users.getOrCreateUser(subject)
        return withContext(Dispatchers.IO) { store.list(userId, pageSize, pageNumber) }
    }
}
