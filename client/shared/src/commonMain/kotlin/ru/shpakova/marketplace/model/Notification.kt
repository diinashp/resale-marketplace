package ru.shpakova.marketplace.model

import kotlinx.serialization.Serializable

@Serializable
data class Notification(
    val id: String,
    val message: String,
    val type: String,
    val listingId: String,
    val createdAt: String,
)
