package com.jss.bitchat.core.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Core Emerald & Teal Brand Palette
val ForestDeep = Color(0xFF154534)
val ForestPrimary = Color(0xFF2F7459)
val ForestPrimaryDark = Color(0xFF225843)
val OceanTeal = Color(0xFF1D6C7C)
val ForestContainer = Color(0xFFE5F4EB)
val ForestOnContainer = Color(0xFF123B2B)

// Secondary & Category Accents
val CampusSecondary = Color(0xFF2563EB)
val CampusSecondaryContainer = Color(0xFFDBEAFE)
val CampusWarmAccent = Color(0xFFD97706)
val CampusWarmContainer = Color(0xFFFEF3C7)
val CampusViolet = Color(0xFF7C3AED)
val CampusVioletContainer = Color(0xFFEDE9FE)
val CampusTeal = Color(0xFF0D9488)
val CampusTealContainer = Color(0xFFCCFBF1)
val CampusRose = Color(0xFFE11D48)
val CampusRoseContainer = Color(0xFFFFE4E6)

// Light Surface Palette
val LightBackground = Color(0xFFF3F6F4)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFEEF3EF)
val LightOutline = Color(0xFFDCE5DF)
val LightInk = Color(0xFF182420)
val LightMuted = Color(0xFF63706A)

// Dark Surface Palette
val DarkBackground = Color(0xFF0E1512)
val DarkSurface = Color(0xFF151F1B)
val DarkSurfaceVariant = Color(0xFF1D2B25)
val DarkOutline = Color(0xFF2B3D35)
val DarkPrimary = Color(0xFF5CE0A4)
val DarkPrimaryContainer = Color(0xFF194B38)
val DarkInk = Color(0xFFECF3EF)
val DarkMuted = Color(0xFF9CB0A6)

// Status Colors
val LiveGreen = Color(0xFF10B981)
val AlertRed = Color(0xFFDC2626)
val AlertRedContainer = Color(0xFFFEE2E2)
val AlertAmber = Color(0xFFD97706)
val AlertAmberContainer = Color(0xFFFEF3C7)

// Gradients for Hero Banners & Headers
val MeshBrandGradient = Brush.linearGradient(
    colors = listOf(ForestDeep, ForestPrimary, OceanTeal)
)

val SunsetAlertGradient = Brush.linearGradient(
    colors = listOf(Color(0xFFB45309), Color(0xFFD97706), Color(0xFFEA580C))
)

val StudyNotesGradient = Brush.linearGradient(
    colors = listOf(Color(0xFF1E3A8A), Color(0xFF2563EB), Color(0xFF0D9488))
)

val BroadcastGradient = Brush.linearGradient(
    colors = listOf(Color(0xFF5B21B6), Color(0xFF7C3AED), Color(0xFF0D9488))
)

val FileShareGradient = Brush.linearGradient(
    colors = listOf(Color(0xFF0F766E), Color(0xFF0284C7))
)

data class BadgeColors(
    val container: Color,
    val content: Color,
    val accent: Color
)

private val AVATAR_PALETTE = listOf(
    BadgeColors(Color(0xFFDCFCE7), Color(0xFF166534), Color(0xFF10B981)),
    BadgeColors(Color(0xFFE0F2FE), Color(0xFF075985), Color(0xFF0284C7)),
    BadgeColors(Color(0xFFFFEDD5), Color(0xFF9A3412), Color(0xFFEA580C)),
    BadgeColors(Color(0xFFF3E8FF), Color(0xFF6B21A8), Color(0xFF9333EA)),
    BadgeColors(Color(0xFFFEF3C7), Color(0xFF92400E), Color(0xFFD97706)),
    BadgeColors(Color(0xFFFFE4E6), Color(0xFF9F1239), Color(0xFFE11D48))
)

fun avatarPaletteFor(key: String): BadgeColors {
    val index = (key.hashCode() and 0x7FFFFFFF) % AVATAR_PALETTE.size
    return AVATAR_PALETTE[index]
}

fun categoryColorsFor(tag: String): BadgeColors {
    return when {
        tag.contains("emerg", ignoreCase = true) ||
            tag.contains("fail", ignoreCase = true) ||
            tag.contains("err", ignoreCase = true) ->
            BadgeColors(AlertRedContainer, AlertRed, AlertRed)

        tag.contains("depart", ignoreCase = true) ||
            tag.contains("ise", ignoreCase = true) ||
            tag.contains("link", ignoreCase = true) ->
            BadgeColors(CampusSecondaryContainer, Color(0xFF1D4ED8), CampusSecondary)

        tag.contains("academ", ignoreCase = true) ||
            tag.contains("math", ignoreCase = true) ||
            tag.contains("ack", ignoreCase = true) ->
            BadgeColors(CampusVioletContainer, Color(0xFF6D28D9), CampusViolet)

        tag.contains("campus", ignoreCase = true) ||
            tag.contains("ai", ignoreCase = true) ||
            tag.contains("scan", ignoreCase = true) ->
            BadgeColors(CampusTealContainer, Color(0xFF0F766E), CampusTeal)

        tag.contains("comm", ignoreCase = true) ||
            tag.contains("elec", ignoreCase = true) ||
            tag.contains("bt", ignoreCase = true) ||
            tag.contains("wait", ignoreCase = true) ->
            BadgeColors(CampusWarmContainer, Color(0xFFB45309), CampusWarmAccent)

        else ->
            BadgeColors(ForestContainer, ForestOnContainer, LiveGreen)
    }
}
