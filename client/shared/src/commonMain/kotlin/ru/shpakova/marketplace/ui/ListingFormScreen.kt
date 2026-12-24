package ru.shpakova.marketplace.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.shpakova.marketplace.model.isValidPrice
import ru.shpakova.marketplace.viewmodel.MarketViewModel
import ru.shpakova.marketplace.viewmodel.Screen

@Composable
fun ListingFormScreen(model: MarketViewModel) {
    var submitted by remember { mutableStateOf(false) }
    val titleError = when {
        model.title.isBlank() -> "Укажите название"
        model.title.trim().length > 50 -> "Не больше 50 символов"
        else -> null
    }
    val validPrice = isValidPrice(model.price)
    val editing = model.screen == Screen.Edit
    val ready = !model.loading
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = model.title,
            onValueChange = { model.title = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = ready,
            singleLine = true,
            label = { Text("Название") },
            isError = submitted && titleError != null,
        )
        if (submitted && titleError != null) Text(titleError, color = MaterialTheme.colorScheme.error)
        OutlinedTextField(
            value = model.price,
            onValueChange = { model.price = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = ready,
            singleLine = true,
            label = { Text("Цена, ₽") },
            isError = submitted && !validPrice,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        if (submitted && !validPrice) {
            Text("Укажите цену от 0, например 1500 или 99,90", color = MaterialTheme.colorScheme.error)
        }
        OutlinedTextField(
            value = model.description,
            onValueChange = { model.description = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = ready,
            minLines = 4,
            label = { Text("Описание") },
        )
        Button(
            onClick = {
                submitted = true
                if (titleError == null && validPrice) model.saveListing()
            },
            enabled = ready,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(when {
                !ready -> "Сохраняем…"
                editing -> "Сохранить изменения"
                else -> "Опубликовать"
            })
        }
    }
}
