package ru.shpakova.marketplace.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.shpakova.marketplace.model.CatalogFilter
import ru.shpakova.marketplace.model.isValidPrice
import ru.shpakova.marketplace.viewmodel.MarketViewModel

@Composable
fun CatalogScreen(model: MarketViewModel) {
    var choosingPrice by remember { mutableStateOf(false) }
    val filter = model.catalogFilter
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val price = listOfNotNull(
                    filter.minPrice.takeIf { it.isNotEmpty() }?.let { "от $it" },
                    filter.maxPrice.takeIf { it.isNotEmpty() }?.let { "до $it" },
                ).joinToString(" ")
                FilterChip(
                    selected = price.isNotEmpty(),
                    onClick = { choosingPrice = true },
                    label = { Text(if (price.isEmpty()) "Цена" else "$price ₽") },
                    trailingIcon = { Icon(Icons.Outlined.KeyboardArrowDown, null) },
                    enabled = !model.loading,
                )
                if (filter.sellerId != null) {
                    FilterChip(
                        selected = true,
                        onClick = { model.applyFilter(filter.copy(sellerId = null)) },
                        label = { Text("Один продавец") },
                        trailingIcon = { Icon(Icons.Outlined.Close, "Все продавцы", Modifier.size(16.dp)) },
                        enabled = !model.loading,
                    )
                }
            }
        }
        if (model.listings.isEmpty() && !model.loading && model.error == null) {
            item {
                if (filter == CatalogFilter()) Text("Пока нет доступных вещей. Загляните позже.")
                else Column {
                    Text("По этим условиям ничего не найдено.")
                    TextButton(onClick = { model.applyFilter(CatalogFilter()) }) { Text("Сбросить фильтры") }
                }
            }
        }
        items(model.listings, key = { it.id }) { item ->
            ListingCard(item, enabled = !model.loading) { model.details(item) }
        }
        if (model.more) item {
            TextButton(onClick = model::loadMore, enabled = !model.loading, modifier = Modifier.fillMaxWidth()) {
                Text("Показать ещё")
            }
        }
    }
    if (choosingPrice) {
        PriceDialog(filter, onClose = { choosingPrice = false }) {
            choosingPrice = false
            model.applyFilter(it)
        }
    }
}

@Composable
private fun PriceDialog(filter: CatalogFilter, onClose: () -> Unit, apply: (CatalogFilter) -> Unit) {
    var min by remember { mutableStateOf(filter.minPrice) }
    var max by remember { mutableStateOf(filter.maxPrice) }
    val invalidMin = min.isNotBlank() && !isValidPrice(min)
    val invalidMax = max.isNotBlank() && !isValidPrice(max)
    val error = when {
        invalidMin || invalidMax -> "Введите цену от 0, например 1500 или 99,90."
        min.isNotBlank() && max.isNotBlank() && kopecks(min) > kopecks(max) ->
            "Цена «от» должна быть меньше или равна цене «до»."
        else -> null
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Цена, ₽") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                OutlinedTextField(min, { min = it }, label = { Text("От") },
                    singleLine = true, keyboardOptions = keyboard, isError = invalidMin)
                OutlinedTextField(max, { max = it }, label = { Text("До") },
                    singleLine = true, keyboardOptions = keyboard, isError = invalidMax)
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { apply(filter.copy(minPrice = min.trim(), maxPrice = max.trim())) },
                enabled = error == null,
            ) { Text("Применить") }
        },
        dismissButton = {
            TextButton(onClick = { apply(filter.copy(minPrice = "", maxPrice = "")) }) { Text("Сбросить") }
        },
    )
}

private fun kopecks(price: String): ULong {
    val parts = price.trim().split('.', ',')
    return parts[0].toULong() * 100u + parts.getOrNull(1).orEmpty().padEnd(2, '0').toULong()
}
