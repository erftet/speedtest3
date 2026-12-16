package com.example.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.local.SpeedTestDatabase
import com.example.data.local.SpeedTestRepository
import com.example.i18n.stringsFor
import com.example.model.AccentPalette
import com.example.model.AppLanguage
import com.example.model.AppPreferences
import com.example.model.DnsBenchmarkResult
import com.example.model.GaugeStyle
import com.example.model.LivePingState
import com.example.model.LiveTestState
import com.example.model.NetworkTelemetry
import com.example.model.PortProbeResult
import com.example.model.QualityEvaluation
import com.example.model.ServerProvider
import com.example.model.ServerStatus
import com.example.model.SpeedServer
import com.example.model.SpeedUnit
import com.example.model.TestDurationPreset
import com.example.model.TestPhase
import com.example.model.TestResult
import com.example.model.ThemeMode
import com.example.model.VpnPeerProbe
import com.example.network.DnsBenchmarkService
import com.example.network.NetworkInfoProvider
import com.example.network.QualityEvaluator
import com.example.network.ResultExporter
import com.example.network.ServerVerifier
import com.example.network.SpeedTestEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class SpeedTestViewModel(application: Application) : AndroidViewModel(application) {

    private val database = SpeedTestDatabase.getInstance(application)
    private val repository = SpeedTestRepository(database.speedTestDao())
    private val preferencesRepo = PreferencesRepository(application)
    private val serverVerifier = ServerVerifier()
    private val dnsBenchmarkService = DnsBenchmarkService()
    private val speedTestEngine = SpeedTestEngine(serverVerifier, dnsBenchmarkService)
    private val networkInfoProvider = NetworkInfoProvider(application)

    val preferences: StateFlow<AppPreferences> = preferencesRepo.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val testResults: StateFlow<List<TestResult>> = repository.testResults
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val discoveredRemoteServers = MutableStateFlow<List<SpeedServer>>(emptyList())
    private val serverStatusCache = MutableStateFlow<Map<String, SpeedServer>>(emptyMap())

    val servers: StateFlow<List<SpeedServer>> = combine(
        repository.customServers,
        discoveredRemoteServers,
        serverStatusCache
    ) { custom, remote, statusMap ->
        val allBase = repository.builtInServers() + remote + custom
        allBase.distinctBy { it.id }.map { srv ->
            statusMap[srv.id]?.let { verified ->
                srv.copy(
                    status = verified.status,
                    pingMs = verified.pingMs,
                    jitterMs = verified.jitterMs,
                    pingUrl = verified.pingUrl,
                    downloadUrl = verified.downloadUrl,
                    uploadUrl = verified.uploadUrl,
                    lastCheckedAt = verified.lastCheckedAt,
                    errorMessage = verified.errorMessage
                )
            } ?: srv
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, repository.builtInServers())

    private val _selectedServerId = MutableStateFlow<String?>(null)
    val activeServer: StateFlow<SpeedServer?> = combine(
        servers,
        _selectedServerId,
        preferences
    ) { list, manualId, prefs ->
        val available = list.filter { it.status == ServerStatus.AVAILABLE }
        when {
            manualId != null -> list.find { it.id == manualId }
            prefs.autoSelectBestServer && available.isNotEmpty() -> {
                available.minByOrNull { it.pingMs ?: Double.MAX_VALUE }
            }
            else -> list.find { it.id == prefs.defaultServerId && it.status == ServerStatus.AVAILABLE }
                ?: available.minByOrNull { it.pingMs ?: Double.MAX_VALUE }
                ?: list.find { it.id == prefs.defaultServerId }
                ?: list.firstOrNull()
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, repository.builtInServers().firstOrNull())

    private val _isVerifyingServers = MutableStateFlow(false)
    val isVerifyingServers: StateFlow<Boolean> = _isVerifyingServers.asStateFlow()

    private val _isFindingProvider = MutableStateFlow(true)
    val isFindingProvider: StateFlow<Boolean> = _isFindingProvider.asStateFlow()

    private val _isFindingServer = MutableStateFlow(true)
    val isFindingServer: StateFlow<Boolean> = _isFindingServer.asStateFlow()

    private val _liveTestState = MutableStateFlow(LiveTestState())
    val liveTestState: StateFlow<LiveTestState> = _liveTestState.asStateFlow()

    private val _networkTelemetry = MutableStateFlow(NetworkTelemetry())
    val networkTelemetry: StateFlow<NetworkTelemetry> = _networkTelemetry.asStateFlow()

    private val _dnsBenchmark = MutableStateFlow(DnsBenchmarkResult())
    val dnsBenchmark: StateFlow<DnsBenchmarkResult> = _dnsBenchmark.asStateFlow()

    private val _livePingState = MutableStateFlow(LivePingState())
    val livePingState: StateFlow<LivePingState> = _livePingState.asStateFlow()

    private val _portProbes = MutableStateFlow(
        listOf(
            PortProbeResult("https", "HTTPS Secure Web", "1.1.1.1", 443),
            PortProbeResult("dot", "DNS over TLS", "1.1.1.1", 853),
            PortProbeResult("dns", "DNS TCP Resolver", "8.8.8.8", 53),
            PortProbeResult("cf-http", "Cloudflare Edge", "speed.cloudflare.com", 443),
            PortProbeResult("tg", "Telegram Cloud", "core.telegram.org", 443)
        )
    )
    val portProbes: StateFlow<List<PortProbeResult>> = _portProbes.asStateFlow()

    private val _vpnPeers = MutableStateFlow(
        listOf(
            VpnPeerProbe(id = "wg-de", name = "Germany (WireGuard)", endpointIp = "185.226.172.100", port = 51820),
            VpnPeerProbe(id = "wg-tr", name = "Turkey (WireGuard)", endpointIp = "185.123.100.123", port = 51820),
            VpnPeerProbe(id = "wg-fi", name = "Finland (WireGuard)", endpointIp = "37.143.129.155", port = 51820)
        )
    )
    val vpnPeers: StateFlow<List<VpnPeerProbe>> = _vpnPeers.asStateFlow()

    val qualityEvaluation: StateFlow<QualityEvaluation?> = combine(
        _liveTestState,
        testResults
    ) { live, history ->
        when {
            live.phase == TestPhase.COMPLETE -> QualityEvaluator.evaluate(
                downloadMbps = live.downloadMbps,
                uploadMbps = live.uploadMbps,
                pingMs = live.pingMs,
                jitterMs = live.jitterMs,
                packetLossPercent = live.packetLossPercent,
                loadedLatencyMs = maxOf(live.downloadLoadedLatencyMs, live.uploadLoadedLatencyMs)
            )
            history.isNotEmpty() -> {
                val latest = history.first()
                QualityEvaluator.evaluate(
                    downloadMbps = latest.downloadMbps,
                    uploadMbps = latest.uploadMbps,
                    pingMs = latest.pingMs,
                    jitterMs = latest.jitterMs,
                    packetLossPercent = latest.packetLossPercent,
                    loadedLatencyMs = maxOf(latest.downloadLoadedLatencyMs, latest.uploadLoadedLatencyMs)
                )
            }
            else -> null
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private var activeTestJob: Job? = null
    private var providerLookupJob: Job? = null
    private var serverVerifyJob: Job? = null
    private var livePingJob: Job? = null
    private var lastHandledNetworkSignature: String? = null

    init {
        observeLiveNetworkTransitions()
    }

    private fun observeLiveNetworkTransitions() {
        viewModelScope.launch {
            networkInfoProvider.observeNetworkTelemetry().collect { baseTelemetry ->
                if (!baseTelemetry.isConnected || !baseTelemetry.isValidatedInternet) {
                    // Offline or captive portal: clear stale ISP/server immediately so "Finding provider" & "Finding server" spin!
                    lastHandledNetworkSignature = "offline"
                    providerLookupJob?.cancel()
                    serverVerifyJob?.cancel()
                    _isVerifyingServers.value = false
                    _isFindingProvider.value = true
                    _isFindingServer.value = true
                    _networkTelemetry.value = baseTelemetry.copy(
                        publicIp = null,
                        isp = null,
                        country = null,
                        city = null,
                        colo = null,
                        isLoadingPublicMeta = false
                    )
                    serverStatusCache.value = emptyMap()
                } else {
                    val networkSwitched = baseTelemetry.networkSignature != lastHandledNetworkSignature
                    if (networkSwitched || _networkTelemetry.value.isp == null) {
                        lastHandledNetworkSignature = baseTelemetry.networkSignature
                        handleConnectedOrSwitchedNetwork(baseTelemetry)
                    } else {
                        // Signal/link-speed update on same network: keep existing public meta cleanly
                        val current = _networkTelemetry.value
                        _networkTelemetry.value = baseTelemetry.copy(
                            publicIp = current.publicIp,
                            isp = current.isp,
                            country = current.country,
                            city = current.city,
                            colo = current.colo,
                            isLoadingPublicMeta = current.isLoadingPublicMeta,
                            publicMetaError = current.publicMetaError
                        )
                    }
                }
            }
        }
    }

    private fun handleConnectedOrSwitchedNetwork(baseTelemetry: NetworkTelemetry) {
        _isFindingProvider.value = true
        _isFindingServer.value = true

        providerLookupJob?.cancel()
        providerLookupJob = viewModelScope.launch {
            val prefs = preferences.first()
            if (prefs.allowPublicIpLookup) {
                _networkTelemetry.value = baseTelemetry.copy(isLoadingPublicMeta = true)
                val enriched = networkInfoProvider.fetchPublicMetadata(baseTelemetry)
                _networkTelemetry.value = enriched
            } else {
                _networkTelemetry.value = baseTelemetry
            }
            _isFindingProvider.value = false
        }

        verifyAllServers(discoverRemote = true, forceRestart = true)
    }

    fun refreshNetworkInfo() {
        val base = networkInfoProvider.readSystemNetworkTelemetry()
        if (!base.isConnected || !base.isValidatedInternet) {
            _isFindingProvider.value = true
            _isFindingServer.value = true
            _networkTelemetry.value = base
            return
        }
        handleConnectedOrSwitchedNetwork(base)
    }

    fun runIndependentDnsBenchmark() {
        if (_dnsBenchmark.value.isRunning) return
        viewModelScope.launch {
            _dnsBenchmark.update { it.copy(isRunning = true, error = null) }
            val primaryDeferred = async { dnsBenchmarkService.measureCloudflare1111() }
            val raceDeferred = async { dnsBenchmarkService.benchmarkAllResolvers() }
            val primary = primaryDeferred.await()
            val multi = raceDeferred.await()
            _dnsBenchmark.value = primary.copy(
                isRunning = false,
                multiResolverResults = multi
            )
        }
    }

    fun startOrStopLivePing(host: String? = null, label: String? = null) {
        if (_livePingState.value.isRunning) {
            livePingJob?.cancel()
            livePingJob = null
            _livePingState.update { it.copy(isRunning = false) }
            return
        }

        val targetHost = host ?: activeServer.value?.host?.substringBefore(":") ?: "1.1.1.1"
        val targetLabel = label ?: activeServer.value?.name ?: "1.1.1.1 (Cloudflare)"
        val targetPort = if (targetHost.contains("1.1.1.1")) 443 else {
            val rawHost = activeServer.value?.host ?: ""
            rawHost.substringAfter(":", "443").toIntOrNull() ?: 443
        }

        livePingJob = viewModelScope.launch {
            _livePingState.value = LivePingState(isRunning = true, targetLabel = targetLabel)
            val samples = mutableListOf<Double>()
            var sent = 0
            var lost = 0

            while (isActive) {
                sent++
                val ms = dnsBenchmarkService.singlePingProbe(targetHost, targetPort)
                    ?: dnsBenchmarkService.singlePingProbe(targetHost, 80)
                if (ms != null) {
                    samples.add(ms)
                    if (samples.size > 40) samples.removeAt(0)
                } else {
                    lost++
                }
                val jitter = if (samples.size >= 2) {
                    ((samples.zipWithNext { a, b -> abs(a - b) }.average()) * 10.0).roundToInt() / 10.0
                } else 0.0
                _livePingState.value = LivePingState(
                    isRunning = true,
                    targetLabel = targetLabel,
                    samples = samples.toList(),
                    sentCount = sent,
                    lostCount = lost,
                    lastMs = ms,
                    minMs = samples.minOrNull(),
                    avgMs = if (samples.isNotEmpty()) ((samples.average()) * 10.0).roundToInt() / 10.0 else null,
                    maxMs = samples.maxOrNull(),
                    jitterMs = jitter
                )
                delay(650)
            }
        }
    }

    fun runTcpPortScan() {
        viewModelScope.launch {
            _portProbes.update { list -> list.map { it.copy(isChecking = true) } }
            val probed = dnsBenchmarkService.runTcpPortScan(_portProbes.value)
            _portProbes.value = probed
        }
    }

    fun verifyAllServers(discoverRemote: Boolean = true, forceRestart: Boolean = false) {
        if (_isVerifyingServers.value && !forceRestart) return
        if (forceRestart) {
            serverVerifyJob?.cancel()
        }
        serverVerifyJob = viewModelScope.launch {
            _isVerifyingServers.value = true
            _isFindingServer.value = true
            try {
                if (discoverRemote) {
                    val discovered = serverVerifier.discoverAllRemoteServers(limitPerSource = 20)
                    if (discovered.isNotEmpty()) {
                        discoveredRemoteServers.value = discovered
                    }
                }
                val currentList = servers.value
                serverStatusCache.update { cache ->
                    cache.toMutableMap().apply {
                        currentList.forEach { put(it.id, it.copy(status = ServerStatus.CHECKING)) }
                    }
                }
                val verified = serverVerifier.verifyAllServers(currentList)
                serverStatusCache.update { cache ->
                    cache.toMutableMap().apply {
                        verified.forEach { put(it.id, it) }
                    }
                }
            } finally {
                _isVerifyingServers.value = false
                _isFindingServer.value = false
            }
        }
    }

    fun selectNearestServer() {
        serverVerifyJob?.cancel()
        serverVerifyJob = viewModelScope.launch {
            _isVerifyingServers.value = true
            _isFindingServer.value = true
            try {
                val discovered = serverVerifier.discoverAllRemoteServers(limitPerSource = 20)
                if (discovered.isNotEmpty()) {
                    discoveredRemoteServers.value = discovered
                }
                val currentList = servers.value
                serverStatusCache.update { cache ->
                    cache.toMutableMap().apply {
                        currentList.forEach { put(it.id, it.copy(status = ServerStatus.CHECKING)) }
                    }
                }
                val verified = serverVerifier.verifyAllServers(currentList)
                serverStatusCache.update { cache ->
                    cache.toMutableMap().apply {
                        verified.forEach { put(it.id, it) }
                    }
                }
                val nearest = verified
                    .filter { it.status == ServerStatus.AVAILABLE }
                    .minByOrNull { it.pingMs ?: Double.MAX_VALUE }
                if (nearest != null) {
                    _selectedServerId.value = null
                    preferencesRepo.setAutoSelectBestServer(true)
                    preferencesRepo.setDefaultServerId(nearest.id)
                }
            } finally {
                _isVerifyingServers.value = false
                _isFindingServer.value = false
            }
        }
    }

    fun probeWireGuardPeers() {
        viewModelScope.launch {
            _vpnPeers.update { list -> list.map { it.copy(isChecking = true) } }
            val current = _vpnPeers.value
            val probed = current.map { peer ->
                async { serverVerifier.probeVpnPeer(peer) }
            }.awaitAll()
            _vpnPeers.value = probed
        }
    }

    fun selectServer(server: SpeedServer) {
        if (server.status != ServerStatus.AVAILABLE) return
        _selectedServerId.value = server.id
        viewModelScope.launch {
            preferencesRepo.setAutoSelectBestServer(false)
            preferencesRepo.setDefaultServerId(server.id)
        }
    }

    fun toggleFavoriteServer(serverId: String) {
        viewModelScope.launch {
            preferencesRepo.toggleFavoriteServer(serverId)
        }
    }

    suspend fun addAndVerifyCustomServer(
        name: String,
        city: String,
        country: String,
        provider: ServerProvider,
        baseUrl: String,
        pingUrl: String,
        downloadUrl: String,
        uploadUrl: String
    ): Result<SpeedServer> {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val resolvedPing = if (provider == ServerProvider.LIBRESPEED) "$cleanBase/empty.php" else pingUrl.trim()
        val resolvedDl = if (provider == ServerProvider.LIBRESPEED) "$cleanBase/garbage.php" else downloadUrl.trim()
        val resolvedUl = if (provider == ServerProvider.LIBRESPEED) "$cleanBase/empty.php" else uploadUrl.trim()

        if (resolvedPing.isBlank() || resolvedDl.isBlank() || resolvedUl.isBlank()) {
            return Result.failure(IllegalArgumentException("Missing endpoint URLs"))
        }

        val host = runCatching { java.net.URI(resolvedPing).host ?: resolvedPing }.getOrDefault(resolvedPing)
        val candidate = SpeedServer(
            id = "custom-${System.currentTimeMillis()}",
            name = name.trim().ifBlank { host },
            country = country.trim().ifBlank { "Private" },
            city = city.trim().ifBlank { "Custom Node" },
            provider = provider,
            host = host,
            pingUrl = resolvedPing,
            downloadUrl = resolvedDl,
            uploadUrl = resolvedUl,
            isCustom = true,
            status = ServerStatus.CHECKING
        )

        val verified = serverVerifier.verifyServer(candidate)
        if (verified.status != ServerStatus.AVAILABLE) {
            return Result.failure(IllegalStateException(verified.errorMessage ?: "Verification failed"))
        }

        repository.saveCustomServer(verified)
        serverStatusCache.update { it + (verified.id to verified) }
        _selectedServerId.value = verified.id
        return Result.success(verified)
    }

    fun deleteCustomServer(serverId: String) {
        viewModelScope.launch {
            repository.deleteCustomServer(serverId)
            serverStatusCache.update { it - serverId }
            if (_selectedServerId.value == serverId) {
                _selectedServerId.value = null
            }
        }
    }

    fun startOrStopTest() {
        val phase = _liveTestState.value.phase
        if (phase == TestPhase.VERIFYING_SERVER ||
            phase == TestPhase.DNS_CHECK ||
            phase == TestPhase.PING_JITTER ||
            phase == TestPhase.DOWNLOAD ||
            phase == TestPhase.UPLOAD
        ) {
            activeTestJob?.cancel()
            activeTestJob = null
            _liveTestState.update { it.copy(phase = TestPhase.CANCELLED, progress = 0f) }
            return
        }

        val telemetryNow = networkInfoProvider.readSystemNetworkTelemetry()
        val strings = stringsFor(preferences.value.language)
        if (!telemetryNow.isConnected) {
            _isFindingProvider.value = true
            _isFindingServer.value = true
            _networkTelemetry.value = telemetryNow
            _liveTestState.value = LiveTestState(
                phase = TestPhase.ERROR,
                errorMessage = strings.disconnectedOffline
            )
            return
        }

        val currentServers = servers.value
        val available = currentServers.filter { it.status == ServerStatus.AVAILABLE }
            .sortedBy { it.pingMs ?: Double.MAX_VALUE }
        val primary = activeServer.value ?: available.firstOrNull() ?: currentServers.firstOrNull() ?: return
        val backups = (available + currentServers).distinctBy { it.id }
        val preset = preferences.value.testDurationPreset

        activeTestJob = viewModelScope.launch {
            speedTestEngine.runSpeedTest(
                preferredServer = primary,
                backupServers = backups,
                failoverLabelPrefix = strings.failoverNoticePrefix,
                durationPreset = preset
            ).collect { newState ->
                _liveTestState.value = newState
                if (newState.phase == TestPhase.COMPLETE) {
                    newState.activeServer?.let { srv ->
                        serverStatusCache.update { it + (srv.id to srv) }
                    }
                    if (newState.dnsResponseMs > 0.0) {
                        _dnsBenchmark.update {
                            it.copy(
                                responseMs = newState.dnsResponseMs,
                                timestamp = System.currentTimeMillis()
                            )
                        }
                    }
                    preferencesRepo.addLifetimeBytesTested(newState.bytesTransferred)
                    persistResultIfEnabled(newState)
                }
            }
        }
    }

    private suspend fun persistResultIfEnabled(state: LiveTestState) {
        val prefs = preferences.first()
        if (!prefs.autoSaveResults) return
        val srv = state.activeServer ?: return
        val net = _networkTelemetry.value
        val result = TestResult(
            timestamp = System.currentTimeMillis(),
            serverId = srv.id,
            serverName = srv.name,
            serverLocation = listOf(srv.city, srv.country).filter { it.isNotBlank() }.joinToString(", "),
            serverProvider = srv.provider,
            downloadMbps = state.downloadMbps,
            uploadMbps = state.uploadMbps,
            pingMs = state.pingMs,
            jitterMs = state.jitterMs,
            packetLossPercent = state.packetLossPercent,
            idleLatencyMs = state.idleLatencyMs,
            downloadLoadedLatencyMs = state.downloadLoadedLatencyMs,
            uploadLoadedLatencyMs = state.uploadLoadedLatencyMs,
            dnsResponseMs = state.dnsResponseMs,
            connectionType = net.connectionType,
            ispName = net.isp,
            publicIp = if (prefs.storeIpInHistory) net.publicIp else null
        )
        repository.saveTestResult(result)
    }

    fun deleteTestResult(id: Long) {
        viewModelScope.launch { repository.deleteTestResult(id) }
    }

    fun clearAllResults() {
        viewModelScope.launch { repository.clearAllResults() }
    }

    fun exportCsv(context: Context) {
        viewModelScope.launch {
            val list = testResults.value
            if (list.isNotEmpty()) ResultExporter.exportCsvAndShare(context, list)
        }
    }

    fun exportJson(context: Context) {
        viewModelScope.launch {
            val list = testResults.value
            if (list.isNotEmpty()) ResultExporter.exportJsonAndShare(context, list)
        }
    }

    fun shareResultCard(context: Context, result: TestResult) {
        viewModelScope.launch {
            ResultExporter.shareResultAsImage(context, result, preferences.value.speedUnit)
        }
    }

    fun shareResultText(context: Context, result: TestResult) {
        ResultExporter.shareSummaryText(context, result, preferences.value.speedUnit)
    }

    // Settings mutations
    fun setLanguage(language: AppLanguage) = viewModelScope.launch { preferencesRepo.setLanguage(language) }
    fun setSpeedUnit(unit: SpeedUnit) = viewModelScope.launch { preferencesRepo.setSpeedUnit(unit) }
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { preferencesRepo.setThemeMode(mode) }
    fun setAccentPalette(palette: AccentPalette) = viewModelScope.launch { preferencesRepo.setAccentPalette(palette) }
    fun setGaugeStyle(style: GaugeStyle) = viewModelScope.launch { preferencesRepo.setGaugeStyle(style) }
    fun setGlassEffects(enabled: Boolean) = viewModelScope.launch { preferencesRepo.setGlassEffectsEnabled(enabled) }
    fun setAnimations(enabled: Boolean) = viewModelScope.launch { preferencesRepo.setAnimationsEnabled(enabled) }
    fun setTiltReflection(enabled: Boolean) = viewModelScope.launch { preferencesRepo.setTiltReflectionEnabled(enabled) }
    fun setHapticsEnabled(enabled: Boolean) = viewModelScope.launch { preferencesRepo.setHapticsEnabled(enabled) }
    fun setTestDurationPreset(preset: TestDurationPreset) = viewModelScope.launch { preferencesRepo.setTestDurationPreset(preset) }
    fun setAutoSelectServer(enabled: Boolean) = viewModelScope.launch {
        preferencesRepo.setAutoSelectBestServer(enabled)
        if (enabled) _selectedServerId.value = null
    }
    fun setAutoSaveResults(enabled: Boolean) = viewModelScope.launch { preferencesRepo.setAutoSaveResults(enabled) }
    fun setAllowPublicIpLookup(enabled: Boolean) = viewModelScope.launch {
        preferencesRepo.setAllowPublicIpLookup(enabled)
        if (!enabled) {
            _networkTelemetry.update { it.copy(publicIp = null, isp = null, country = null, city = null, colo = null) }
            _isFindingProvider.value = false
        } else {
            refreshNetworkInfo()
        }
    }
    fun setStoreIpInHistory(enabled: Boolean) = viewModelScope.launch { preferencesRepo.setStoreIpInHistory(enabled) }
}
