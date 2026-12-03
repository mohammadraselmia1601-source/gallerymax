package com.example.ui.theme

import androidx.compose.ui.graphics.Color

enum class AccentPreset(
    val key: String,
    val label: String,
    val lightPrimary: Color,
    val lightContainer: Color,
    val darkPrimary: Color,
    val darkContainer: Color
) {
    CYAN(
        key = "cyan",
        label = "Sky Cyan",
        lightPrimary = Color(0xFF0284C7),
        lightContainer = Color(0xFFE0F2FE),
        darkPrimary = Color(0xFF38BDF8),
        darkContainer = Color(0xFF0C4A6E)
    ),
    COBALT(
        key = "cobalt",
        label = "Hyper Blue",
        lightPrimary = Color(0xFF2563EB),
        lightContainer = Color(0xFFDBEAFE),
        darkPrimary = Color(0xFF60A5FA),
        darkContainer = Color(0xFF1E3A8A)
    ),
    EMERALD(
        key = "emerald",
        label = "Jade Green",
        lightPrimary = Color(0xFF059669),
        lightContainer = Color(0xFFD1FAE5),
        darkPrimary = Color(0xFF34D399),
        darkContainer = Color(0xFF064E3B)
    ),
    AMBER(
        key = "amber",
        label = "Warm Amber",
        lightPrimary = Color(0xFFD97706),
        lightContainer = Color(0xFFFEF3C7),
        darkPrimary = Color(0xFFFBBF24),
        darkContainer = Color(0xFF78350F)
    ),
    ROSE(
        key = "rose",
        label = "Coral Rose",
        lightPrimary = Color(0xFFE11D48),
        lightContainer = Color(0xFFFFE4E6),
        darkPrimary = Color(0xFFFB7185),
        darkContainer = Color(0xFF881337)
    );

    companion object {
        fun fromKey(key: String): AccentPreset = entries.firstOrNull { it.key == key } ?: CYAN
    }
}

// Neutral surface palette inspired by HyperOS minimal clarity
val LightBackground = Color(0xFFF7F8FA)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFEEF1F5)
val LightSurfaceContainerLow = Color(0xFFF2F4F8)
val LightSurfaceContainerHigh = Color(0xFFE5E9F0)
val LightOnSurface = Color(0xFF0F172A)
val LightOnSurfaceVariant = Color(0xFF526075)
val LightOutline = Color(0xFFD0D7E2)
val LightOutlineVariant = Color(0xFFE4E8EF)

val DarkBackground = Color(0xFF0B0E14)
val DarkSurface = Color(0xFF111621)
val DarkSurfaceVariant = Color(0xFF1B2232)
val DarkSurfaceContainerLow = Color(0xFF151B28)
val DarkSurfaceContainerHigh = Color(0xFF222B3E)
val DarkOnSurface = Color(0xFFF1F5F9)
val DarkOnSurfaceVariant = Color(0xFF94A3B8)
val DarkOutline = Color(0xFF334155)
val DarkOutlineVariant = Color(0xFF1E293B)

val SemanticSuccess = Color(0xFF10B981)
val SemanticWarning = Color(0xFFF59E0B)
val SemanticError = Color(0xFFEF4444)
val VaultGold = Color(0xFFF59E0B)
