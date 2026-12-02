package com.weldstock.inventory.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val WeldLightColorScheme = lightColorScheme(
    primary = BrandEmerald,
    onPrimary = CardWhite,
    primaryContainer = BrandEmeraldLight,
    onPrimaryContainer = BrandEmeraldDark,
    secondary = InstamartOrange,
    onSecondary = CardWhite,
    secondaryContainer = AmberTint,
    onSecondaryContainer = Slate900,
    tertiary = ElectricBlue,
    background = MarketBg,
    onBackground = Slate900,
    surface = CardWhite,
    onSurface = Slate900,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = Slate600,
    outline = CardBorder,
    error = SellCrimson,
    onError = CardWhite
)

@Composable
fun WeldStockTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = WeldLightColorScheme,
        typography = WeldTypography,
        content = content
    )
}
