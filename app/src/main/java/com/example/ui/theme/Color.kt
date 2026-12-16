package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.model.AccentPalette

data class LiquidGlassPalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val downloadGlow: Color,
    val uploadGlow: Color,
    val darkBgTop: Color,
    val darkBgMid: Color,
    val darkBgBottom: Color,
    val lightBgTop: Color,
    val lightBgMid: Color,
    val lightBgBottom: Color
)

/**
 * Ultra-minimalist iOS 27 inspired soft crystal & frosted obsidian palettes.
 */
fun paletteFor(accent: AccentPalette): LiquidGlassPalette = when (accent) {
    AccentPalette.AQUA_SAPPHIRE -> LiquidGlassPalette(
        primary = Color(0xFF67D4FF),
        secondary = Color(0xFF8B9CFF),
        tertiary = Color(0xFF5EEAD4),
        downloadGlow = Color(0xFF70DBFF),
        uploadGlow = Color(0xFFA5B4FC),
        darkBgTop = Color(0xFF040812),
        darkBgMid = Color(0xFF081224),
        darkBgBottom = Color(0xFF03060E),
        lightBgTop = Color(0xFFEEF4FB),
        lightBgMid = Color(0xFFF6F9FE),
        lightBgBottom = Color(0xFFE7EFF9)
    )
    AccentPalette.PRISM_CYAN -> LiquidGlassPalette(
        primary = Color(0xFF5EEAD4),
        secondary = Color(0xFF60A5FA),
        tertiary = Color(0xFF93C5FD),
        downloadGlow = Color(0xFF5EEAD4),
        uploadGlow = Color(0xFF93C5FD),
        darkBgTop = Color(0xFF040B12),
        darkBgMid = Color(0xFF081724),
        darkBgBottom = Color(0xFF03080D),
        lightBgTop = Color(0xFFECF9FC),
        lightBgMid = Color(0xFFF5FCFE),
        lightBgBottom = Color(0xFFE3F4F9)
    )
    AccentPalette.EMERALD_PULSE -> LiquidGlassPalette(
        primary = Color(0xFF6EE7B7),
        secondary = Color(0xFF5EEAD4),
        tertiary = Color(0xFF93C5FD),
        downloadGlow = Color(0xFF6EE7B7),
        uploadGlow = Color(0xFF7DD3FC),
        darkBgTop = Color(0xFF030D0B),
        darkBgMid = Color(0xFF071A16),
        darkBgBottom = Color(0xFF020807),
        lightBgTop = Color(0xFFECFBF4),
        lightBgMid = Color(0xFFF4FCF8),
        lightBgBottom = Color(0xFFE3F6EC)
    )
    AccentPalette.SUNSET_CORAL -> LiquidGlassPalette(
        primary = Color(0xFFFDA4AF),
        secondary = Color(0xFFFCD34D),
        tertiary = Color(0xFFC4B5FD),
        downloadGlow = Color(0xFFFDBA74),
        uploadGlow = Color(0xFFF9A8D4),
        darkBgTop = Color(0xFF0F070D),
        darkBgMid = Color(0xFF1A0D18),
        darkBgBottom = Color(0xFF080408),
        lightBgTop = Color(0xFFFFF1EE),
        lightBgMid = Color(0xFFFFF8F6),
        lightBgBottom = Color(0xFFFDEAF0)
    )
    AccentPalette.VIOLET_FROST -> LiquidGlassPalette(
        primary = Color(0xFFC4B5FD),
        secondary = Color(0xFF93C5FD),
        tertiary = Color(0xFFF9A8D4),
        downloadGlow = Color(0xFFC4B5FD),
        uploadGlow = Color(0xFF7DD3FC),
        darkBgTop = Color(0xFF080614),
        darkBgMid = Color(0xFF100C26),
        darkBgBottom = Color(0xFF05040D),
        lightBgTop = Color(0xFFF4F1FF),
        lightBgMid = Color(0xFFF9F7FF),
        lightBgBottom = Color(0xFFECE6FE)
    )
}

val StatusGreen = Color(0xFF4ADE80)
val StatusAmber = Color(0xFFFBBF24)
val StatusRed = Color(0xFFF87171)
val StatusCyan = Color(0xFF67D4FF)
