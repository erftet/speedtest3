package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.i18n.LocalStrings
import com.example.i18n.stringsFor
import com.example.model.AccentPalette
import com.example.model.AppLanguage
import com.example.model.ThemeMode

data class LiquidGlassThemeExtras(
    val isDark: Boolean,
    val palette: LiquidGlassPalette,
    val glassEffectsEnabled: Boolean,
    val animationsEnabled: Boolean,
    val tiltReflectionEnabled: Boolean
)

val LocalLiquidGlass = compositionLocalOf {
    LiquidGlassThemeExtras(
        isDark = true,
        palette = paletteFor(AccentPalette.AQUA_SAPPHIRE),
        glassEffectsEnabled = true,
        animationsEnabled = true,
        tiltReflectionEnabled = true
    )
}

@Composable
fun SpeedTestLiquidGlassTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accentPalette: AccentPalette = AccentPalette.AQUA_SAPPHIRE,
    language: AppLanguage = AppLanguage.ENGLISH,
    glassEffectsEnabled: Boolean = true,
    animationsEnabled: Boolean = true,
    tiltReflectionEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val palette = paletteFor(accentPalette)

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = Color(0xFF040B16),
            primaryContainer = palette.primary.copy(alpha = 0.16f),
            onPrimaryContainer = Color(0xFFF0F7FF),
            secondary = palette.secondary,
            onSecondary = Color(0xFF070C18),
            secondaryContainer = palette.secondary.copy(alpha = 0.18f),
            onSecondaryContainer = Color(0xFFF1F3FF),
            tertiary = palette.tertiary,
            onTertiary = Color(0xFF031512),
            background = palette.darkBgBottom,
            onBackground = Color(0xFFF6F9FF),
            surface = Color(0xFF0B1426),
            onSurface = Color(0xFFF6F9FF),
            surfaceVariant = Color(0xFF14213B),
            onSurfaceVariant = Color(0xFF9EB0CC),
            outline = Color.White.copy(alpha = 0.18f),
            outlineVariant = Color.White.copy(alpha = 0.08f),
            error = StatusRed,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF0284C7),
            onPrimary = Color.White,
            primaryContainer = palette.primary.copy(alpha = 0.18f),
            onPrimaryContainer = Color(0xFF08243E),
            secondary = Color(0xFF4F46E5),
            onSecondary = Color.White,
            secondaryContainer = palette.secondary.copy(alpha = 0.16f),
            onSecondaryContainer = Color(0xFF1E1B4B),
            tertiary = Color(0xFF0D9488),
            onTertiary = Color.White,
            background = palette.lightBgMid,
            onBackground = Color(0xFF0B1528),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF0B1528),
            surfaceVariant = Color(0xFFE7EFFA),
            onSurfaceVariant = Color(0xFF52637E),
            outline = Color(0xFF0B1528).copy(alpha = 0.12f),
            outlineVariant = Color(0xFF0B1528).copy(alpha = 0.07f),
            error = StatusRed,
            onError = Color.White
        )
    }

    val layoutDirection = if (language == AppLanguage.ARABIC) LayoutDirection.Rtl else LayoutDirection.Ltr
    val strings = stringsFor(language)
    val extras = LiquidGlassThemeExtras(
        isDark = isDark,
        palette = palette,
        glassEffectsEnabled = glassEffectsEnabled,
        animationsEnabled = animationsEnabled,
        tiltReflectionEnabled = tiltReflectionEnabled
    )

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalStrings provides strings,
        LocalLiquidGlass provides extras
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typographyFor(language),
            content = content
        )
    }
}
