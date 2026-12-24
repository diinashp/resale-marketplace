package ru.shpakova.marketplace.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.shpakova.marketplace.model.CatalogFilter
import ru.shpakova.marketplace.viewmodel.MarketViewModel

@Composable
fun DetailsScreen(model: MarketViewModel, signIn: () -> Unit) {
    val item = model.selected ?: return
    Card(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(item.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Price(item.price)
            if (item.description.isNotBlank()) Text(item.description)
            if (item.status == "AVAILABLE") {
                Button(
                    onClick = if (model.signedIn) model::reserve else signIn,
                    enabled = !model.loading && model.error == null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (model.signedIn) "Забронировать" else "Войти для бронирования")
                }
            } else {
                Text("Вещь больше недоступна. Вернитесь в каталог.")
            }
            TextButton(
                onClick = { model.applyFilter(CatalogFilter(sellerId = item.sellerId)) },
                enabled = !model.loading,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Все вещи продавца") }
        }
    }
}
