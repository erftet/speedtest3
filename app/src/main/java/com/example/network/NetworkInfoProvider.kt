package com.example.network

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.TelephonyManager
import com.example.model.NetworkTelemetry
import com.example.model.TransportKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.Inet4Address
import java.net.Inet6Address
import java.util.concurrent.TimeUnit

class NetworkInfoProvider(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()
) {
    /**
     * Continuously observes OS network state transitions (Wi-Fi <-> Mobile <-> VPN <-> Offline)
     * in real time so provider/ISP & server availability refresh immediately without needing to run a test.
     */
    fun observeNetworkTelemetry(): Flow<NetworkTelemetry> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        trySend(readSystemNetworkTelemetry())

        if (cm == null) {
            awaitClose {}
            return@callbackFlow
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(readSystemNetworkTelemetry())
            }

            override fun onLost(network: Network) {
                trySend(readSystemNetworkTelemetry())
            }

            override fun onUnavailable() {
                trySend(NetworkTelemetry(isConnected = false, networkSignature = "offline"))
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(readSystemNetworkTelemetry())
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                trySend(readSystemNetworkTelemetry())
            }
        }

        val registered = runCatching {
            cm.registerDefaultNetworkCallback(callback)
            true
        }.getOrDefault(false)

        awaitClose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }.distinctUntilChanged { old, new ->
        old.isConnected == new.isConnected &&
            old.isValidatedInternet == new.isValidatedInternet &&
            old.transportKind == new.transportKind &&
            old.networkSignature == new.networkSignature &&
            old.wifiSignalDbm == new.wifiSignalDbm &&
            old.linkSpeedMbps == new.linkSpeedMbps
    }

    @Suppress("DEPRECATION")
    fun readSystemNetworkTelemetry(): NetworkTelemetry {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetworkTelemetry(networkSignature = "offline")

        val activeNetwork = cm.activeNetwork ?: return NetworkTelemetry(networkSignature = "offline")
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return NetworkTelemetry(networkSignature = "offline")
        val linkProps = cm.getLinkProperties(activeNetwork)

        val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

        val transportKind = detectTransportKind(caps)
        val connectionTypeLabel = when (transportKind) {
            TransportKind.WIFI -> "Wi-Fi"
            TransportKind.CELLULAR_5G -> "5G"
            TransportKind.CELLULAR_4G -> "4G LTE"
            TransportKind.CELLULAR_OTHER -> "Cellular"
            TransportKind.ETHERNET -> "Ethernet"
            TransportKind.VPN -> "VPN"
            TransportKind.NONE -> "Disconnected"
        }

        var wifiFreqMhz: Int? = null
        var wifiBand: String? = null
        var wifiRssi: Int? = null
        var wifiSignalPct: Int? = null
        var linkSpeedMbps: Int? = null

        if (transportKind == TransportKind.WIFI) {
            val wifiInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                (caps.transportInfo as? WifiInfo) ?: getFallbackWifiInfo()
            } else {
                getFallbackWifiInfo()
            }

            wifiInfo?.let { info ->
                if (info.frequency > 0) {
                    wifiFreqMhz = info.frequency
                    wifiBand = when (info.frequency) {
                        in 2400..2500 -> "2.4 GHz (${info.frequency} MHz)"
                        in 4900..5899 -> "5 GHz (${info.frequency} MHz)"
                        in 5925..7125 -> "6 GHz (${info.frequency} MHz)"
                        else -> "${info.frequency} MHz"
                    }
                }
                if (info.rssi in -126..-1) {
                    wifiRssi = info.rssi
                    wifiSignalPct = WifiManager.calculateSignalLevel(info.rssi, 100)
                }
                if (info.linkSpeed > 0) {
                    linkSpeedMbps = info.linkSpeed
                }
            }
        }

        val addresses = linkProps?.linkAddresses?.mapNotNull { it.address }.orEmpty()
        val ipv4 = addresses.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
        val ipv6 = addresses.filterIsInstance<Inet6Address>()
            .mapNotNull { it.hostAddress?.substringBefore("%") }
        val dns = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()

        val sig = buildString {
            append(activeNetwork.toString())
            append('|').append(transportKind.name)
            append('|').append(isValidated)
            append('|').append(ipv4.joinToString(","))
            append('|').append(dns.joinToString(","))
        }

        return NetworkTelemetry(
            isConnected = true,
            isValidatedInternet = isValidated,
            isMetered = isMetered,
            connectionType = connectionTypeLabel,
            transportKind = transportKind,
            wifiFrequencyMhz = wifiFreqMhz,
            wifiBandLabel = wifiBand,
            wifiSignalDbm = wifiRssi,
            wifiSignalPercent = wifiSignalPct,
            linkSpeedMbps = linkSpeedMbps,
            downstreamEstimateKbps = caps.linkDownstreamBandwidthKbps.takeIf { it > 0 },
            upstreamEstimateKbps = caps.linkUpstreamBandwidthKbps.takeIf { it > 0 },
            ipv4Addresses = ipv4,
            ipv6Addresses = ipv6,
            dnsServers = dns,
            networkSignature = sig
        )
    }

    @Suppress("DEPRECATION")
    private fun getFallbackWifiInfo(): WifiInfo? {
        return runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wm?.connectionInfo
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun detectTransportKind(caps: NetworkCapabilities): TransportKind {
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> TransportKind.VPN
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> TransportKind.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> TransportKind.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                val networkType = try {
                    tm?.dataNetworkType
                } catch (_: SecurityException) {
                    null
                }
                when (networkType) {
                    TelephonyManager.NETWORK_TYPE_NR -> TransportKind.CELLULAR_5G
                    TelephonyManager.NETWORK_TYPE_LTE -> TransportKind.CELLULAR_4G
                    else -> TransportKind.CELLULAR_OTHER
                }
            }
            else -> TransportKind.NONE
        }
    }

    suspend fun fetchPublicMetadata(existing: NetworkTelemetry): NetworkTelemetry =
        withContext(Dispatchers.IO) {
            if (!existing.isConnected) return@withContext existing

            // Primary: Cloudflare Speed Meta (HTTPS)
            val cfMeta = fetchCloudflareMeta()
            if (cfMeta != null) {
                return@withContext existing.copy(
                    publicIp = cfMeta.ip,
                    isp = cfMeta.isp,
                    country = cfMeta.country,
                    city = cfMeta.city,
                    colo = cfMeta.colo,
                    isLoadingPublicMeta = false,
                    publicMetaError = null
                )
            }

            // Fallback: ipwho.is (HTTPS)
            val fallbackMeta = fetchIpWhoIs()
            if (fallbackMeta != null) {
                return@withContext existing.copy(
                    publicIp = fallbackMeta.ip,
                    isp = fallbackMeta.isp,
                    country = fallbackMeta.country,
                    city = fallbackMeta.city,
                    isLoadingPublicMeta = false,
                    publicMetaError = null
                )
            }

            // Secondary Fallback: ipinfo.io (HTTPS)
            val ipInfo = fetchIpInfo()
            if (ipInfo != null) {
                return@withContext existing.copy(
                    publicIp = ipInfo.ip,
                    isp = ipInfo.isp,
                    country = ipInfo.country,
                    city = ipInfo.city,
                    isLoadingPublicMeta = false,
                    publicMetaError = null
                )
            }

            existing.copy(
                isLoadingPublicMeta = false,
                publicMetaError = "Public metadata lookup unavailable"
            )
        }

    private data class PublicMeta(
        val ip: String?,
        val isp: String?,
        val country: String?,
        val city: String?,
        val colo: String? = null
    )

    private fun fetchCloudflareMeta(): PublicMeta? {
        val request = Request.Builder()
            .url("https://speed.cloudflare.com/meta")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string() ?: return null
                val json = JSONObject(raw)
                val ip = json.optString("clientIp").takeIf { it.isNotBlank() } ?: return null
                val isp = json.optString("asOrganization").takeIf { it.isNotBlank() }
                val country = json.optString("country").takeIf { it.isNotBlank() }
                val city = json.optString("city").takeIf { it.isNotBlank() }
                val colo = json.optString("colo").takeIf { it.isNotBlank() }
                PublicMeta(ip, isp, country, city, colo)
            }
        }.getOrNull()
    }

    private fun fetchIpWhoIs(): PublicMeta? {
        val request = Request.Builder()
            .url("https://ipwho.is/")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string() ?: return null
                val json = JSONObject(raw)
                if (!json.optBoolean("success", true)) return null
                val ip = json.optString("ip").takeIf { it.isNotBlank() } ?: return null
                val conn = json.optJSONObject("connection")
                val isp = conn?.optString("isp")?.takeIf { it.isNotBlank() }
                val country = json.optString("country").takeIf { it.isNotBlank() }
                val city = json.optString("city").takeIf { it.isNotBlank() }
                PublicMeta(ip, isp, country, city)
            }
        }.getOrNull()
    }

    private fun fetchIpInfo(): PublicMeta? {
        val request = Request.Builder()
            .url("https://ipinfo.io/json")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string() ?: return null
                val json = JSONObject(raw)
                val ip = json.optString("ip").takeIf { it.isNotBlank() } ?: return null
                val org = json.optString("org").takeIf { it.isNotBlank() }
                    ?.replace(Regex("^AS\\d+\\s+"), "")
                val country = json.optString("country").takeIf { it.isNotBlank() }
                val city = json.optString("city").takeIf { it.isNotBlank() }
                PublicMeta(ip, org, country, city)
            }
        }.getOrNull()
    }
}
