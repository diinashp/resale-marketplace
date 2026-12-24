package ru.shpakova.marketplace.model

import kotlinx.serialization.Serializable

@Serializable
data class Reservation(
    val id: String,
    val listingId: String,
    val status: String,
    val createdAt: String,
    val updatedAt: String,
    val failureCode: String? = null,
)

fun eventTime(timestamp: String): String {
    val date = timestamp.take(10).split('-').reversed().joinToString(".")
    val time = timestamp.substringAfter('T').take(5)
    return "$date · $time UTC"
}
