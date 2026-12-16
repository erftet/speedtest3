package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.i18n.LocalStrings
import com.example.sensors.rememberTiltOffset
import com.example.ui.components.AnimatedSplashOverlay
import com.example.ui.components.LiquidBackground
import com.example.ui.components.LocalTiltOffsetProvider
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NetworkInfoScreen
import com.example.ui.screens.ResultsScreen
import com.example.ui.screens.ServersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LocalLiquidGlass
import com.example.ui.theme.SpeedTestLiquidGlassTheme
import com.example.viewmodel.SpeedTestViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

object Routes {
    const val HOME = "home"
    const val RESULTS = "results"
    const val SERVERS = "servers"
    const val NETWORK = "network"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
}

private fun routeOrder(route: String?): Int = when (route) {
    Routes.HOME -> 0
    Routes.RESULTS -> 1
    Routes.SERVERS -> 2
    Routes.NETWORK -> 3
    Routes.SETTINGS -> 4
    Routes.ABOUT -> 5
    else -> 0
}

private data class NavDestinationItem(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val labelProvider: @Composable () -> String
)

@Composable
fun SpeedTestApp(viewModel: SpeedTestViewModel = viewModel()) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val liveState by viewModel.liveTestState.collectAsStateWithLifecycle()
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val activeServer by viewModel.activeServer.collectAsStateWithLifecycle()
    val isVerifyingServers by viewModel.isVerifyingServers.collectAsStateWithLifecycle()
    val isFindingProvider by viewModel.isFindingProvider.collectAsStateWithLifecycle()
    val isFindingServer by viewModel.isFindingServer.collectAsStateWithLifecycle()
    val results by viewModel.testResults.collectAsStateWithLifecycle()
    val telemetry by viewModel.networkTelemetry.collectAsStateWithLifecycle()
    val dnsBenchmark by viewModel.dnsBenchmark.collectAsStateWithLifecycle()
    val livePingState by viewModel.livePingState.collectAsStateWithLifecycle()
    val portProbes by viewModel.portProbes.collectAsStateWithLifecycle()
    val qualityEval by viewModel.qualityEvaluation.collectAsStateWithLifecycle()
    val vpnPeers by viewModel.vpnPeers.collectAsStateWithLifecycle()

    var showSplash by rememberSaveable { mutableStateOf(true) }

    SpeedTestLiquidGlassTheme(
        themeMode = preferences.themeMode,
        accentPalette = preferences.accentPalette,
        language = preferences.language,
        glassEffectsEnabled = preferences.glassEffectsEnabled,
        animationsEnabled = preferences.animationsEnabled,
        tiltReflectionEnabled = preferences.tiltReflectionEnabled
    ) {
        val strings = LocalStrings.current
        val extras = LocalLiquidGlass.current
        val context = LocalContext.current
        val haptic = LocalHapticFeedback.current
        val density = LocalDensity.current
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

        var currentRoute by rememberSaveable { mutableStateOf(Routes.HOME) }
        var previousRoute by rememberSaveable { mutableStateOf(Routes.HOME) }
        var visitedRoutes by remember { mutableStateOf(setOf(Routes.HOME)) }

        val tiltState = rememberTiltOffset(
            enabled = preferences.tiltReflectionEnabled && preferences.animationsEnabled
        )

        val destinations = listOf(
            NavDestinationItem(Routes.HOME, Icons.Rounded.Speed, Icons.Outlined.Speed) { strings.navHome },
            NavDestinationItem(Routes.RESULTS, Icons.Rounded.History, Icons.Outlined.History) { strings.navResults },
            NavDestinationItem(Routes.SERVERS, Icons.Rounded.Dns, Icons.Outlined.Dns) { strings.navServers },
            NavDestinationItem(Routes.NETWORK, Icons.Rounded.Wifi, Icons.Outlined.Wifi) { strings.navNetwork },
            NavDestinationItem(Routes.SETTINGS, Icons.Rounded.Settings, Icons.Outlined.Settings) { strings.navSettings },
            NavDestinationItem(Routes.ABOUT, Icons.Rounded.Info, Icons.Outlined.Info) { strings.navAbout }
        )

        fun navigateTo(route: String) {
            if (currentRoute == route) return
            if (preferences.hapticsEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            previousRoute = currentRoute
            currentRoute = route
            if (route !in visitedRoutes) {
                visitedRoutes = visitedRoutes + route
            }
        }

        BackHandler(enabled = currentRoute != Routes.HOME && !showSplash) {
            navigateTo(Routes.HOME)
        }

        val forwardDirection = if (routeOrder(currentRoute) >= routeOrder(previousRoute)) 1f else -1f
        val rtlAdjustedDir = if (isRtl) -forwardDirection else forwardDirection

        CompositionLocalProvider(LocalTiltOffsetProvider provides { tiltState.value }) {
            Box(modifier = Modifier.fillMaxSize()) {
                LiquidBackground {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isWideScreen = maxWidth >= 600.dp

                        Row(modifier = Modifier.fillMaxSize()) {
                            if (isWideScreen) {
                                NavigationRail(
                                    containerColor = if (extras.isDark) Color(0xFF081224).copy(alpha = 0.72f)
                                    else Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.fillMaxHeight()
                                ) {
                                    destinations.forEach { dest ->
                                        val selected = currentRoute == dest.route
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { navigateTo(dest.route) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = dest.labelProvider()
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = dest.labelProvider(),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            modifier = Modifier.testTag("nav_${dest.route}")
                                        )
                                    }
                                }
                            }

                            Scaffold(
                                containerColor = Color.Transparent,
                                contentWindowInsets = WindowInsets.safeDrawing,
                                modifier = Modifier.weight(1f)
                            ) { innerPadding ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(
                                            top = innerPadding.calculateTopPadding(),
                                            bottom = innerPadding.calculateBottomPadding()
                                        )
                                ) {
                                    destinations.forEach { dest ->
                                        val route = dest.route
                                        if (route !in visitedRoutes) return@forEach

                                        key(route) {
                                            val isSelected = currentRoute == route
                                            val animAlpha by animateFloatAsState(
                                                targetValue = if (isSelected) 1f else 0f,
                                                animationSpec = if (preferences.animationsEnabled) {
                                                    tween(durationMillis = 190, easing = FastOutSlowInEasing)
                                                } else {
                                                    tween(0)
                                                },
                                                label = "tab_alpha_$route"
                                            )
                                            val animShift by animateFloatAsState(
                                                targetValue = when {
                                                    isSelected -> 0f
                                                    routeOrder(route) < routeOrder(currentRoute) -> -rtlAdjustedDir
                                                    else -> rtlAdjustedDir
                                                },
                                                animationSpec = if (preferences.animationsEnabled) {
                                                    tween(durationMillis = 210, easing = FastOutSlowInEasing)
                                                } else {
                                                    tween(0)
                                                },
                                                label = "tab_shift_$route"
                                            )

                                            val isHiddenSettled = !isSelected && animAlpha <= 0.005f
                                            val slidePx = 28f * density.density

                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .zIndex(if (isSelected) 1f else 0f)
                                                    .layout { measurable, constraints ->
                                                        if (isHiddenSettled) {
                                                            layout(0, 0) {}
                                                        } else {
                                                            val placeable = measurable.measure(constraints)
                                                            layout(placeable.width, placeable.height) {
                                                                placeable.place(0, 0)
                                                            }
                                                        }
                                                    }
                                                    .then(
                                                        if (!isSelected) Modifier.clearAndSetSemantics {}
                                                        else Modifier
                                                    )
                                                    .graphicsLayer {
                                                        alpha = animAlpha
                                                        if (preferences.animationsEnabled) {
                                                            translationX = animShift * slidePx
                                                            val s = 0.975f + (animAlpha * 0.025f)
                                                            scaleX = s
                                                            scaleY = s
                                                        }
                                                    }
                                            ) {
                                                when (route) {
                                                    Routes.HOME -> HomeScreen(
                                                        liveState = liveState,
                                                        activeServer = activeServer,
                                                        telemetry = telemetry,
                                                        qualityEvaluation = qualityEval,
                                                        preferences = preferences,
                                                        isVerifyingServers = isVerifyingServers,
                                                        isFindingProvider = isFindingProvider,
                                                        isFindingServer = isFindingServer,
                                                        tiltOffset = Offset.Zero,
                                                        onStartOrStopTest = {
                                                            if (preferences.hapticsEnabled) {
                                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            }
                                                            viewModel.startOrStopTest()
                                                        },
                                                        onOpenServers = { navigateTo(Routes.SERVERS) },
                                                        onSelectNearestServer = viewModel::selectNearestServer
                                                    )
                                                    Routes.RESULTS -> ResultsScreen(
                                                        results = results,
                                                        speedUnit = preferences.speedUnit,
                                                        lifetimeBytesTested = preferences.lifetimeBytesTested,
                                                        tiltOffset = Offset.Zero,
                                                        onDeleteResult = viewModel::deleteTestResult,
                                                        onClearAll = viewModel::clearAllResults,
                                                        onExportCsv = { viewModel.exportCsv(context) },
                                                        onExportJson = { viewModel.exportJson(context) },
                                                        onShareImage = { res -> viewModel.shareResultCard(context, res) },
                                                        onShareText = { res -> viewModel.shareResultText(context, res) }
                                                    )
                                                    Routes.SERVERS -> ServersScreen(
                                                        servers = servers,
                                                        vpnPeers = vpnPeers,
                                                        activeServer = activeServer,
                                                        favoriteServerIds = preferences.favoriteServerIds,
                                                        autoSelectBest = preferences.autoSelectBestServer,
                                                        isVerifying = isVerifyingServers,
                                                        tiltOffset = Offset.Zero,
                                                        onToggleAutoBest = viewModel::setAutoSelectServer,
                                                        onVerifyAll = { viewModel.verifyAllServers(discoverRemote = true) },
                                                        onSelectNearest = viewModel::selectNearestServer,
                                                        onProbeVpnPeers = viewModel::probeWireGuardPeers,
                                                        onSelectServer = { srv ->
                                                            viewModel.selectServer(srv)
                                                            navigateTo(Routes.HOME)
                                                        },
                                                        onToggleFavorite = viewModel::toggleFavoriteServer,
                                                        onDeleteCustomServer = viewModel::deleteCustomServer,
                                                        onAddCustomServer = viewModel::addAndVerifyCustomServer
                                                    )
                                                    Routes.NETWORK -> NetworkInfoScreen(
                                                        telemetry = telemetry,
                                                        dnsBenchmark = dnsBenchmark,
                                                        livePingState = livePingState,
                                                        portProbes = portProbes,
                                                        allowPublicIpLookup = preferences.allowPublicIpLookup,
                                                        tiltOffset = Offset.Zero,
                                                        onRefreshNetwork = viewModel::refreshNetworkInfo,
                                                        onRunDnsBenchmark = viewModel::runIndependentDnsBenchmark,
                                                        onToggleLivePing = { viewModel.startOrStopLivePing() },
                                                        onScanPorts = viewModel::runTcpPortScan
                                                    )
                                                    Routes.SETTINGS -> SettingsScreen(
                                                        preferences = preferences,
                                                        tiltOffset = Offset.Zero,
                                                        onLanguageChange = viewModel::setLanguage,
                                                        onSpeedUnitChange = viewModel::setSpeedUnit,
                                                        onThemeModeChange = viewModel::setThemeMode,
                                                        onAccentPaletteChange = viewModel::setAccentPalette,
                                                        onGaugeStyleChange = viewModel::setGaugeStyle,
                                                        onGlassEffectsChange = viewModel::setGlassEffects,
                                                        onAnimationsChange = viewModel::setAnimations,
                                                        onTiltReflectionChange = viewModel::setTiltReflection,
                                                        onHapticsChange = viewModel::setHapticsEnabled,
                                                        onDurationPresetChange = viewModel::setTestDurationPreset,
                                                        onAutoSelectServerChange = viewModel::setAutoSelectServer,
                                                        onAutoSaveChange = viewModel::setAutoSaveResults,
                                                        onAllowIpLookupChange = viewModel::setAllowPublicIpLookup,
                                                        onStoreIpInHistoryChange = viewModel::setStoreIpInHistory,
                                                        onClearHistory = viewModel::clearAllResults
                                                    )
                                                    Routes.ABOUT -> AboutScreen(tiltOffset = Offset.Zero)
                                                }
                                            }
                                        }
                                    }

                                    if (!isWideScreen) {
                                        LiquidGlassFloatingNavBar(
                                            destinations = destinations,
                                            currentRoute = currentRoute,
                                            animationsEnabled = preferences.animationsEnabled,
                                            hapticsEnabled = preferences.hapticsEnabled,
                                            onNavigate = ::navigateTo,
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .zIndex(20f)
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                AnimatedSplashOverlay(
                    visible = showSplash,
                    animationsEnabled = preferences.animationsEnabled,
                    onFinished = { showSplash = false }
                )
            }
        }
    }
}

@Composable
private fun LiquidGlassFloatingNavBar(
    destinations: List<NavDestinationItem>,
    currentRoute: String,
    animationsEnabled: Boolean,
    hapticsEnabled: Boolean,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val extras = LocalLiquidGlass.current
    val isDark = extras.isDark
    val haptic = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val count = destinations.size.coerceAtLeast(1)
    val selectedIndex = destinations.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }

    val targetPos = if (isDragging) dragFraction else selectedIndex.toFloat()
    val animatedPos by animateFloatAsState(
        targetValue = targetPos,
        animationSpec = if (!animationsEnabled) {
            tween(0)
        } else if (isDragging) {
            spring(dampingRatio = 0.88f, stiffness = 950f)
        } else {
            spring(dampingRatio = 0.74f, stiffness = 320f)
        },
        label = "soft_glass_pill_pos"
    )

    val travelStretch = abs(targetPos - animatedPos).coerceIn(0f, 1.4f)
    val lensLift by animateFloatAsState(
        targetValue = when {
            !animationsEnabled -> 1f
            isDragging -> 1.12f
            travelStretch > 0.05f -> 1f + (travelStretch * 0.09f)
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 380f),
        label = "soft_glass_lens_lift"
    )

    val containerBrush = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF1A2236).copy(alpha = if (extras.glassEffectsEnabled) 0.94f else 0.99f),
                Color(0xFF111726).copy(alpha = if (extras.glassEffectsEnabled) 0.96f else 0.99f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFF8FAFF).copy(alpha = if (extras.glassEffectsEnabled) 0.95f else 0.99f),
                Color(0xFFEDF2FA).copy(alpha = if (extras.glassEffectsEnabled) 0.97f else 0.99f)
            )
        )
    }

    val outerBorderBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isDark) 0.24f else 0.96f),
            Color.White.copy(alpha = if (isDark) 0.06f else 0.45f)
        )
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(36.dp),
                ambientColor = Color.Black.copy(alpha = 0.34f),
                spotColor = Color.Black.copy(alpha = 0.46f)
            )
            .clip(RoundedCornerShape(36.dp))
            .background(containerBrush)
            .border(0.95.dp, outerBorderBrush, RoundedCornerShape(36.dp))
            .pointerInput(count, isRtl, hapticsEnabled) {
                val totalPx = size.width.toFloat().coerceAtLeast(1f)
                val tabPx = totalPx / count
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                        change.consume()
                    }
                    if (dragStart != null) {
                        isDragging = true
                        val normX = if (isRtl) (totalPx - dragStart.position.x) else dragStart.position.x
                        dragFraction = ((normX / tabPx) - 0.5f).coerceIn(0f, (count - 1).toFloat())
                        if (hapticsEnabled) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }

                        val completed = horizontalDrag(dragStart.id) { change ->
                            change.consume()
                            val x = if (isRtl) (totalPx - change.position.x) else change.position.x
                            dragFraction = ((x / tabPx) - 0.5f).coerceIn(0f, (count - 1).toFloat())
                        }
                        isDragging = false
                        if (completed) {
                            val snapped = dragFraction.roundToInt().coerceIn(0, count - 1)
                            onNavigate(destinations[snapped].route)
                        }
                    }
                }
            }
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        val tabWidth = maxWidth / count
        val stretchExtraWidth = tabWidth * (travelStretch * 0.24f + if (isDragging) 0.09f else 0f)
        val dropletWidth = tabWidth + stretchExtraWidth
        val centerOffset = (tabWidth * animatedPos) - (stretchExtraWidth / 2f)
        val clampedOffset = centerOffset.coerceIn(0.dp, (maxWidth - dropletWidth).coerceAtLeast(0.dp))

        val dropletFill = if (isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF313D59).copy(alpha = if (isDragging) 0.94f else 0.88f),
                    Color(0xFF232C42).copy(alpha = if (isDragging) 0.92f else 0.84f)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White,
                    Color(0xFFF1F5FD)
                )
            )
        }

        val dropletRim = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.36f else 1f),
                Color.White.copy(alpha = if (isDark) 0.08f else 0.55f)
            )
        )

        Box(
            modifier = Modifier
                .offset(x = clampedOffset)
                .width(dropletWidth)
                .height(54.dp)
                .graphicsLayer {
                    scaleX = lensLift
                    scaleY = lensLift
                }
                .padding(1.5.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(dropletFill)
                .border(
                    width = 0.95.dp,
                    brush = dropletRim,
                    shape = RoundedCornerShape(30.dp)
                )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEachIndexed { idx, dest ->
                val activeFloat = (1f - abs(animatedPos - idx.toFloat())).coerceIn(0f, 1f)
                val selected = currentRoute == dest.route
                val label = dest.labelProvider()
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()

                val iconScale by animateFloatAsState(
                    targetValue = when {
                        isPressed && animationsEnabled -> 0.88f
                        activeFloat > 0.5f && animationsEnabled -> 1.10f
                        else -> 1f
                    },
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 450f),
                    label = "nav_icon_scale"
                )

                val targetTextColor = if (isDark) {
                    if (activeFloat > 0.45f) Color.White else Color.White.copy(alpha = 0.60f)
                } else {
                    if (activeFloat > 0.45f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                }
                val contentColor by animateColorAsState(
                    targetValue = targetTextColor,
                    animationSpec = tween(160),
                    label = "nav_item_color"
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 54.dp)
                        .clip(RoundedCornerShape(30.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onNavigate(dest.route) }
                        )
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                        .testTag("nav_${dest.route}")
                ) {
                    Icon(
                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = label,
                        tint = contentColor,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                    )
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        fontWeight = if (activeFloat > 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
