package com.weldstock.inventory.ui.theme

import androidx.compose.ui.graphics.Color

// Bright BigBasket & Swiggy Instamart Commerce Palette
val MarketBg = Color(0xFFF4F6F9)
val CardWhite = Color(0xFFFFFFFF)
val CardBorder = Color(0xFFE2E8F0)
val SurfaceMuted = Color(0xFFF8FAFC)

// Brand Emerald (Stock-In / Primary CTA)
val BrandEmerald = Color(0xFF0C831F)
val BrandEmeraldDark = Color(0xFF096818)
val BrandEmeraldLight = Color(0xFFECFDF5)
val BrandEmeraldBorder = Color(0xFFA7F3D0)

// Industrial Amber / Swiggy Instamart Orange Accent
val InstamartAmber = Color(0xFFF59E0B)
val InstamartOrange = Color(0xFFEA580C)
val AmberTint = Color(0xFFFFFBEB)
val AmberBorder = Color(0xFFFDE68A)

// Stock-Out / Sell Crimson
val SellCrimson = Color(0xFFDC2626)
val SellCrimsonLight = Color(0xFFFEF2F2)
val SellCrimsonBorder = Color(0xFFFECACA)

// Electric Info Accent
val ElectricBlue = Color(0xFF1D4ED8)
val ElectricBlueTint = Color(0xFFEFF6FF)

// Deep Slate Typography
val Slate900 = Color(0xFF0F172A)
val Slate600 = Color(0xFF475569)
val Slate400 = Color(0xFF94A3B8)

fun parseHexColorOrDefault(hex: String?, fallback: Color = BrandEmerald): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        val clean = hex.trim().removePrefix("#")
        val value = when (clean.length) {
            6 -> 0xFF000000L or clean.toLong(16)
            8 -> clean.toLong(16)
            else -> return fallback
        }
        Color(value.toInt())
    } catch (_: Exception) {
        fallback
    }
}
