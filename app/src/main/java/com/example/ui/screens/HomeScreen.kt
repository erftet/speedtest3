package com.example.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VideoCall
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.i18n.LocalStrings
import com.example.model.AppPreferences
import com.example.model.LiveTestState
import com.example.model.NetworkTelemetry
import com.example.model.QualityCategoryScore
import com.example.model.QualityEvaluation
import com.example.model.QualityTier
import com.example.model.ServerStatus
import com.example.model.SpeedSample
import com.example.model.SpeedServer
import com.example.model.SpeedUnit
import com.example.model.TestPhase
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.SpeedometerGauge
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLiquidGlass
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    liveState: LiveTestState,
    activeServer: SpeedServer?,
    telemetry: NetworkTelemetry,
    qualityEvaluation: QualityEvaluation?,
    preferences: AppPreferences,
    isVerifyingServers: Boolean,
    isFindingProvider: Boolean,
    isFindingServer: Boolean,
    tiltOffset: Offset,
    onStartOrStopTest: () -> Unit,
    onOpenServers: () -> Unit,
    onSelectNearestServer: () -> Unit
) {
    val strings = LocalStrings.current
    val extras = LocalLiquidGlass.current
    val scrollState = rememberScrollState()

    val isRunning = liveState.phase == TestPhase.VERIFYING_SERVER ||
        liveState.phase == TestPhase.DNS_CHECK ||
        liveState.phase == TestPhase.PING_JITTER ||
        liveState.phase == TestPhase.DOWNLOAD ||
        liveState.phase == TestPhase.UPLOAD

    val phaseText = when (liveState.phase) {
        TestPhase.IDLE -> strings.phaseIdle
        TestPhase.VERIFYING_SERVER -> strings.phaseVerifyingServer
        TestPhase.DNS_CHECK -> strings.phaseDnsCheck
        TestPhase.PING_JITTER -> strings.phasePingJitter
        TestPhase.DOWNLOAD -> strings.phaseDownload
        TestPhase.UPLOAD -> strings.phaseUpload
        TestPhase.COMPLETE -> strings.phaseComplete
        TestPhase.CANCELLED -> strings.phaseCancelled
        TestPhase.ERROR -> liveState.errorMessage ?: strings.phaseError
    }

    val offlineOrFindingProvider = !telemetry.isConnected || !telemetry.isValidatedInternet || isFindingProvider
    val offlineOrFindingServer = !telemetry.isConnected || !telemetry.isValidatedInternet ||
        isFindingServer || activeServer == null || activeServer.status == ServerStatus.CHECKING

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Top Twin Outlined Liquid Glass Boxes: Download & Upload
            // Locked as "—" while each phase runs; reveals the final result right when that phase completes!
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HeroThroughputBox(
                    title = strings.downloadLabel,
                    mbps = if (liveState.downloadCompleted || liveState.phase == TestPhase.COMPLETE ||
                        (liveState.phase == TestPhase.IDLE && liveState.downloadMbps > 0.0)
                    ) {
                        liveState.downloadMbps
                    } else {
                        0.0
                    },
                    isMeasuring = liveState.phase == TestPhase.DOWNLOAD,
                    unit = preferences.speedUnit,
                    icon = Icons.Rounded.ArrowDownward,
                    accent = extras.palette.downloadGlow,
                    tiltOffset = tiltOffset,
                    modifier = Modifier.weight(1f)
                )
                HeroThroughputBox(
                    title = strings.uploadLabel,
                    mbps = if (liveState.uploadCompleted || liveState.phase == TestPhase.COMPLETE ||
                        (liveState.phase == TestPhase.IDLE && liveState.uploadMbps > 0.0)
                    ) {
                        liveState.uploadMbps
                    } else {
                        0.0
                    },
                    isMeasuring = liveState.phase == TestPhase.UPLOAD,
                    unit = preferences.speedUnit,
                    icon = Icons.Rounded.ArrowUpward,
                    accent = extras.palette.uploadGlow,
                    tiltOffset = tiltOffset,
                    modifier = Modifier.weight(1f)
                )
            }

            // 2. Compact Telemetry Strip: Ping + DL Loaded + UL Loaded + Jitter
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LatencyInlineChip(
                    label = "${strings.pingLabel} ms",
                    icon = Icons.Rounded.Bolt,
                    iconTint = StatusAmber,
                    value = formatCompactMs(liveState.pingMs)
                )
                LatencyInlineChip(
                    label = null,
                    icon = Icons.Rounded.SwapHoriz,
                    iconTint = extras.palette.downloadGlow,
                    value = formatCompactMs(liveState.downloadLoadedLatencyMs)
                )
                LatencyInlineChip(
                    label = null,
                    icon = Icons.Rounded.SwapHoriz,
                    iconTint = extras.palette.uploadGlow,
                    value = formatCompactMs(liveState.uploadLoadedLatencyMs)
                )
                LatencyInlineChip(
                    label = "${strings.jitterLabel} ms",
                    icon = Icons.Rounded.Waves,
                    iconTint = extras.palette.secondary,
                    value = formatCompactMs(liveState.jitterMs)
                )
            }

            // 3. Four Activity Quality Icons + 5-Dot Score Meters
            val evalToUse = if (liveState.phase == TestPhase.COMPLETE || liveState.phase == TestPhase.IDLE) {
                qualityEvaluation
            } else {
                null
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActivityDotBadge(
                    icon = Icons.Rounded.Language,
                    contentDesc = strings.qualityBrowsing,
                    scorePercent = evalToUse?.browsing?.scorePercent,
                    activeColor = extras.palette.primary
                )
                ActivityDotBadge(
                    icon = Icons.Rounded.SportsEsports,
                    contentDesc = strings.qualityGaming,
                    scorePercent = evalToUse?.gaming?.scorePercent,
                    activeColor = extras.palette.downloadGlow
                )
                ActivityDotBadge(
                    icon = Icons.Rounded.Movie,
                    contentDesc = strings.qualityStreaming,
                    scorePercent = evalToUse?.streaming?.scorePercent,
                    activeColor = extras.palette.secondary
                )
                ActivityDotBadge(
                    icon = Icons.Rounded.VideoCall,
                    contentDesc = strings.qualityVideoCalls,
                    scorePercent = evalToUse?.videoCalls?.scorePercent,
                    activeColor = extras.palette.uploadGlow
                )
            }

            // Failover / Error Notice
            AnimatedVisibility(
                visible = liveState.failoverNotice != null || liveState.phase == TestPhase.ERROR,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                val isErr = liveState.phase == TestPhase.ERROR
                LiquidGlassCard(
                    shape = RoundedCornerShape(18.dp),
                    accentTint = if (isErr) StatusRed else StatusAmber,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = if (isErr) StatusRed else StatusAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isErr) (liveState.errorMessage ?: strings.phaseError)
                            else (liveState.failoverNotice ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // 4. Centerpiece Speedometer Dial with Tapered Needle & Action Pill
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(extras.palette.primary.copy(alpha = 0.14f))
                        .border(1.dp, extras.palette.primary.copy(alpha = 0.24f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = when (liveState.phase) {
                            TestPhase.COMPLETE -> Icons.Rounded.CheckCircle
                            TestPhase.ERROR -> Icons.Rounded.Warning
                            else -> Icons.Rounded.Speed
                        },
                        contentDescription = null,
                        tint = extras.palette.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = phaseText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (isRunning) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { liveState.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50)),
                        color = extras.palette.secondary,
                        trackColor = extras.palette.primary.copy(alpha = 0.18f)
                    )
                }

                val gaugeSamples = when (liveState.phase) {
                    TestPhase.UPLOAD -> liveState.uploadSamples
                    else -> liveState.downloadSamples
                }

                SpeedometerGauge(
                    speedMbps = liveState.currentSpeedMbps,
                    phase = liveState.phase,
                    gaugeStyle = preferences.gaugeStyle,
                    speedUnit = preferences.speedUnit,
                    samples = gaugeSamples
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Crisp Liquid Glass GO / STOP / AGAIN pill button
                val buttonAccent by animateColorAsState(
                    targetValue = if (isRunning) StatusRed else extras.palette.primary,
                    animationSpec = tween(250),
                    label = "go_btn_accent"
                )
                LiquidGlassButton(
                    onClick = onStartOrStopTest,
                    shape = RoundedCornerShape(50),
                    filled = true,
                    accentColor = buttonAccent,
                    contentPadding = PaddingValues(horizontal = 32.dp, vertical = 12.dp),
                    modifier = Modifier.testTag("go_speedtest_button")
                ) {
                    val label = when {
                        isRunning -> strings.stopButton
                        liveState.phase == TestPhase.COMPLETE -> strings.testAgainButton
                        else -> strings.goButton
                    }
                    val tint = if (isRunning) Color.White else Color(0xFF040B16)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = when {
                                isRunning -> Icons.Rounded.Stop
                                liveState.phase == TestPhase.COMPLETE -> Icons.Rounded.Refresh
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = label,
                            tint = tint,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = tint
                        )
                    }
                }
            }

            // 5. Bottom ISP / Device + Server / City Footer
            // Shows "Finding provider" & "Finding server" spinners continuously when offline or switching networks!
            LiquidGlassCard(
                shape = RoundedCornerShape(22.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                tiltOffset = tiltOffset,
                modifier = Modifier.fillMaxWidth().testTag("active_server_card")
            ) {
                if (offlineOrFindingProvider || offlineOrFindingServer) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Row 1: Finding provider (spinner) OR resolved ISP
                        if (offlineOrFindingProvider) {
                            FindingSpinnerRow(label = strings.findingProvider)
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Smartphone,
                                    contentDescription = telemetry.connectionType,
                                    tint = extras.palette.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "${telemetry.isp ?: telemetry.connectionType} • ${Build.MODEL}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        // Row 2: Finding server (spinner) OR resolved Server
                        if (offlineOrFindingServer) {
                            FindingSpinnerRow(label = strings.findingServer)
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isRunning, onClick = onOpenServers)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Storage,
                                    contentDescription = strings.activeServerLabel,
                                    tint = extras.palette.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "${activeServer?.name} • ${activeServer?.city} (${activeServer?.pingMs ?: "--"} ms)",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Left: ISP & Device Model
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = telemetry.isp ?: telemetry.connectionType,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${Build.MODEL} • ${telemetry.connectionType}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(1.dp, extras.palette.primary.copy(alpha = 0.25f), RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Smartphone,
                                        contentDescription = telemetry.connectionType,
                                        tint = extras.palette.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            // Right: Selected Server & City
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = !isRunning, onClick = onOpenServers)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(1.dp, extras.palette.secondary.copy(alpha = 0.28f), RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Storage,
                                        contentDescription = strings.activeServerLabel,
                                        tint = extras.palette.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeServer?.name ?: strings.noVerifiedServerMsg,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val locLine = if (activeServer != null) {
                                        val pingPart = activeServer.pingMs?.let { " • ${it} ms" } ?: when (activeServer.status) {
                                            ServerStatus.CHECKING -> " • ${strings.statusChecking}"
                                            ServerStatus.UNAVAILABLE -> " • ${strings.statusUnavailable}"
                                            else -> ""
                                        }
                                        "${activeServer.city}$pingPart"
                                    } else strings.changeServer
                                    Text(
                                        text = locLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (!isRunning) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LiquidGlassButton(
                                    onClick = onSelectNearestServer,
                                    enabled = !isVerifyingServers,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f).testTag("home_auto_nearest_button")
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.MyLocation,
                                            contentDescription = null,
                                            tint = extras.palette.primary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = if (isVerifyingServers) strings.verifyingNow else strings.pickNearestServer,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                LiquidGlassButton(
                                    onClick = onOpenServers,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(0.8f)
                                ) {
                                    Text(
                                        text = strings.changeServer,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Extended Live Waveform
            if (liveState.downloadSamples.size >= 2 || liveState.uploadSamples.size >= 2) {
                LiquidGlassCard(
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(16.dp),
                    tiltOffset = tiltOffset,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.liveThroughputTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = formatBytesCompact(liveState.bytesTransferred),
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = extras.palette.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        DualThroughputChart(
                            downloadSamples = liveState.downloadSamples,
                            uploadSamples = liveState.uploadSamples,
                            dlColor = extras.palette.downloadGlow,
                            ulColor = extras.palette.uploadGlow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(112.dp)
                        )
                    }
                }
            }

            // 7. Advanced Diagnostics: Latency, Bufferbloat Grade, Stability & Data Used
            LiquidGlassCard(
                shape = RoundedCornerShape(24.dp),
                contentPadding = PaddingValues(16.dp),
                tiltOffset = tiltOffset,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        LatencyColumn(strings.idleLatencyLabel, formatMs(liveState.idleLatencyMs))
                        LatencyColumn(strings.packetLossLabel, String.format(Locale.US, "%.1f %%", liveState.packetLossPercent))
                        LatencyColumn(strings.dlLoadedLabel, formatMs(liveState.downloadLoadedLatencyMs))
                        LatencyColumn(strings.dnsResponseLabel, formatMs(liveState.dnsResponseMs))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        LatencyColumn(strings.bufferbloatLabel, liveState.bufferbloatGrade)
                        LatencyColumn(
                            strings.stabilityLabel,
                            if (liveState.stabilityScorePercent > 0) "${liveState.stabilityScorePercent}%" else "--"
                        )
                        LatencyColumn(strings.dataUsedLabel, formatBytesCompact(liveState.bytesTransferred))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(extras.palette.primary.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = extras.palette.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = strings.dnsSeparateNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (qualityEvaluation != null) {
                SmartQualityCard(
                    evaluation = qualityEvaluation,
                    tiltOffset = tiltOffset
                )
            }

            Spacer(modifier = Modifier.height(116.dp))
        }
    }
}

@Composable
private fun FindingSpinnerRow(label: String) {
    val extras = LocalLiquidGlass.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.dp,
            color = extras.palette.primary,
            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun HeroThroughputBox(
    title: String,
    mbps: Double,
    isMeasuring: Boolean,
    unit: SpeedUnit,
    icon: ImageVector,
    accent: Color,
    tiltOffset: Offset,
    modifier: Modifier = Modifier
) {
    val valNum = if (unit == SpeedUnit.MB_PER_SEC) mbps / 8.0 else mbps
    val unitStr = if (unit == SpeedUnit.MB_PER_SEC) "MB/s" else "Mbps"

    LiquidGlassCard(
        shape = RoundedCornerShape(18.dp),
        accentTint = accent,
        tiltOffset = tiltOffset,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .border(1.2.dp, accent, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = title,
                            tint = accent,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
                if (isMeasuring) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 1.8.dp,
                        color = accent
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (mbps <= 0.0) "—" else String.format(Locale.US, "%.1f", valNum),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 34.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = unitStr,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun LatencyInlineChip(
    label: String?,
    icon: ImageVector,
    iconTint: Color,
    value: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (label != null) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(1.dp, iconTint.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(11.dp)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ActivityDotBadge(
    icon: ImageVector,
    contentDesc: String,
    scorePercent: Int?,
    activeColor: Color
) {
    val isDark = LocalLiquidGlass.current.isDark
    val filledDots = if (scorePercent != null) ((scorePercent / 20.0).roundToInt()).coerceIn(1, 5) else 0
    val inactiveTint = if (isDark) Color.White.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.25f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp, 34.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(
                    width = 1.dp,
                    color = if (scorePercent != null) activeColor.copy(alpha = 0.50f) else inactiveTint,
                    shape = RoundedCornerShape(10.dp)
                )
                .background(
                    if (scorePercent != null) activeColor.copy(alpha = 0.10f)
                    else Color.Transparent
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = if (scorePercent != null) activeColor else inactiveTint.copy(alpha = 0.65f),
                modifier = Modifier.size(20.dp)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (dot in 1..5) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            if (dot <= filledDots) activeColor else inactiveTint
                        )
                )
            }
        }
    }
}

@Composable
private fun LatencyColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DualThroughputChart(
    downloadSamples: List<SpeedSample>,
    uploadSamples: List<SpeedSample>,
    dlColor: Color,
    ulColor: Color,
    modifier: Modifier = Modifier
) {
    val isDark = LocalLiquidGlass.current.isDark
    val path = remember { Path() }
    val fill = remember { Path() }

    Canvas(modifier = modifier) {
        val allMax = maxOf(
            downloadSamples.maxOfOrNull { it.speedMbps } ?: 1.0,
            uploadSamples.maxOfOrNull { it.speedMbps } ?: 1.0,
            1.0
        )

        val gridColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
        for (i in 1..3) {
            val y = size.height * (i / 4f)
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f)
        }

        fun drawSeries(samples: List<SpeedSample>, color: Color) {
            if (samples.size < 2) return
            path.reset()
            fill.reset()
            val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
            samples.forEachIndexed { idx, s ->
                val x = idx * stepX
                val y = size.height - ((s.speedMbps / allMax).toFloat() * size.height * 0.88f) - size.height * 0.06f
                if (idx == 0) {
                    path.moveTo(x, y)
                    fill.moveTo(x, size.height)
                    fill.lineTo(x, y)
                } else {
                    path.lineTo(x, y)
                    fill.lineTo(x, y)
                }
            }
            fill.lineTo(size.width, size.height)
            fill.close()
            drawPath(
                path = fill,
                brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.25f), Color.Transparent))
            )
            drawPath(path = path, color = color, style = Stroke(width = 4f, cap = StrokeCap.Round))
        }

        drawSeries(downloadSamples, dlColor)
        drawSeries(uploadSamples, ulColor)
    }
}

@Composable
fun SmartQualityCard(
    evaluation: QualityEvaluation,
    tiltOffset: Offset
) {
    val strings = LocalStrings.current
    val extras = LocalLiquidGlass.current

    LiquidGlassCard(
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(16.dp),
        tiltOffset = tiltOffset,
        modifier = Modifier.fillMaxWidth().testTag("quality_evaluation_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.NetworkCheck,
                        contentDescription = null,
                        tint = extras.palette.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.qualityTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                QualityBadge(tier = evaluation.overallTier, score = evaluation.overallScore)
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QualityItemTile(
                        title = strings.qualityGaming,
                        category = evaluation.gaming,
                        icon = Icons.Rounded.SportsEsports,
                        modifier = Modifier.weight(1f)
                    )
                    QualityItemTile(
                        title = strings.qualityStreaming,
                        category = evaluation.streaming,
                        icon = Icons.Rounded.Movie,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QualityItemTile(
                        title = strings.qualityVideoCalls,
                        category = evaluation.videoCalls,
                        icon = Icons.Rounded.VideoCall,
                        modifier = Modifier.weight(1f)
                    )
                    QualityItemTile(
                        title = strings.qualityBrowsing,
                        category = evaluation.browsing,
                        icon = Icons.Rounded.Language,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Real-world Workload Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(extras.palette.secondary.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${strings.workloadStreams4k}: ${evaluation.max4kStreams}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${strings.bufferbloatLabel}: ${evaluation.bufferbloatGrade}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = extras.palette.primary
                )
                val etaStr = if (evaluation.oneGbEtaSeconds > 0) formatEta(evaluation.oneGbEtaSeconds) else "--"
                Text(
                    text = "1GB: $etaStr",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = strings.qualityDisclaimer,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QualityItemTile(
    title: String,
    category: QualityCategoryScore,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    val tierColor = colorForTier(category.tier)
    val isDark = LocalLiquidGlass.current.isDark
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f))
            .border(1.dp, tierColor.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = title, tint = tierColor, modifier = Modifier.size(18.dp))
            Text(
                text = "${category.scorePercent}%",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                color = tierColor
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = category.detailHint,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QualityBadge(tier: QualityTier, score: Int) {
    val strings = LocalStrings.current
    val color = colorForTier(tier)
    val label = when (tier) {
        QualityTier.EXCELLENT -> strings.qualityExcellent
        QualityTier.GOOD -> strings.qualityGood
        QualityTier.FAIR -> strings.qualityFair
        QualityTier.POOR -> strings.qualityPoor
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.18f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = "$label • $score%",
            style = MaterialTheme.typography.labelMedium,
            color = color
        )
    }
}

private fun colorForTier(tier: QualityTier): Color = when (tier) {
    QualityTier.EXCELLENT -> StatusGreen
    QualityTier.GOOD -> Color(0xFF38BDF8)
    QualityTier.FAIR -> StatusAmber
    QualityTier.POOR -> StatusRed
}

private fun formatMs(ms: Double): String =
    if (ms <= 0.0) "--" else String.format(Locale.US, "%.1f ms", ms)

private fun formatCompactMs(ms: Double): String =
    if (ms <= 0.0) "--" else if (ms >= 10.0) "${ms.roundToInt()}" else String.format(Locale.US, "%.1f", ms)

internal fun formatBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) String.format(Locale.US, "%.2f GB", mb / 1024.0)
    else String.format(Locale.US, "%.1f MB", mb)
}

private fun formatEta(seconds: Int): String = when {
    seconds >= 60 -> "${seconds / 60}m ${seconds % 60}s"
    else -> "${seconds}s"
}
