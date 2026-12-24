package ru.shpakova.marketplace.clients

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class UserClientConfiguration {
    @Bean(destroyMethod = "close")
    fun userGrpcClient(
        @Value("\${services.user.host}") host: String,
        @Value("\${services.user.port}") port: Int,
        @Value("\${grpc.client.timeout-ms:3000}") timeoutMillis: Long,
        @Value("\${grpc.client.max-attempts:3}") attempts: Int,
    ): UserGrpcClient = UserGrpcClient(host, port, GrpcRetryPolicy(timeoutMillis, attempts))
}
