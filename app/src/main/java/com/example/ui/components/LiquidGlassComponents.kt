package com.example.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalLiquidGlass
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Provides tilt offset via lambda so Compose only reads it during the Draw phase,
 * avoiding 60Hz recompositions across screens and cards.
 */
val LocalTiltOffsetProvider = compositionLocalOf<() -> Offset> { { Offset.Zero } }

private const val LIQUID_GLASS_AGSL = """
    uniform float2 resolution;
    uniform float time;
    uniform float2 tilt;
    layout(color) uniform half4 baseTop;
    layout(color) uniform half4 baseBottom;
    layout(color) uniform half4 accentA;
    layout(color) uniform half4 accentB;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));
        float t = time * 0.35;

        // Soft organic optical caustic waves inspired by iOS 27 Liquid Glass
        float wave1 = sin(uv.x * 3.1 + t + tilt.x * 1.4) * cos(uv.y * 2.6 - t * 0.8 + tilt.y * 1.1);
        float wave2 = cos((uv.x - uv.y) * 4.2 - t * 0.6) * 0.5;
        float caustic = clamp(0.5 + 0.5 * (wave1 * 0.65 + wave2 * 0.35), 0.0, 1.0);

        half4 base = mix(baseTop, baseBottom, half(uv.y));
        half4 glowA = accentA * half(smoothstep(0.35, 0.95, caustic) * 0.20);
        half4 glowB = accentB * half(smoothstep(0.20, 0.85, 1.0 - caustic) * 0.14);

        return clamp(base + glowA + glowB, half4(0.0), half4(1.0));
    }
"""

/**
 * Ultra-minimalist iOS 27 Liquid Glass background using GPU AGSL RuntimeShader on Android 13+
 * with graceful multi-layer Canvas mist fallback on Android 10–12.
 * All animation & tilt reads are isolated inside DrawScope so children never recompose.
 */
@Composable
fun LiquidBackground(
    tiltOffset: Offset = Offset.Zero,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val extras = LocalLiquidGlass.current
    val palette = extras.palette
    val isDark = extras.isDark
    val tiltProvider = LocalTiltOffsetProvider.current

    val topColor by animateColorAsState(
        targetValue = if (isDark) palette.darkBgTop else palette.lightBgTop,
        animationSpec = tween(450),
        label = "bg_top"
    )
    val bottomColor by animateColorAsState(
        targetValue = if (isDark) palette.darkBgBottom else palette.lightBgBottom,
        animationSpec = tween(450),
        label = "bg_bottom"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && extras.glassEffectsEnabled) {
            AgslLiquidField(
                animationsEnabled = extras.animationsEnabled,
                tiltProvider = { if (tiltOffset != Offset.Zero) tiltOffset else tiltProvider() },
                topColor = topColor,
                bottomColor = bottomColor,
                accentA = palette.primary,
                accentB = palette.secondary
            )
        } else {
            FallbackLiquidCanvas(
                animationsEnabled = extras.animationsEnabled,
                tiltProvider = { if (tiltOffset != Offset.Zero) tiltOffset else tiltProvider() },
                isDark = isDark,
                primary = palette.primary,
                secondary = palette.secondary,
                tertiary = palette.tertiary
            )
        }
        content()
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslLiquidField(
    animationsEnabled: Boolean,
    tiltProvider: () -> Offset,
    topColor: Color,
    bottomColor: Color,
    accentA: Color,
    accentB: Color
) {
    val animTimeState: State<Float> = if (animationsEnabled) {
        val infinite = rememberInfiniteTransition(label = "agsl_liquid_bg")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 18000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "aurora_phase"
        )
    } else {
        remember { mutableFloatStateOf(0.8f) }
    }

    val shader = remember { RuntimeShader(LIQUID_GLASS_AGSL) }
    val shaderBrush = remember(shader) { ShaderBrush(shader) }
    Canvas(modifier = Modifier.fillMaxSize()) {
        val tilt = tiltProvider()
        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("time", animTimeState.value)
        shader.setFloatUniform("tilt", tilt.x, tilt.y)
        shader.setColorUniform("baseTop", topColor.toArgb())
        shader.setColorUniform("baseBottom", bottomColor.toArgb())
        shader.setColorUniform("accentA", accentA.toArgb())
        shader.setColorUniform("accentB", accentB.toArgb())
        drawRect(brush = shaderBrush)
    }
}

