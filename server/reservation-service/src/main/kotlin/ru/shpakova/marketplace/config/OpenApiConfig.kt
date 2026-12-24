package ru.shpakova.marketplace.config

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.security.OAuthFlow
import io.swagger.v3.oas.models.security.OAuthFlows
import io.swagger.v3.oas.models.security.Scopes
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class OpenApiConfig {
    @Bean
    fun marketplaceOpenApi(
        @Value("\${spring.security.oauth2.resourceserver.jwt.issuer-uri}")
        issuerUri: String,
        @Value("\${spring.application.name}") applicationName: String,
    ): OpenAPI {
        val authorizationCodeFlow =
            OAuthFlow()
                .authorizationUrl(
                    "$issuerUri/protocol/openid-connect/auth",
                ).tokenUrl(
                    "$issuerUri/protocol/openid-connect/token",
                ).scopes(
                    Scopes().addString("openid", "Вход в аккаунт"),
                )

        val securityScheme =
            SecurityScheme()
                .type(SecurityScheme.Type.OAUTH2)
                .flows(
                    OAuthFlows().authorizationCode(authorizationCodeFlow),
                )

        return OpenAPI()
            .info(Info().title(applicationName).version("1.0"))
            .components(
                Components().addSecuritySchemes(
                    "keycloak",
                    securityScheme,
                ),
            ).addSecurityItem(
                SecurityRequirement().addList(
                    "keycloak",
                    listOf("openid"),
                ),
            )
    }
}
