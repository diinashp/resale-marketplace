package ru.shpakova.marketplace.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.shpakova.marketplace.model.Listing

@Composable
fun ListingCard(
    item: Listing,
    enabled: Boolean = true,
    actions: @Composable () -> Unit = {},
    onClick: (() -> Unit)? = null,
) {
    val action = if (onClick == null) Modifier else Modifier.clickable(
        enabled = enabled, role = Role.Button, onClick = onClick,
    )
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().then(action).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.title, Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (onClick != null) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            if (item.description.isNotBlank()) {
                Text(
                    item.description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Price(item.price)
            actions()
        }
    }
}

@Composable
fun Price(amount: String) {
    val rubles = amount.substringBefore('.').reversed().chunked(3).joinToString(" ").reversed()
    val cents = amount.substringAfter('.', "").trimEnd('0')
    val price = if (cents.isEmpty()) rubles else "$rubles,${cents.padEnd(2, '0')}"
    Text("$price ₽", color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}