@Composable
private fun FallbackLiquidCanvas(
    animationsEnabled: Boolean,
    tiltProvider: () -> Offset,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    tertiary: Color
) {
    val animTimeState: State<Float> = if (animationsEnabled) {
        val infinite = rememberInfiniteTransition(label = "fallback_liquid_bg")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 18000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "fallback_phase"
        )
    } else {
        remember { mutableFloatStateOf(0.8f) }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val phase = animTimeState.value
        val tiltOffset = tiltProvider()
        val w = size.width
        val h = size.height
        val tiltShiftX = tiltOffset.x * w * 0.07f
        val tiltShiftY = tiltOffset.y * h * 0.05f

        val blob1Center = Offset(
            x = w * (0.22f + 0.08f * cos(phase)) + tiltShiftX,
            y = h * (0.18f + 0.05f * sin(phase)) + tiltShiftY
        )
        val blob2Center = Offset(
            x = w * (0.80f + 0.08f * sin(phase * 0.8f)) - tiltShiftX * 0.8f,
            y = h * (0.48f + 0.07f * cos(phase * 0.9f)) - tiltShiftY * 0.7f
        )
        val blob3Center = Offset(
            x = w * (0.35f + 0.09f * sin(phase * 1.1f)) + tiltShiftX * 0.5f,
            y = h * (0.85f + 0.05f * cos(phase * 0.7f))
        )

        val alphaScale = if (isDark) 0.22f else 0.18f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = alphaScale), Color.Transparent),
                center = blob1Center,
                radius = w * 0.80f
            ),
            center = blob1Center,
            radius = w * 0.80f
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = alphaScale * 0.9f), Color.Transparent),
                center = blob2Center,
                radius = w * 0.74f
            ),
            center = blob2Center,
            radius = w * 0.74f
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(tertiary.copy(alpha = alphaScale * 0.7f), Color.Transparent),
                center = blob3Center,
                radius = w * 0.68f
            ),
            center = blob3Center,
            radius = w * 0.68f
        )
    }
}

