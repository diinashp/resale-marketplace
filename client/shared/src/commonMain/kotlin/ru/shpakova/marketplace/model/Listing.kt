package ru.shpakova.marketplace.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class Listing(
    val id: String,
    val sellerId: String,
    val title: String,
    val description: String,
    @SerialName("price") private val amount: JsonPrimitive,
    val status: String,
) {
    val price: String get() = amount.content
}

data class CatalogFilter(
    val minPrice: String = "",
    val maxPrice: String = "",
    val sellerId: String? = null,
)

private val pricePattern = Regex("[0-9]{1,17}([.,][0-9]{1,2})?")

fun isValidPrice(value: String): Boolean = pricePattern.matches(value.trim())
