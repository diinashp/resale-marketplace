package ru.shpakova.marketplace.api

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.http.formUrlEncode
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import ru.shpakova.marketplace.model.CatalogFilter
import ru.shpakova.marketplace.model.Listing
import ru.shpakova.marketplace.model.Notification
import ru.shpakova.marketplace.model.Reservation

const val PAGE_SIZE = 20

private fun String.toApiPrice() = trim().replace(',', '.')

class ApiException(val status: Int, message: String) : Exception(message)

class Api(host: String) {
    var token: String? = null
    val client = HttpClient {
        install(HttpTimeout) { requestTimeoutMillis = 10_000 }
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }

    private val listings = "http://$host:8080/api/listing"
    private val bookings = "http://$host:8082/api/reservations"
    private val alerts = "http://$host:8083/api/notifications"

    suspend fun catalog(number: Int, filter: CatalogFilter): List<Listing> {
        val query = Parameters.build {
            append("pageNumber", number.toString())
            append("pageSize", PAGE_SIZE.toString())
            if (filter.minPrice.isNotBlank()) append("minPrice", filter.minPrice.toApiPrice())
            if (filter.maxPrice.isNotBlank()) append("maxPrice", filter.maxPrice.toApiPrice())
            if (!filter.sellerId.isNullOrBlank()) append("sellerId", filter.sellerId.trim())
        }
        return request("$listings?${query.formUrlEncode()}").body()
    }

    suspend fun notifications(page: Int = 0): List<Notification> =
        request("$alerts?pageNumber=$page&pageSize=$PAGE_SIZE").body()

    suspend fun listing(id: String): Listing = request("$listings/$id").body()

    suspend fun myListings(status: String): List<Listing> =
        request("$listings/seller?status=$status").body()

    suspend fun saveListing(id: String?, title: String, description: String, price: String): Listing {
        val fields = mapOf("title" to title, "description" to description, "price" to price.toApiPrice())
        if (id == null) return request(listings, HttpMethod.Post, fields).body()
        return request("$listings/$id", HttpMethod.Patch, fields).body()
    }

    suspend fun deleteListing(id: String) {
        request("$listings/$id", HttpMethod.Delete)
    }

    suspend fun restoreListing(id: String): Listing =
        request("$listings/$id/restore", HttpMethod.Post).body()

    suspend fun reservations(asSeller: Boolean): List<Reservation> {
        val role = if (asSeller) "seller" else "buyer"
        return request("$bookings/$role").body()
    }

    suspend fun reservation(id: String): Reservation = request("$bookings/$id").body()

    suspend fun reserve(listingId: String, key: String): Reservation {
        val response = request(bookings, HttpMethod.Post, mapOf("listingId" to listingId), key)
        return awaitResult(response, "ACTIVE")
    }

    suspend fun cancel(id: String) {
        val response = request("$bookings/$id/cancel", HttpMethod.Post)
        if (response.status != HttpStatusCode.NoContent) awaitResult(response, "CANCELLED")
    }

    suspend fun confirm(id: String) {
        val response = request("$bookings/$id/confirm-receipt", HttpMethod.Post)
        if (response.status != HttpStatusCode.NoContent) awaitResult(response, "COMPLETED")
    }

    private suspend fun awaitResult(response: HttpResponse, expected: String): Reservation {
        var result = response.body<Reservation>()
        var attempts = 0
        while (result.status in listOf("PENDING", "CANCELLING", "COMPLETING")) {
            if (attempts == 5) throw ApiException(202, "Запрос ещё выполняется. Проверьте статус в разделе «Брони».")
            delay(1_000)
            result = reservation(result.id)
            attempts++
        }
        if (result.status != expected) {
            val message = when (result.failureCode) {
                "NOT_FOUND" -> "Товар не найден. Обновите каталог."
                "FAILED_PRECONDITION", "ALREADY_EXISTS" -> "Товар уже недоступен. Обновите каталог."
                else -> "Статус брони изменился. Обновите список броней."
            }
            throw ApiException(409, message)
        }
        return result
    }

    private suspend fun request(
        url: String,
        method: HttpMethod = HttpMethod.Get,
        fields: Map<String, String>? = null,
        key: String? = null,
    ): HttpResponse {
        val response = try {
            client.request(url) {
                this.method = method
                token?.let { bearerAuth(it) }
                if (key != null) header("Idempotency-Key", key)
                if (fields != null) {
                    contentType(ContentType.Application.Json)
                    setBody(fields)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpRequestTimeoutException) {
            throw ApiException(0, "Сервер не ответил вовремя. Обновите данные.")
        } catch (e: Exception) {
            throw ApiException(0, "Нет связи с сервером. Проверьте подключение и обновите данные.")
        }
        if (response.status.isSuccess()) return response

        val message = when (response.status.value) {
            400 -> "Проверьте введённые данные."
            401 -> "Войдите в аккаунт ещё раз."
            403 -> when {
                url == bookings -> "Нельзя бронировать свои товары."
                method == HttpMethod.Get && url.startsWith("$listings/") ->
                    "Товар уже забронирован. Проверьте «Брони» или вернитесь в каталог."
                else -> "Это действие недоступно."
            }
            404 -> "Запись не найдена. Обновите список."
            409 -> "Данные изменились. Обновите список."
            else -> "Сервис временно недоступен. Обновите данные позже."
        }
        throw ApiException(response.status.value, message)
    }
}
