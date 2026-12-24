package ru.shpakova.marketplace.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.shpakova.marketplace.model.Listing
import ru.shpakova.marketplace.viewmodel.MarketViewModel

private val filters = mapOf(
    "AVAILABLE" to "В продаже", "RESERVED" to "В брони",
    "SOLD" to "Продано", "DELETED" to "Удалённые",
)

@Composable
fun MyListingsScreen(model: MarketViewModel) {
    val ready = !model.loading
    var toDelete by remember { mutableStateOf<Listing?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = model::newListing,
            enabled = ready,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Разместить объявление")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((status, label) in filters) {
                FilterChip(
                    selected = model.status == status,
                    onClick = { model.selectStatus(status) },
                    label = { Text(label) },
                    enabled = ready,
                )
            }
        }
        if (model.listings.isEmpty() && ready && model.error == null) {
            Text("В этом разделе пока нет вещей.")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(model.listings, key = { it.id }) { item ->
                ListingCard(item, actions = {
                    if (item.status == "AVAILABLE") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { model.editListing(item) }, enabled = ready) {
                                Text("Редактировать")
                            }
                            TextButton(onClick = { toDelete = item }, enabled = ready) {
                                Text("Удалить", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    if (item.status == "DELETED") {
                        OutlinedButton(onClick = { model.restoreListing(item) }, enabled = ready) {
                            Text("Восстановить")
                        }
                    }
                })
            }
        }
    }
    toDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Удалить объявление?") },
            text = { Text("«${item.title}» исчезнет из каталога. Объявление можно восстановить в разделе «Удалённые».") },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    model.deleteListing(item)
                }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Отмена") } },
        )
    }
}
