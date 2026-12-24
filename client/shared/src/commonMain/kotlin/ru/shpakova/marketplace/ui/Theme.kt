package ru.shpakova.marketplace.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val green = Color(0xFF12624D)
private val mint = Color(0xFFDDF3E9)
private val ink = Color(0xFF182F2A)

private val colors = lightColorScheme(
    primary = green,
    onPrimary = Color.White,
    primaryContainer = mint,
    onPrimaryContainer = green,
    secondary = green,
    secondaryContainer = mint,
    onSecondaryContainer = green,
    background = Color(0xFFF4F6F2),
    onBackground = ink,
    surface = Color.White,
    onSurface = ink,
    surfaceContainer = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    onSurfaceVariant = Color(0xFF536962),
    outline = Color(0xFF71837B),
    outlineVariant = Color(0xFFD8E2DC),
)

@Composable
fun MarketplaceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = colors,
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp),
        ),
        content = content,
    )
}
