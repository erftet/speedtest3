package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.i18n.LocalStrings
import com.example.model.DnsBenchmarkResult
import com.example.model.LivePingState
import com.example.model.NetworkTelemetry
import com.example.model.PortProbeResult
import com.example.model.TransportKind
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLiquidGlass
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed

@Composable
fun NetworkInfoScreen(
    telemetry: NetworkTelemetry,
    dnsBenchmark: DnsBenchmarkResult,
    livePingState: LivePingState,
    portProbes: List<PortProbeResult>,
    allowPublicIpLookup: Boolean,
    tiltOffset: Offset,
    onRefreshNetwork: () -> Unit,
    onRunDnsBenchmark: () -> Unit,
    onToggleLivePing: () -> Unit,
    onScanPorts: () -> Unit
) {
    val strings = LocalStrings.current
    val extras = LocalLiquidGlass.current
    val scrollState = rememberScrollState()

    val statusText = when {
        telemetry.isConnected && telemetry.isValidatedInternet -> strings.connectedOnline
        telemetry.isConnected -> strings.connectedNoInternet
        else -> strings.disconnectedOffline
    }
    val statusColor = when {
        telemetry.isConnected && telemetry.isValidatedInternet -> StatusGreen
        telemetry.isConnected -> StatusAmber
        else -> StatusRed
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.networkTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                LiquidGlassButton(
                    onClick = onRefreshNetwork,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("refresh_network_button")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Refresh, contentDescription = strings.refreshNetwork, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.refreshNetwork, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // 1. Live Continuous Ping & Jitter Monitor Card
            LiquidGlassCard(
                shape = RoundedCornerShape(24.dp),
                accentTint = extras.palette.secondary,
                tiltOffset = tiltOffset,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = extras.palette.secondary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(strings.livePingTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = livePingState.targetLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extras.palette.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        LiquidGlassButton(
                            onClick = onToggleLivePing,
                            filled = true,
                            accentColor = if (livePingState.isRunning) StatusRed else extras.palette.secondary,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("live_ping_toggle_button")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (livePingState.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (livePingState.isRunning) strings.stopPingMonitor else strings.startPingMonitor,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }

                    if (livePingState.samples.isNotEmpty()) {
                        LivePingSparkline(
                            samples = livePingState.samples,
                            lineColor = extras.palette.secondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(extras.palette.secondary.copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MiniMetric("Last", livePingState.lastMs?.let { "$it ms" } ?: "--")
                        MiniMetric("Min", livePingState.minMs?.let { "$it ms" } ?: "--")
                        MiniMetric("Avg", livePingState.avgMs?.let { "$it ms" } ?: "--")
                        MiniMetric("Jitter", livePingState.jitterMs?.let { "$it ms" } ?: "--")
                        val lossPct = if (livePingState.sentCount > 0) {
                            ((livePingState.lostCount * 100.0) / livePingState.sentCount).toInt()
                        } else 0
                        MiniMetric("Loss", "$lossPct%")
                    }
                }
            }

            // 2. Multi-DNS 5-Resolver Race Benchmark Card
            LiquidGlassCard(
                shape = RoundedCornerShape(24.dp),
                accentTint = extras.palette.primary,
                tiltOffset = tiltOffset,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Dns, contentDescription = null, tint = extras.palette.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(strings.dnsBenchmarkTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = strings.dnsIndependentBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extras.palette.primary
                                )
                            }
                        }

                        LiquidGlassButton(
                            onClick = onRunDnsBenchmark,
                            filled = true,
                            enabled = !dnsBenchmark.isRunning,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("run_dns_benchmark_button")
                        ) {
                            if (dnsBenchmark.isRunning) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                            } else {
                                Text(strings.runDnsBenchmark, color = Color.White, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(extras.palette.primary.copy(alpha = 0.10f))
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("1.1.1.1 DoH", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = dnsBenchmark.responseMs?.let { "$it ms" } ?: (dnsBenchmark.error ?: "--"),
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFontFamily)
                            )
                        }
                        dnsBenchmark.minMs?.let { min ->
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Min / Max", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = "$min / ${dnsBenchmark.maxMs ?: min} ms",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily)
                                )
                            }
                        }
                    }

                    if (dnsBenchmark.multiResolverResults.isNotEmpty()) {
                        Text(
                            text = strings.dnsRaceTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        dnsBenchmark.multiResolverResults.forEachIndexed { idx, resolver ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (idx == 0 && resolver.reachable == true) StatusGreen.copy(alpha = 0.14f)
                                        else Color.White.copy(alpha = if (extras.isDark) 0.05f else 0.45f)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "#${idx + 1} ${resolver.name}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = resolver.ip,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = if (resolver.reachable == true && resolver.latencyMs != null) {
                                        "${resolver.latencyMs} ms"
                                    } else "Unreachable",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = if (idx == 0 && resolver.reachable == true) StatusGreen
                                    else if (resolver.reachable == true) MaterialTheme.colorScheme.onSurface
                                    else StatusRed
                                )
                            }
                        }
                    }

                    Text(
                        text = strings.dnsSeparateNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 3. TCP Service Port Reachability & Latency Scanner
            LiquidGlassCard(
                shape = RoundedCornerShape(24.dp),
                tiltOffset = tiltOffset,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = extras.palette.tertiary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.portScannerTitle, style = MaterialTheme.typography.titleMedium)
                        }
                        LiquidGlassButton(
                            onClick = onScanPorts,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            modifier = Modifier.testTag("scan_ports_button")
                        ) {
                            Text(strings.scanPortsButton, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    portProbes.forEach { probe ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (extras.isDark) Color.White.copy(alpha = 0.04f)
                                    else Color.Black.copy(alpha = 0.04f)
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(probe.label, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = "${probe.host}:${probe.port}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            when {
                                probe.isChecking -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                probe.reachable == true && probe.latencyMs != null -> Text(
                                    text = "${probe.latencyMs} ms",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = StatusGreen
                                )
                                probe.reachable == false -> Text(
                                    text = "Blocked",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StatusRed
                                )
                                else -> Text("--", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            // 4. Connection & Public Metadata Card
            TelemetrySectionCard(
                title = strings.connectionStatus,
                icon = Icons.Rounded.Public,
                tiltOffset = tiltOffset
            ) {
                TelemetryRow(strings.connectionStatus, statusText, valueColor = statusColor)
                TelemetryRow(strings.connectionType, telemetry.connectionType)
                TelemetryRow(strings.meteredLabel, if (telemetry.isMetered) strings.yesLabel else strings.noLabel)
                if (!allowPublicIpLookup) {
                    TelemetryRow(strings.publicIpLabel, strings.ipLookupDisabled)
                } else if (telemetry.isLoadingPublicMeta) {
                    TelemetryRow(strings.publicIpLabel, "...")
                } else {
                    TelemetryRow(strings.publicIpLabel, telemetry.publicIp ?: strings.unavailableByOs, mono = true)
                    TelemetryRow(strings.ispLabel, telemetry.isp ?: strings.unavailableByOs)
                    val loc = listOfNotNull(telemetry.city, telemetry.country).joinToString(", ")
                    TelemetryRow(
                        strings.approxLocationLabel,
                        loc.ifBlank { strings.unavailableByOs }
                    )
                }
            }

            // 5. Wi-Fi Radio Card
            if (telemetry.transportKind == TransportKind.WIFI) {
                TelemetrySectionCard(
                    title = "Wi-Fi Radio",
                    icon = Icons.Rounded.Wifi,
                    tiltOffset = tiltOffset
                ) {
                    TelemetryRow(strings.wifiBandFreq, telemetry.wifiBandLabel ?: strings.unavailableByOs)
                    val sigText = if (telemetry.wifiSignalDbm != null && telemetry.wifiSignalPercent != null) {
                        "${telemetry.wifiSignalDbm} dBm (${telemetry.wifiSignalPercent}%)"
                    } else strings.unavailableByOs
                    TelemetryRow(strings.wifiSignalStrength, sigText, mono = telemetry.wifiSignalDbm != null)
                    TelemetryRow(
                        strings.linkSpeedLabel,
                        telemetry.linkSpeedMbps?.let { "$it Mbps" } ?: strings.unavailableByOs,
                        mono = telemetry.linkSpeedMbps != null
                    )
                }
            }

            // 6. Local Routing, DNS, IPv4 / IPv6
            TelemetrySectionCard(
                title = "IP & DNS Routing",
                icon = Icons.Rounded.Router,
                tiltOffset = tiltOffset
            ) {
                TelemetryRow(
                    strings.dnsServersLabel,
                    telemetry.dnsServers.takeIf { it.isNotEmpty() }?.joinToString("\n") ?: strings.unavailableByOs,
                    mono = telemetry.dnsServers.isNotEmpty()
                )
                TelemetryRow(
                    strings.ipv4Label,
                    telemetry.ipv4Addresses.takeIf { it.isNotEmpty() }?.joinToString("\n") ?: strings.unavailableByOs,
                    mono = telemetry.ipv4Addresses.isNotEmpty()
                )
                TelemetryRow(
                    strings.ipv6Label,
                    telemetry.ipv6Addresses.takeIf { it.isNotEmpty() }?.joinToString("\n") ?: strings.unavailableByOs,
                    mono = telemetry.ipv6Addresses.isNotEmpty()
                )
            }

            Spacer(modifier = Modifier.height(116.dp))
        }
    }
}

@Composable
private fun LivePingSparkline(
    samples: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    val linePath = remember { Path() }
    val fillPath = remember { Path() }
    val isDark = LocalLiquidGlass.current.isDark

    Canvas(modifier = modifier) {
        if (samples.size < 2) return@Canvas
        val maxVal = (samples.maxOrNull() ?: 50.0).coerceAtLeast(15.0)
        val grid = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
        drawLine(grid, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), strokeWidth = 1f)

        linePath.reset()
        fillPath.reset()
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
        samples.forEachIndexed { idx, v ->
            val x = idx * stepX
            val y = size.height - ((v / maxVal).toFloat() * size.height * 0.85f) - size.height * 0.07f
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()
        drawPath(fillPath, Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)))
        drawPath(linePath, lineColor, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
    }
}

@Composable
private fun MiniMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily))
    }
}

@Composable
private fun TelemetrySectionCard(
    title: String,
    icon: ImageVector,
    tiltOffset: Offset,
    content: @Composable () -> Unit
) {
    val extras = LocalLiquidGlass.current
    LiquidGlassCard(
        shape = RoundedCornerShape(24.dp),
        tiltOffset = tiltOffset,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = extras.palette.primary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun TelemetryRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    mono: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(0.42f)
            )
            Text(
                text = value,
                style = if (mono) {
                    MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                } else {
                    MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                },
                color = valueColor,
                modifier = Modifier.weight(0.58f)
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
