package ru.shpakova.marketplace

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.shpakova.marketplace.ui.*
import ru.shpakova.marketplace.viewmodel.MarketViewModel
import ru.shpakova.marketplace.viewmodel.Screen

private val tabs = mapOf(
    Screen.Catalog to Icons.Outlined.Home,
    Screen.Mine to Icons.Outlined.Person,
    Screen.Bookings to Icons.Outlined.ShoppingCart,
)

@Composable
fun App(model: MarketViewModel, openBrowser: (String) -> Unit) {
    val signIn = { openBrowser(model.loginUrl()) }
    MarketplaceTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
                Header(model, signIn)
                if (model.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                model.message?.let { Notice(it, isError = false) }
                model.error?.let { Notice(it, isError = true) }
                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp)) {
                    if (model.needsLogin) {
                        LoginPrompt(model, signIn)
                    } else {
                        when (model.screen) {
                            Screen.Catalog -> CatalogScreen(model)
                            Screen.Details -> DetailsScreen(model, signIn)
                            Screen.Mine -> MyListingsScreen(model)
                            Screen.Create, Screen.Edit -> ListingFormScreen(model)
                            Screen.Bookings -> BookingsScreen(model)
                            Screen.Notifications -> NotificationsScreen(model)
                        }
                    }
                }
                if (model.screen in tabs) BottomTabs(model)
            }
        }
    }
}

@Composable
private fun Header(model: MarketViewModel, signIn: () -> Unit) {
    val ready = !model.loading
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (model.screen in tabs) {
            Text("Второй круг", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            IconButton(onClick = { model.open(Screen.Notifications) }, enabled = ready) {
                Icon(Icons.Outlined.Notifications, contentDescription = "Уведомления")
            }
        } else {
            TextButton(onClick = model::back, enabled = ready) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Назад")
            }
            Spacer(Modifier.weight(1f))
        }
        if (model.signedIn) {
            TextButton(onClick = model::logout, enabled = ready) { Text("Выйти") }
        } else {
            FilledTonalButton(onClick = signIn, enabled = ready) { Text("Войти") }
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(model.screen.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold)
        if (model.screen != Screen.Create && model.screen != Screen.Edit && !model.needsLogin) {
            TextButton(onClick = model::refresh, enabled = ready) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Обновить")
            }
        }
    }
}

@Composable
private fun BottomTabs(model: MarketViewModel) {
    Surface(Modifier.padding(bottom = 8.dp), shape = MaterialTheme.shapes.large) {
        NavigationBar(windowInsets = WindowInsets(0), containerColor = MaterialTheme.colorScheme.surface) {
            for ((tab, icon) in tabs) {
                NavigationBarItem(
                    selected = model.screen == tab,
                    onClick = { model.open(tab) },
                    enabled = !model.loading,
                    icon = { Icon(icon, contentDescription = null) },
                    label = { Text(tab.title) },
                    colors = NavigationBarItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

@Composable
private fun LoginPrompt(model: MarketViewModel, signIn: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (model.screen == Screen.Notifications) "Войдите, чтобы увидеть уведомления о бронях."
            else "Войдите, чтобы размещать объявления и управлять бронями.")
        Button(onClick = signIn, enabled = !model.loading) { Text("Войти в аккаунт") }
    }
}

@Composable
private fun Notice(text: String, isError: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        shape = MaterialTheme.shapes.small,
        color = if (isError) colors.errorContainer else colors.primaryContainer,
    ) {
        Text(text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
