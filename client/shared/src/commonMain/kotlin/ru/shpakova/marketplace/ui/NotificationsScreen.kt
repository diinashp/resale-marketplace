package ru.shpakova.marketplace.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.shpakova.marketplace.model.Notification
import ru.shpakova.marketplace.model.eventTime
import ru.shpakova.marketplace.viewmodel.MarketViewModel

@Composable
fun NotificationsScreen(model: MarketViewModel) {
    if (model.notifications.isEmpty() && !model.loading && model.error == null) {
        Text("Здесь появятся уведомления о создании, отмене и завершении брони.")
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(model.notifications, key = { it.id }) { item ->
            NotificationCard(item, model.itemTitle(item.listingId))
        }
        if (model.more) item {
            TextButton(onClick = model::loadMore, enabled = !model.loading, modifier = Modifier.fillMaxWidth()) {
                Text("Показать ещё")
            }
        }
    }
}

@Composable
private fun NotificationCard(item: Notification, title: String) {
    val icon = when (item.type) {
        "RESERVATION_CREATED" -> Icons.Outlined.ShoppingCart
        "RESERVATION_CANCELLED" -> Icons.Outlined.Close
        "RESERVATION_COMPLETED" -> Icons.Outlined.CheckCircle
        else -> Icons.Outlined.Notifications
    }
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = CircleShape,
                color = if (item.type == "RESERVATION_CANCELLED") colors.background else colors.primaryContainer,
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.padding(9.dp).size(20.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.message, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(eventTime(item.createdAt), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}
