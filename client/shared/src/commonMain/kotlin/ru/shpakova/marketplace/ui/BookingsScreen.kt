package ru.shpakova.marketplace.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.shpakova.marketplace.model.Reservation
import ru.shpakova.marketplace.model.eventTime
import ru.shpakova.marketplace.viewmodel.MarketViewModel

private val bookingStatuses = mapOf(
    "PENDING" to "Бронируем…", "ACTIVE" to "Забронировано",
    "CANCELLING" to "Отменяем…", "CANCELLED" to "Бронь отменена",
    "COMPLETING" to "Подтверждаем…", "COMPLETED" to "Сделка завершена",
    "FAILED" to "Бронь отклонена",
)

@Composable
fun BookingsScreen(model: MarketViewModel) {
    var selected by remember { mutableStateOf<Reservation?>(null) }
    var received by remember { mutableStateOf(false) }
    val ready = !model.loading
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!model.selling, { model.showSales(false) }, { Text("Покупаю") }, enabled = ready)
            FilterChip(model.selling, { model.showSales(true) }, { Text("Продаю") }, enabled = ready)
        }
        if (model.bookings.isEmpty() && ready && model.error == null) Text("Здесь пока нет броней.")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(model.bookings, key = { it.id }) { item ->
                Column(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(model.itemTitle(item.listingId), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    val color = when (item.status) {
                        "CANCELLED", "FAILED" -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Text(bookingStatuses[item.status] ?: "Обновите статус", color = color, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Бронь от ${eventTime(item.createdAt).take(10)}",
                            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { model.showBooking(item.id) }, enabled = ready) {
                            Text("Подробнее")
                        }
                    }
                    if (item.status == "ACTIVE" && model.error == null) {
                        if (!model.selling) {
                            Button(
                                onClick = {
                                    selected = item
                                    received = true
                                },
                                enabled = ready,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Подтвердить получение")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                selected = item
                                received = false
                            },
                            enabled = ready,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Отменить бронь")
                        }
                    }
                }
            }
        }
    }
    model.bookingDetails?.let { item ->
        AlertDialog(
            onDismissRequest = model::closeBooking,
            title = { Text("Бронь № ${item.id.take(8)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(model.itemTitle(item.listingId), fontWeight = FontWeight.Bold)
                    Text(bookingStatuses[item.status] ?: "Обновите статус")
                    Text("Создана ${eventTime(item.createdAt)}")
                    Text("Обновлена ${eventTime(item.updatedAt)}")
                }
            },
            confirmButton = { TextButton(onClick = model::closeBooking) { Text("Закрыть") } },
        )
    }
    selected?.let { item ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(if (received) "Вещь у вас?" else "Отменить бронь?") },
            text = { Text(if (received) "Сделка завершится. Отменить это действие нельзя."
                else "Вещь снова станет доступна для бронирования.") },
            confirmButton = {
                TextButton(onClick = {
                    selected = null
                    model.changeBooking(item, received)
                }) { Text(if (received) "Подтвердить" else "Отменить бронь") }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Назад") } },
        )
    }
}
