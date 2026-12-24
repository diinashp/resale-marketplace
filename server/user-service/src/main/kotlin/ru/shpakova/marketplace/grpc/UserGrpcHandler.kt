package ru.shpakova.marketplace.grpc

import io.grpc.Status
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import ru.shpakova.marketplace.contracts.user.v1.GetOrCreateUserRequest
import ru.shpakova.marketplace.contracts.user.v1.UserResponse
import ru.shpakova.marketplace.contracts.user.v1.UserServiceGrpcKt
import ru.shpakova.marketplace.services.UserService

@Component
class UserGrpcHandler(
    private val userService: UserService,
) : UserServiceGrpcKt.UserServiceCoroutineImplBase() {
    private val logger = LoggerFactory.getLogger(UserGrpcHandler::class.java)

    override suspend fun getOrCreateUser(request: GetOrCreateUserRequest): UserResponse {
        if (request.keycloakSubject.isBlank()) {
            throw Status.INVALID_ARGUMENT
                .withDescription("Keycloak subject must not be blank")
                .asRuntimeException()
        }

        val user =
            withContext(Dispatchers.IO) {
                try {
                    userService.getOrCreateByKeycloakSubject(request.keycloakSubject)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: RuntimeException) {
                    logger.error("User lookup failed", error)
                    throw Status.INTERNAL.withDescription("Unable to resolve user").asException()
                }
            }

        return UserResponse
            .newBuilder()
            .setId(user.id.toString())
            .build()
    }
}
