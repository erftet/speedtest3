package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.GaugeStyle
import com.example.model.SpeedSample
import com.example.model.SpeedUnit
import com.example.model.TestPhase
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLiquidGlass
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val StandardGaugeMarks = listOf(0.0, 5.0, 10.0, 15.0, 20.0, 30.0, 50.0, 75.0, 100.0)
internal val HighSpeedGaugeMarks = listOf(0.0, 25.0, 50.0, 100.0, 200.0, 350.0, 500.0, 750.0, 1000.0)

internal fun speedToGaugeFraction(speedDisplayValue: Double, highRange: Boolean): Float {
    val marks = if (highRange) HighSpeedGaugeMarks else StandardGaugeMarks
    val clamped = speedDisplayValue.coerceAtLeast(0.0)
    if (clamped <= marks.first()) return 0f
    if (clamped >= marks.last()) return 1f

    val segments = marks.size - 1
    for (i in 0 until segments) {
        val low = marks[i]
        val high = marks[i + 1]
        if (clamped <= high) {
            val localT = ((clamped - low) / (high - low)).toFloat().coerceIn(0f, 1f)
            return ((i + localT) / segments.toFloat()).coerceIn(0f, 1f)
        }
    }
    return 1f
}

@Composable
fun SpeedometerGauge(
    speedMbps: Double,
    phase: TestPhase,
    gaugeStyle: GaugeStyle,
    speedUnit: SpeedUnit,
    samples: List<SpeedSample>,
    modifier: Modifier = Modifier
) {
    val extras = LocalLiquidGlass.current
    val palette = extras.palette
    val isDark = extras.isDark
    val density = LocalDensity.current.density
    val textMeasurer = rememberTextMeasurer()

    val isTesting = phase == TestPhase.DOWNLOAD || phase == TestPhase.UPLOAD ||
        phase == TestPhase.PING_JITTER || phase == TestPhase.DNS_CHECK ||
        phase == TestPhase.VERIFYING_SERVER

    val convertedInstant = if (speedUnit == SpeedUnit.MB_PER_SEC) speedMbps / 8.0 else speedMbps
    val peakSampleConverted = remember(samples, speedUnit) {
        val maxMbps = samples.maxOfOrNull { it.speedMbps } ?: 0.0
        if (speedUnit == SpeedUnit.MB_PER_SEC) maxMbps / 8.0 else maxMbps
    }
    val useHighRange = convertedInstant > 105.0 || peakSampleConverted > 105.0
    val scaleMarks = if (useHighRange) HighSpeedGaugeMarks else StandardGaugeMarks

    val normalizedTarget = remember(convertedInstant, useHighRange) {
        speedToGaugeFraction(convertedInstant, useHighRange)
    }

    val animatedFraction by animateFloatAsState(
        targetValue = normalizedTarget,
        animationSpec = if (extras.animationsEnabled) {
            spring(dampingRatio = 0.88f, stiffness = 52f)
        } else {
            tween(0)
        },
        label = "gauge_needle"
    )

    val animatedSpeedDisplay by animateFloatAsState(
        targetValue = convertedInstant.toFloat(),
        animationSpec = if (extras.animationsEnabled) {
            tween(durationMillis = 360, easing = FastOutSlowInEasing)
        } else {
            tween(0)
        },
        label = "speed_number"
    )

    val infinite = rememberInfiniteTransition(label = "gauge_waves")
    val wavePulse by if (extras.animationsEnabled && isTesting) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_pulse"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val targetColor = when (phase) {
        TestPhase.UPLOAD -> palette.uploadGlow
        TestPhase.DOWNLOAD -> palette.downloadGlow
        TestPhase.COMPLETE -> palette.secondary
        else -> palette.primary
    }
    val activeColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(380),
        label = "gauge_active_color"
    )

    val unitText = if (speedUnit == SpeedUnit.MB_PER_SEC) "MB/s" else "Mbps"
    val labelTextColor = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF0F172A).copy(alpha = 0.85f)

    // Pre-measure dial labels outside 60fps Canvas DrawScope to avoid per-frame text layout allocation
    val measuredLabels = remember(scaleMarks, labelTextColor, density) {
        val style = TextStyle(
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            color = labelTextColor
        )
        scaleMarks.map { mark ->
            textMeasurer.measure(text = mark.toInt().toString(), style = style)
        }
    }

    // Pre-allocate reusable Path for needle pointer to maintain locked 60fps
    val needlePath = remember { Path() }

    Box(
        modifier = modifier
            .widthIn(max = 316.dp)
            .fillMaxWidth()
            .aspectRatio(1.02f),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val diameter = minOf(size.width, size.height)
            val radius = diameter / 2f
            val center = Offset(size.width / 2f, size.height * 0.51f)
            val strokeWidth = when (gaugeStyle) {
                GaugeStyle.LIQUID_ARC -> diameter * 0.082f
                GaugeStyle.NEON_HALO -> diameter * 0.068f
                GaugeStyle.PRECISION_DIAL -> diameter * 0.048f
            }
            val arcRadius = radius - strokeWidth * 0.82f
            val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)

            val startAngle = 135f
            val sweepTotal = 270f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        activeColor.copy(alpha = if (isDark) 0.09f else 0.06f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = arcRadius * 0.82f
                ),
                radius = arcRadius * 0.82f,
                center = center
            )

            if (isTesting && extras.animationsEnabled) {
                val ringRadius = arcRadius + strokeWidth * 0.45f + wavePulse * (diameter * 0.055f)
                val ringAlpha = (1f - wavePulse) * 0.24f
                drawCircle(
                    color = activeColor.copy(alpha = ringAlpha),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = 2.0f)
                )
            }

            val trackColor = if (isDark) Color(0xFF1B243B).copy(alpha = 0.86f)
            else Color(0xFFCBD5E1).copy(alpha = 0.65f)
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
            )

            if (animatedFraction > 0.008f) {
                val auraWidth = strokeWidth * (if (gaugeStyle == GaugeStyle.NEON_HALO) 1.85f else 1.45f)
                drawArc(
                    color = activeColor.copy(alpha = if (gaugeStyle == GaugeStyle.NEON_HALO) 0.24f else 0.14f),
                    startAngle = startAngle,
                    sweepAngle = sweepTotal * animatedFraction,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = auraWidth, cap = StrokeCap.Butt)
                )
            }

            if (animatedFraction > 0.005f) {
                val arcGradient = if (phase == TestPhase.UPLOAD) {
                    Brush.sweepGradient(
                        0.0f to palette.secondary,
                        0.38f to palette.uploadGlow,
                        0.72f to Color(0xFFE879F9),
                        1.0f to palette.primary,
                        center = center
                    )
                } else {
                    Brush.sweepGradient(
                        0.0f to palette.primary,
                        0.42f to activeColor,
                        0.76f to palette.secondary,
                        1.0f to Color(0xFFC084FC),
                        center = center
                    )
                }
                drawArc(
                    brush = arcGradient,
                    startAngle = startAngle,
                    sweepAngle = sweepTotal * animatedFraction,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                )
            }

            val segments = (measuredLabels.size - 1).coerceAtLeast(1)
            val labelRadius = arcRadius - strokeWidth * 1.18f
            measuredLabels.forEachIndexed { idx, measured ->
                val frac = idx.toFloat() / segments.toFloat()
                val angleDeg = startAngle + frac * sweepTotal
                val angleRad = angleDeg * (PI / 180.0)

                val lx = center.x + (labelRadius * cos(angleRad)).toFloat() - measured.size.width / 2f
                val ly = center.y + (labelRadius * sin(angleRad)).toFloat() - measured.size.height / 2f
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(lx, ly)
                )

                val tickInner = arcRadius - strokeWidth * 0.62f
                val tickOuter = arcRadius - strokeWidth * 0.46f
                drawLine(
                    color = labelTextColor.copy(alpha = if (frac <= animatedFraction) 0.55f else 0.18f),
                    start = Offset(
                        center.x + (tickInner * cos(angleRad)).toFloat(),
                        center.y + (tickInner * sin(angleRad)).toFloat()
                    ),
                    end = Offset(
                        center.x + (tickOuter * cos(angleRad)).toFloat(),
                        center.y + (tickOuter * sin(angleRad)).toFloat()
                    ),
                    strokeWidth = 2.0f,
                    cap = StrokeCap.Round
                )
            }

            val pointerAngle = startAngle + sweepTotal * animatedFraction
            rotate(degrees = pointerAngle, pivot = center) {
                val baseStart = center.x + arcRadius * 0.12f
                val tipEnd = center.x + arcRadius * 0.88f
                val tailHalfW = diameter * 0.030f
                val tipHalfW = diameter * 0.011f

                needlePath.reset()
                needlePath.moveTo(baseStart, center.y - tailHalfW)
                needlePath.lineTo(tipEnd, center.y - tipHalfW)
                needlePath.lineTo(tipEnd + tipHalfW * 0.8f, center.y)
                needlePath.lineTo(tipEnd, center.y + tipHalfW)
                needlePath.lineTo(baseStart, center.y + tailHalfW)
                needlePath.close()

                drawPath(
                    path = needlePath,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            (if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)).copy(alpha = 0.28f),
                            activeColor.copy(alpha = 0.75f),
                            Color.White
                        ),
                        startX = baseStart,
                        endX = tipEnd + tipHalfW
                    )
                )
            }

            if (animatedFraction > 0.005f) {
                val pointerRad = pointerAngle * (PI / 180.0)
                val tipCenter = Offset(
                    center.x + (arcRadius * 0.90f * cos(pointerRad)).toFloat(),
                    center.y + (arcRadius * 0.90f * sin(pointerRad)).toFloat()
                )
                drawCircle(
                    color = activeColor.copy(alpha = 0.34f),
                    radius = strokeWidth * 0.34f,
                    center = tipCenter
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
        ) {
            val shown = animatedSpeedDisplay.coerceAtLeast(0f).toDouble()
            val formatted = when {
                shown >= 100.0 -> String.format(Locale.US, "%.1f", shown)
                else -> String.format(Locale.US, "%.2f", shown)
            }
            Text(
                text = formatted,
                style = MaterialTheme.typography.displayMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1.2).sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .border(1.2.dp, activeColor, CircleShape)
                        .background(activeColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (phase) {
                            TestPhase.UPLOAD -> Icons.Rounded.ArrowUpward
                            TestPhase.DOWNLOAD -> Icons.Rounded.ArrowDownward
                            else -> Icons.Rounded.Bolt
                        },
                        contentDescription = null,
                        tint = activeColor,
                        modifier = Modifier.size(12.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = unitText,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
