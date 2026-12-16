package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.i18n.LocalStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLiquidGlass
import com.example.ui.theme.OutfitFontFamily
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pro 60fps iOS 27 / HyperOS 4 Liquid Crystal Launch Entrance featuring
 * dual orbital light rings, luminous specular prism medallion, kinetic gradient
 * "BTUTH" typography reveal, and expanding light-beam horizon bar.
 */
@Composable
fun AnimatedSplashOverlay(
    visible: Boolean,
    animationsEnabled: Boolean,
    onFinished: () -> Unit
) {
    val extras = LocalLiquidGlass.current
    val strings = LocalStrings.current

    var stageOne by remember { mutableStateOf(false) }
    var stageTwo by remember { mutableStateOf(false) }

    LaunchedEffect(visible, animationsEnabled) {
        if (!visible) return@LaunchedEffect
        if (!animationsEnabled) {
            onFinished()
            return@LaunchedEffect
        }
        stageOne = true
        delay(220)
        stageTwo = true
        delay(1650)
        onFinished()
    }

    val masterAlpha by animateFloatAsState(
        targetValue = if (stageOne) 1f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "splash_alpha"
    )
    val emblemScale by animateFloatAsState(
        targetValue = if (stageOne) 1f else 0.56f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 240f),
        label = "splash_emblem_scale"
    )
    val beamProgress by animateFloatAsState(
        targetValue = if (stageTwo) 1f else 0f,
        animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing),
        label = "splash_beam"
    )
    val shockwaveRadius by animateFloatAsState(
        targetValue = if (stageTwo) 1.85f else 0.38f,
        animationSpec = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
        label = "splash_shockwave"
    )
    val shockwaveAlpha by animateFloatAsState(
        targetValue = if (stageTwo) 0f else 0.85f,
        animationSpec = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
        label = "splash_shockwave_alpha"
    )

    val infinite = rememberInfiniteTransition(label = "splash_orbit")
    val orbitDeg by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit_deg"
    )
    val shimmerX by infinite.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "splash_shimmer"
    )

    val brandLetters = remember { listOf("B", "T", "U", "T", "H") }

    AnimatedVisibility(
        visible = visible && animationsEnabled,
        exit = fadeOut(tween(340, easing = FastOutSlowInEasing)) +
            scaleOut(targetScale = 1.06f, animationSpec = tween(340)),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF020611),
                            Color(0xFF09142B),
                            Color(0xFF030712)
                        )
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onFinished
                ),
            contentAlignment = Alignment.Center
        ) {
            // 60fps Orbital Crystal Rings, Nebula & Shockwave Pulse
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = center
                val minDim = size.minDimension

                // Deep aurora nebula
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            extras.palette.primary.copy(alpha = 0.28f * masterAlpha),
                            extras.palette.secondary.copy(alpha = 0.14f * masterAlpha),
                            Color.Transparent
                        ),
                        center = c,
                        radius = minDim * 0.65f
                    ),
                    radius = minDim * 0.65f,
                    center = c
                )

                // Expanding optical shockwave ring
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            extras.palette.primary.copy(alpha = shockwaveAlpha),
                            Color.White.copy(alpha = shockwaveAlpha * 0.9f),
                            extras.palette.secondary.copy(alpha = shockwaveAlpha),
                            extras.palette.primary.copy(alpha = shockwaveAlpha)
                        )
                    ),
                    radius = minDim * 0.28f * shockwaveRadius,
                    center = c,
                    style = Stroke(width = 3.2f)
                )

                // Counter-rotating orbital crystal arcs
                val outerR = minDim * 0.29f * emblemScale
                val innerR = minDim * 0.23f * emblemScale
                rotate(degrees = orbitDeg, pivot = c) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.35f to extras.palette.primary.copy(alpha = 0.72f * masterAlpha),
                            0.55f to Color.White.copy(alpha = 0.85f * masterAlpha),
                            1f to Color.Transparent
                        ),
                        startAngle = 0f,
                        sweepAngle = 210f,
                        useCenter = false,
                        topLeft = Offset(c.x - outerR, c.y - outerR),
                        size = androidx.compose.ui.geometry.Size(outerR * 2, outerR * 2),
                        style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                    )
                    val nodeAngle = 195.0 * (PI / 180.0)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.95f * masterAlpha),
                        radius = 5.5f,
                        center = Offset(
                            c.x + (outerR * cos(nodeAngle)).toFloat(),
                            c.y + (outerR * sin(nodeAngle)).toFloat()
                        )
                    )
                }
                rotate(degrees = -orbitDeg * 1.4f, pivot = c) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.4f to extras.palette.secondary.copy(alpha = 0.65f * masterAlpha),
                            0.85f to Color.Transparent
                        ),
                        startAngle = 45f,
                        sweepAngle = 160f,
                        useCenter = false,
                        topLeft = Offset(c.x - innerR, c.y - innerR),
                        size = androidx.compose.ui.geometry.Size(innerR * 2, innerR * 2),
                        style = Stroke(width = 2.4f, cap = StrokeCap.Round)
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .graphicsLayer {
                        alpha = masterAlpha
                    }
                    .padding(horizontal = 24.dp)
            ) {
                // Soft Liquid Glass Medallion with Prism Shimmer
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = emblemScale
                            scaleY = emblemScale
                        }
                        .size(102.dp)
                        .clip(RoundedCornerShape(30.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(
                            width = 1.4.dp,
                            brush = Brush.linearGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.78f),
                                    extras.palette.primary.copy(alpha = 0.65f),
                                    extras.palette.secondary.copy(alpha = 0.45f)
                                )
                            ),
                            shape = RoundedCornerShape(30.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_speedtest_icon),
                        contentDescription = "BTUTH",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(24.dp))
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val sx = size.width * shimmerX
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.40f),
                                    Color.Transparent
                                ),
                                start = Offset(sx - 95f, 0f),
                                end = Offset(sx + 65f, size.height)
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(30.dp))

                // Staggered Hero Kinetic Typography: "B T U T H"
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    brandLetters.forEachIndexed { index, letter ->
                        val letterProg by animateFloatAsState(
                            targetValue = if (stageOne) 1f else 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = 220f
                            ),
                            label = "btuth_l_$index"
                        )
                        val delayReveal by animateFloatAsState(
                            targetValue = if (stageOne) 1f else 0f,
                            animationSpec = tween(
                                durationMillis = 420,
                                delayMillis = 70 + index * 85,
                                easing = FastOutSlowInEasing
                            ),
                            label = "btuth_d_$index"
                        )
                        val letterColor = when (index) {
                            0, 1 -> Color(0xFFF8FAFC)
                            2 -> extras.palette.primary
                            3 -> Color(0xFFF8FAFC)
                            else -> extras.palette.secondary
                        }
                        Text(
                            text = letter,
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontFamily = OutfitFontFamily,
                                fontSize = 48.sp,
                                fontWeight = FontWeight.Black
                            ),
                            color = letterColor,
                            modifier = Modifier.graphicsLayer {
                                alpha = delayReveal
                                translationY = (1f - delayReveal) * 42f
                                val s = 0.72f + (letterProg * 0.28f)
                                scaleX = s
                                scaleY = s
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Expanding Holographic Horizon Line
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.56f * beamProgress)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    extras.palette.primary,
                                    Color.White,
                                    extras.palette.secondary,
                                    Color.Transparent
                                )
                            )
                        )
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = beamProgress
                            translationY = (1f - beamProgress) * 14f
                        }
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.09f))
                        .border(0.9.dp, extras.palette.primary.copy(alpha = 0.45f), CircleShape)
                        .padding(horizontal = 18.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = strings.appTitle.uppercase(),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        ),
                        color = Color(0xFFF1F5F9)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "@BTUTH",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = extras.palette.primary
                    )
                }
            }
        }
    }
}
