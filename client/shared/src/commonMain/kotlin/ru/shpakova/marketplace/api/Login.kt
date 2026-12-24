package ru.shpakova.marketplace.api

import io.ktor.client.call.body
import io.ktor.client.request.forms.submitForm
import io.ktor.http.Parameters
import io.ktor.http.formUrlEncode
import io.ktor.http.isSuccess
import io.ktor.http.parseQueryString
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.encodeUtf8
import ru.shpakova.marketplace.SERVER_HOST
import kotlin.uuid.Uuid

private const val clientId = "resale-marketplace-mobile"
private const val redirect = "ru.shpakova.marketplace:/callback"
private const val endpoint = "http://$SERVER_HOST:8081/realms/resale-marketplace/protocol/openid-connect"

@Serializable
private data class Tokens(@SerialName("access_token") val accessToken: String)

class Login {
    private val state = Uuid.random().toString()
    private val verifier = Uuid.random().toString() + Uuid.random()

    fun url(): String {
        val challenge = verifier.encodeUtf8().sha256().base64Url().trimEnd('=')
        val query = listOf(
            "client_id" to clientId,
            "redirect_uri" to redirect,
            "scope" to "openid",
            "response_type" to "code",
            "prompt" to "login",
            "state" to state,
            "code_challenge" to challenge,
            "code_challenge_method" to "S256",
        )
        return "$endpoint/auth?${query.formUrlEncode()}"
    }

    suspend fun finish(api: Api, callback: String): String {
        val params = parseQueryString(callback.substringAfter('?', ""))
        val code = params["code"]
        if (callback.substringBefore('?') != redirect || params["state"] != state || code == null) {
            throw ApiException(401, "Вход прерван. Попробуйте ещё раз.")
        }
        val response = api.client.submitForm("$endpoint/token", Parameters.build {
            append("client_id", clientId)
            append("redirect_uri", redirect)
            append("grant_type", "authorization_code")
            append("code", code)
            append("code_verifier", verifier)
        })
        if (!response.status.isSuccess()) throw ApiException(401, "Срок входа истёк. Войдите ещё раз.")
        val token = response.body<Tokens>().accessToken
        // Идентификатор нужен только для черновика. Права проверяет сервер.
        val payload = token.substringAfter('.').substringBefore('.').decodeBase64()?.utf8()
        val userId = Json.parseToJsonElement(checkNotNull(payload)).jsonObject.getValue("sub").jsonPrimitive.content
        api.token = token
        return userId
    }
}
