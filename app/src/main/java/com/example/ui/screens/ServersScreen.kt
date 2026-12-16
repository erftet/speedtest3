package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.i18n.LocalStrings
import com.example.model.ServerProvider
import com.example.model.ServerStatus
import com.example.model.SpeedServer
import com.example.model.VpnPeerProbe
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLiquidGlass
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed
import kotlinx.coroutines.launch

private enum class ServerFilter {
    ALL, AVAILABLE, IRAQ, FAVORITES
}

@Composable
fun ServersScreen(
    servers: List<SpeedServer>,
    vpnPeers: List<VpnPeerProbe>,
    activeServer: SpeedServer?,
    favoriteServerIds: Set<String>,
    autoSelectBest: Boolean,
    isVerifying: Boolean,
    tiltOffset: Offset,
    onToggleAutoBest: (Boolean) -> Unit,
    onVerifyAll: () -> Unit,
    onSelectNearest: () -> Unit,
    onProbeVpnPeers: () -> Unit,
    onSelectServer: (SpeedServer) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onDeleteCustomServer: (String) -> Unit,
    onAddCustomServer: suspend (
        name: String,
        city: String,
        country: String,
        provider: ServerProvider,
        baseUrl: String,
        pingUrl: String,
        downloadUrl: String,
        uploadUrl: String
    ) -> Result<SpeedServer>
) {
    val strings = LocalStrings.current
    val extras = LocalLiquidGlass.current
    var showAddDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(ServerFilter.ALL) }

    if (showAddDialog) {
        AddCustomServerDialog(
            onDismiss = { showAddDialog = false },
            onSubmit = onAddCustomServer
        )
    }

    val filteredSortedServers = remember(servers, searchQuery, activeFilter, favoriteServerIds) {
        val q = searchQuery.trim()
        servers
            .filter { srv ->
                val matchesQuery = q.isEmpty() ||
                    srv.name.contains(q, ignoreCase = true) ||
                    srv.city.contains(q, ignoreCase = true) ||
                    srv.country.contains(q, ignoreCase = true) ||
                    srv.host.contains(q, ignoreCase = true)

                val matchesFilter = when (activeFilter) {
                    ServerFilter.ALL -> true
                    ServerFilter.AVAILABLE -> srv.status == ServerStatus.AVAILABLE
                    ServerFilter.IRAQ -> srv.country.contains("iraq", ignoreCase = true) ||
                        srv.city.contains("baghdad", ignoreCase = true) ||
                        srv.city.contains("erbil", ignoreCase = true) ||
                        srv.name.contains("earthlink", ignoreCase = true) ||
                        srv.name.contains("watani", ignoreCase = true) ||
                        srv.name.contains("الوطني", ignoreCase = true) ||
                        srv.name.contains("hayat", ignoreCase = true)
                    ServerFilter.FAVORITES -> srv.id in favoriteServerIds
                }
                matchesQuery && matchesFilter
            }
            .sortedWith(
                compareByDescending<SpeedServer> { it.id in favoriteServerIds }
                    .thenBy {
                        when (it.status) {
                            ServerStatus.AVAILABLE -> 0
                            ServerStatus.CHECKING -> 1
                            ServerStatus.UNCHECKED -> 2
                            ServerStatus.UNAVAILABLE -> 3
                        }
                    }
                    .thenBy { it.pingMs ?: Double.MAX_VALUE }
            )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(top = 12.dp, bottom = 118.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                Text(
                    text = strings.serversTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidGlassButton(
                        onClick = onSelectNearest,
                        enabled = !isVerifying,
                        filled = true,
                        modifier = Modifier.weight(1f).testTag("pick_nearest_server_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isVerifying) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFF040B16)
                                )
                            } else {
                                Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = Color(0xFF040B16), modifier = Modifier.size(17.dp))
                            }
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isVerifying) strings.verifyingNow else strings.pickNearestServer,
                                color = Color(0xFF040B16),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    LiquidGlassButton(
                        onClick = onVerifyAll,
                        enabled = !isVerifying,
                        modifier = Modifier.weight(1f).testTag("verify_all_servers_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = strings.verifyAllServers,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    LiquidGlassButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.weight(0.95f).testTag("add_custom_server_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = strings.addCustomServer,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Search & Filter Controls
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(strings.searchServersHint) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = activeFilter == ServerFilter.ALL,
                        onClick = { activeFilter = ServerFilter.ALL },
                        label = { Text("${strings.filterAll} (${servers.size})") }
                    )
                    FilterChip(
                        selected = activeFilter == ServerFilter.AVAILABLE,
                        onClick = { activeFilter = ServerFilter.AVAILABLE },
                        label = { Text("${strings.filterAvailable} (${servers.count { it.status == ServerStatus.AVAILABLE }})") }
                    )
                    FilterChip(
                        selected = activeFilter == ServerFilter.IRAQ,
                        onClick = { activeFilter = ServerFilter.IRAQ },
                        label = { Text(strings.filterIraq) }
                    )
                    FilterChip(
                        selected = activeFilter == ServerFilter.FAVORITES,
                        onClick = { activeFilter = ServerFilter.FAVORITES },
                        label = { Text("${strings.filterFavorites} (${favoriteServerIds.size})") }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                LiquidGlassCard(
                    shape = RoundedCornerShape(20.dp),
                    tiltOffset = tiltOffset,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.autoBestServerToggle,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Switch(
                            checked = autoSelectBest,
                            onCheckedChange = onToggleAutoBest
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = strings.serverHonestyNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(filteredSortedServers, key = { it.id }) { server ->
            val isSelected = activeServer?.id == server.id
            val isFavorite = server.id in favoriteServerIds
            val statusColor = when (server.status) {
                ServerStatus.AVAILABLE -> StatusGreen
                ServerStatus.CHECKING -> extras.palette.primary
                ServerStatus.UNCHECKED -> StatusAmber
                ServerStatus.UNAVAILABLE -> StatusRed
            }
            val statusText = when (server.status) {
                ServerStatus.AVAILABLE -> strings.statusAvailable
                ServerStatus.CHECKING -> strings.statusChecking
                ServerStatus.UNCHECKED -> strings.statusUnchecked
                ServerStatus.UNAVAILABLE -> strings.statusUnavailable
            }

            LiquidGlassCard(
                shape = RoundedCornerShape(22.dp),
                accentTint = if (isSelected) extras.palette.primary else null,
                tiltOffset = tiltOffset,
                onClick = if (server.status == ServerStatus.AVAILABLE) {
                    { onSelectServer(server) }
                } else null,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .then(
                        if (isSelected) Modifier.border(2.dp, extras.palette.primary, RoundedCornerShape(22.dp))
                        else Modifier
                    )
                    .testTag("server_item_${server.id}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(statusColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = if (isSelected) extras.palette.primary else statusColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = server.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${server.city}, ${server.country} • ${server.provider.name}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = statusColor
                                )
                                server.pingMs?.let { ping ->
                                    Text(
                                        text = "${ping} ms",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                                    )
                                }
                                if (server.isCustom) {
                                    Text(
                                        text = strings.customServerBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extras.palette.secondary
                                    )
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onToggleFavorite(server.id) }) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = "Favorite server",
                                tint = if (isFavorite) StatusAmber else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (server.isCustom) {
                            IconButton(onClick = { onDeleteCustomServer(server.id) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Delete server",
                                    tint = StatusRed
                                )
                            }
                        }
                    }
                }
            }
        }

        // WireGuard Peers Section
        item {
            LiquidGlassCard(
                shape = RoundedCornerShape(22.dp),
                tiltOffset = tiltOffset,
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = extras.palette.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.vpnPeersTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        LiquidGlassButton(
                            onClick = onProbeVpnPeers,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(strings.vpnPeerPing, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Text(
                        text = strings.vpnPeersNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    vpnPeers.forEach { peer ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (extras.isDark) Color.White.copy(alpha = 0.05f)
                                    else Color.Black.copy(alpha = 0.04f)
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = peer.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${peer.endpointIp}:${peer.port}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            when {
                                peer.isChecking -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                peer.reachable == true && peer.pingMs != null -> Text(
                                    text = "${peer.pingMs} ms",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = StatusGreen
                                )
                                peer.reachable == false -> Text(
                                    text = strings.vpnPeerUdpOnly,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusAmber
                                )
                                else -> Text(
                                    text = "UDP :${peer.port}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddCustomServerDialog(
    onDismiss: () -> Unit,
    onSubmit: suspend (
        name: String,
        city: String,
        country: String,
        provider: ServerProvider,
        baseUrl: String,
        pingUrl: String,
        downloadUrl: String,
        uploadUrl: String
    ) -> Result<SpeedServer>
) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()

    var provider by remember { mutableStateOf(ServerProvider.LIBRESPEED) }
    var name by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("https://") }
    var pingUrl by remember { mutableStateOf("https://") }
    var dlUrl by remember { mutableStateOf("https://") }
    var ulUrl by remember { mutableStateOf("https://") }
    var isSaving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(strings.serverFormTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = provider == ServerProvider.LIBRESPEED,
                        onClick = { provider = ServerProvider.LIBRESPEED },
                        label = { Text("LibreSpeed") }
                    )
                    FilterChip(
                        selected = provider == ServerProvider.CUSTOM,
                        onClick = { provider = ServerProvider.CUSTOM },
                        label = { Text("Custom HTTP") }
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.serverNameHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        label = { Text(strings.serverCityHint) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = country,
                        onValueChange = { country = it },
                        label = { Text(strings.serverCountryHint) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (provider == ServerProvider.LIBRESPEED) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text(strings.serverBaseUrlHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = pingUrl,
                        onValueChange = { pingUrl = it },
                        label = { Text(strings.serverPingUrlHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dlUrl,
                        onValueChange = { dlUrl = it },
                        label = { Text(strings.serverDownloadUrlHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ulUrl,
                        onValueChange = { ulUrl = it },
                        label = { Text(strings.serverUploadUrlHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text(
                    text = strings.serverHttpsHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                errorMsg?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StatusRed
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving,
                onClick = {
                    scope.launch {
                        isSaving = true
                        errorMsg = null
                        val res = onSubmit(name, city, country, provider, baseUrl, pingUrl, dlUrl, ulUrl)
                        isSaving = false
                        res.onSuccess { onDismiss() }
                            .onFailure { errorMsg = it.localizedMessage ?: strings.serverVerifyFailed }
                    }
                }
            ) {
                Text(if (isSaving) strings.verifyingNow else strings.serverVerifyAndSave)
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}
