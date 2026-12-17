package ru.shpakova.marketplace.clients

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class ListingClientConfiguration {
    @Bean(destroyMethod = "close")
    fun listingGrpcClient(
        @Value("\${services.listing.host}") host: String,
        @Value("\${services.listing.port}") port: Int,
        @Value("\${grpc.client.timeout-ms:3000}") timeoutMillis: Long,
        @Value("\${grpc.client.max-attempts:3}") attempts: Int,
    ): ListingGrpcClient = ListingGrpcClient(host, port, GrpcRetryPolicy(timeoutMillis, attempts))
}