/**
 * Ultra-minimalist iOS 27 Liquid Glass card with soft diffused frosted surface,
 * hairline specular rim drawn in drawBehind (zero tilt recomposition), spring press compression,
 * and guaranteed readable content tint.
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    cornerRadius: Dp = 26.dp,
    tiltOffset: Offset = Offset.Zero,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    accentTint: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val extras = LocalLiquidGlass.current
    val isDark = extras.isDark
    val glassOn = extras.glassEffectsEnabled
    val haptic = LocalHapticFeedback.current
    val tiltProvider = LocalTiltOffsetProvider.current

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    LaunchedEffect(isPressed) {
        if (isPressed && onClick != null) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val scaleState = animateFloatAsState(
        targetValue = if (onClick != null && isPressed && extras.animationsEnabled) 0.968f else 1f,
        animationSpec = spring(stiffness = 560f, dampingRatio = 0.72f),
        label = "card_press_scale"
    )

    val pressGlowState = animateFloatAsState(
        targetValue = if (onClick != null && isPressed) 0.12f else 0f,
        animationSpec = tween(140),
        label = "card_press_glow"
    )

    val baseSurface = if (isDark) {
        if (glassOn) Color(0xFF141B2D).copy(alpha = 0.86f) else Color(0xFF0E1525).copy(alpha = 0.98f)
    } else {
        if (glassOn) Color(0xFFF9FBFF).copy(alpha = 0.90f) else Color.White.copy(alpha = 0.99f)
    }

    val clickableMod = if (onClick != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = extras.palette.primary),
                onClick = onClick
            )
    } else {
        Modifier
    }

    val resolvedAccent = accentTint ?: extras.palette.primary

    Box(
        modifier = modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .shadow(
                elevation = if (isDark) 10.dp else 6.dp,
                shape = shape,
                ambientColor = resolvedAccent.copy(alpha = 0.12f),
                spotColor = Color.Black.copy(alpha = if (isDark) 0.34f else 0.10f)
            )
            .clip(shape)
            .background(baseSurface)
            .drawBehind {
                val t = if (tiltOffset != Offset.Zero) tiltOffset else tiltProvider()
                val glowAlpha = pressGlowState.value
                if (glassOn) {
                    val highlightStart = if (isDark) Color.White.copy(alpha = 0.085f + glowAlpha)
                    else Color.White.copy(alpha = 0.96f)
                    val highlightEnd = resolvedAccent.copy(
                        alpha = (if (isDark) 0.06f else 0.08f) + glowAlpha
                    )
                    val dx = t.x * 160f
                    val dy = t.y * 120f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(highlightStart, Color.Transparent, highlightEnd),
                            start = Offset(dx, dy),
                            end = Offset(size.width + dx, size.height + dy)
                        )
                    )
                }

                val topHighlight = if (isDark) Color.White.copy(alpha = if (isPressed) 0.44f else 0.22f)
                else Color.White.copy(alpha = 0.98f)
                val midRefract = resolvedAccent.copy(alpha = if (isPressed) 0.36f else 0.15f)
                val bottomEdge = if (isDark) Color.White.copy(alpha = 0.05f) else Color(0xFF94A3B8).copy(alpha = 0.18f)
                val outline = shape.createOutline(size, layoutDirection, this)
                drawOutline(
                    outline = outline,
                    brush = Brush.linearGradient(
                        colors = listOf(topHighlight, midRefract, bottomEdge),
                        start = Offset(t.x * 90f, 0f),
                        end = Offset(size.width, size.height + t.y * 90f)
                    ),
                    style = Stroke(width = 0.95.dp.toPx())
                )
            }
            .then(clickableMod)
            .padding(contentPadding)
    ) {
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onSurface
        ) {
            content()
        }
    }
}

/**
 * Tactile HyperOS 4 Soft Glass button with milky satin fill, spring compression, and haptic feedback.
 */
@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    accentColor: Color = MaterialTheme.colorScheme.primary,
    filled: Boolean = false,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val extras = LocalLiquidGlass.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    LaunchedEffect(isPressed) {
        if (isPressed && enabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val scaleState = animateFloatAsState(
        targetValue = if (isPressed && enabled && extras.animationsEnabled) 0.94f else 1f,
        animationSpec = spring(stiffness = 650f, dampingRatio = 0.68f),
        label = "glass_btn_scale"
    )

    val bgBrush = if (filled) {
        Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = if (enabled) 0.95f else 0.35f),
                extras.palette.secondary.copy(alpha = if (enabled) 0.90f else 0.30f)
            )
        )
    } else {
        val base = if (extras.isDark) Color(0xFF1C2438).copy(alpha = 0.90f) else Color.White.copy(alpha = 0.92f)
        val tint = if (extras.isDark) Color(0xFF232E47).copy(alpha = 0.92f) else accentColor.copy(alpha = 0.14f)
        Brush.linearGradient(colors = listOf(base, tint))
    }

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isPressed) 0.68f else if (filled) 0.42f else if (extras.isDark) 0.24f else 0.92f),
            accentColor.copy(alpha = if (enabled) 0.32f else 0.14f)
        )
    )

    val resolvedContentColor = if (filled) Color(0xFF040B16) else MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
                alpha = if (enabled) 1f else 0.55f
            }
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(bgBrush)
            .border(0.95.dp, borderBrush, shape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(color = if (filled) Color.White else accentColor),
                onClick = onClick
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides resolvedContentColor) {
            content()
        }
    }
}
