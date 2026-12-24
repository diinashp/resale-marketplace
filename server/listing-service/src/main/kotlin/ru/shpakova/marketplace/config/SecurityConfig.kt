package ru.shpakova.marketplace.config

import jakarta.servlet.DispatcherType
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.security.config.Customizer
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain

@Configuration
class SecurityConfig {
    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain =
        http
            .csrf {
                it.disable()
            }.sessionManagement {
                it.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            }.authorizeHttpRequests {
                it.dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.ASYNC).permitAll()

                it
                    .requestMatchers(
                        "/actuator/health",
                        "/swagger-ui.html",
                        "/swagger-ui/**",
                        "/v3/api-docs",
                        "/v3/api-docs/**",
                    ).permitAll()

                it
                    .requestMatchers(HttpMethod.GET, "/api/listing/seller")
                    .authenticated()

                it
                    .requestMatchers(
                        HttpMethod.GET,
                        "/api/listing",
                        "/api/listing/{listingId}",
                    ).permitAll()

                it.anyRequest().authenticated()
            }.oauth2ResourceServer {
                it.jwt(Customizer.withDefaults())
            }.build()
}
