package ru.shpakova.marketplace

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import ru.shpakova.marketplace.viewmodel.MarketViewModel
import ru.shpakova.marketplace.viewmodel.Screen

class MainActivity : ComponentActivity() {
    private val model by viewModels<MarketViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BackHandler(enabled = model.screen != Screen.Catalog || model.loading) { model.back() }
            App(model) { url -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let(model::finishLogin)
    }
}
