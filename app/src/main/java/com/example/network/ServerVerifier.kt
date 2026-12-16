package com.example.network

import com.example.model.ServerProvider
import com.example.model.ServerStatus
import com.example.model.SpeedServer
import com.example.model.VpnPeerProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONArray
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

class ServerVerifier {

    private class TimingHolder {
        var reqEndNs: Long = 0L
        var respStartNs: Long = 0L
    }

    private data class EndpointTriplet(
        val pingUrl: String,
        val downloadUrl: String,
        val uploadUrl: String
    )

    private val probeClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(20, 2, TimeUnit.MINUTES))
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .connectTimeout(2800, TimeUnit.MILLISECONDS)
        .readTimeout(3200, TimeUnit.MILLISECONDS)
        .writeTimeout(3200, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    /**
     * Discovers live servers from BOTH:
     * 1. Ookla's public server directory API (Geo-nearest + Iraq / Baghdad / Earthlink / Al-Watani / Erbil)
     * 2. LibreSpeed's public directory (prioritizing Iraq / Turkey / Germany / Finland / Middle East)
     */
    suspend fun discoverAllRemoteServers(limitPerSource: Int = 24): List<SpeedServer> = coroutineScope {
        val ooklaJob = async(Dispatchers.IO) { discoverOoklaServers(limit = limitPerSource) }
        val libreJob = async(Dispatchers.IO) { discoverLibreSpeedServers(limit = limitPerSource) }
        val combined = ooklaJob.await() + libreJob.await()
        combined.distinctBy { it.host.lowercase() }
    }

    /**
     * Queries Ookla's public JSON server endpoints:
     * - User's actual geo-nearest servers (no search param -> auto local ISP/VPN nodes!)
     * - Iraq / Baghdad / Earthlink / Al-Watani / Erbil servers
     */
    suspend fun discoverOoklaServers(limit: Int = 24): List<SpeedServer> = withContext(Dispatchers.IO) {
        val queries = listOf(
            "https://www.speedtest.net/api/js/servers?engine=js&limit=15",
            "https://www.speedtest.net/api/js/servers?engine=js&search=Iraq&limit=15",
            "https://www.speedtest.net/api/js/servers?engine=js&search=Baghdad&limit=15",
            "https://www.speedtest.net/api/js/servers?engine=js&search=Earthlink&limit=10",
            "https://www.speedtest.net/api/js/servers?engine=js&search=Al-Watani&limit=10"
        )

        val collected = mutableListOf<SpeedServer>()
        coroutineScope {
            queries.map { qUrl ->
                async(Dispatchers.IO) {
                    val req = Request.Builder()
                        .url(qUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) SpeedTestLiquidGlass/1.0")
                        .header("Accept", "application/json")
                        .cacheControl(CacheControl.FORCE_NETWORK)
                        .get()
                        .build()
                    runCatching {
                        probeClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@use emptyList()
                            val raw = resp.body?.string() ?: return@use emptyList()
                            parseOoklaServersJson(raw, limit)
                        }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().forEach { list -> collected.addAll(list) }
        }

        val iqPriority = Regex(
            "(earthlink|watani|الوطني|scopesky|hayat|iq|iraq|baghdad|erbil|basra|zain|asiacell|korek)",
            RegexOption.IGNORE_CASE
        )
        collected
            .distinctBy { it.host.lowercase() }
            .sortedByDescending { iqPriority.containsMatchIn("${it.name} ${it.country} ${it.city} ${it.host}") }
            .take(limit)
    }

    internal fun parseOoklaServersJson(json: String, limit: Int): List<SpeedServer> {
        val trimmed = json.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        val array = JSONArray(trimmed)
        val out = mutableListOf<SpeedServer>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val city = obj.optString("name").trim()
            val country = obj.optString("country").trim()
            val sponsor = obj.optString("sponsor").trim()
            val host = obj.optString("host").trim()
            val uploadEndpoint = obj.optString("url").trim()
            if (host.isBlank() || sponsor.isBlank()) continue

            val baseHttp = if (host.startsWith("http://") || host.startsWith("https://")) {
                host.trimEnd('/')
            } else {
                "http://$host"
            }
            val ulResolved = when {
                uploadEndpoint.startsWith("http://") || uploadEndpoint.startsWith("https://") -> uploadEndpoint
                else -> "$baseHttp/upload"
            }

            val displayName = if (city.isNotBlank() && !sponsor.contains(city, ignoreCase = true)) {
                "$sponsor ($city)"
            } else {
                sponsor
            }

            out.add(
                SpeedServer(
                    id = "ookla-${id.ifBlank { host.hashCode().toString() }}",
                    name = displayName,
                    country = country.ifBlank { "Global" },
                    city = city.ifBlank { country },
                    provider = ServerProvider.OOKLA,
                    host = host,
                    pingUrl = "$baseHttp/latency.txt",
                    downloadUrl = "$baseHttp/download?size=25000000",
                    uploadUrl = ulResolved,
                    isCustom = false,
                    status = ServerStatus.UNCHECKED
                )
            )
            if (out.size >= limit) break
        }
        return out
    }

    /**
     * Fetches real public LibreSpeed server entries from LibreSpeed's public directory.
     */
    suspend fun discoverLibreSpeedServers(limit: Int = 24): List<SpeedServer> = withContext(Dispatchers.IO) {
        val directoryUrls = listOf(
            "https://librespeed.org/backend-servers/servers.php",
            "https://librespeed.org/servers.json"
        )
        for (url in directoryUrls) {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) SpeedTestLiquidGlass/1.0")
                .header("Accept", "application/json")
                .cacheControl(CacheControl.FORCE_NETWORK)
                .get()
                .build()

            val parsed = runCatching {
                probeClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use emptyList()
                    val raw = response.body?.string() ?: return@use emptyList()
                    parseLibreSpeedDirectory(raw, limit)
                }
            }.getOrDefault(emptyList())

            if (parsed.isNotEmpty()) return@withContext parsed
        }
        emptyList()
    }

    internal fun parseLibreSpeedDirectory(json: String, limit: Int): List<SpeedServer> {
        val array = JSONArray(json)
        val allParsed = mutableListOf<SpeedServer>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            var base = obj.optString("server").trim()
            if (name.isBlank() || base.isBlank()) continue
            if (base.startsWith("//")) base = "https:$base"
            if (!base.startsWith("https://")) continue

            val dlRel = obj.optString("dlURL", "garbage.php").trim()
            val ulRel = obj.optString("ulURL", "empty.php").trim()
            val pingRel = obj.optString("pingURL", "empty.php").trim()

            val baseNormalized = if (base.endsWith("/")) base else "$base/"
            val dlUrl = resolveEndpoint(baseNormalized, dlRel)
            val ulUrl = resolveEndpoint(baseNormalized, ulRel)
            val pingUrl = resolveEndpoint(baseNormalized, pingRel)
            val host = runCatching { URI(baseNormalized).host ?: baseNormalized }.getOrDefault(baseNormalized)

            val (city, country) = parseLocationFromName(name)
            allParsed.add(
                SpeedServer(
                    id = "ls-${host.hashCode()}-${allParsed.size}",
                    name = name,
                    country = country,
                    city = city,
                    provider = ServerProvider.LIBRESPEED,
                    host = host,
                    pingUrl = pingUrl,
                    downloadUrl = dlUrl,
                    uploadUrl = ulUrl,
                    isCustom = false,
                    status = ServerStatus.UNCHECKED
                )
            )
        }

        val priorityRegex = Regex(
            "(iraq|baghdad|erbil|turkey|türkiye|istanbul|ankara|izmir|germany|frankfurt|nuremberg|berlin|munich|finland|helsinki|dubai|bahrain|jordan|qatar|kuwait|saudi)",
            RegexOption.IGNORE_CASE
        )
        return allParsed
            .sortedByDescending { priorityRegex.containsMatchIn("${it.name} ${it.city} ${it.country}") }
            .take(limit)
    }

    private fun resolveEndpoint(baseWithSlash: String, rel: String): String {
        return when {
            rel.startsWith("http://") || rel.startsWith("https://") -> rel
            rel.startsWith("//") -> "https:$rel"
            rel.startsWith("/") -> {
                val uri = URI(baseWithSlash)
                "${uri.scheme}://${uri.authority}$rel"
            }
            else -> "$baseWithSlash$rel"
        }
    }

    private fun parseLocationFromName(name: String): Pair<String, String> {
        val parenCleaned = name.substringBefore("(").trim()
        val parts = parenCleaned.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return when {
            parts.size >= 2 -> parts[0] to parts[1]
            parts.size == 1 -> parts[0] to "Public Node"
            else -> name to "Public Node"
        }
    }

    private fun buildCandidateTriplets(server: SpeedServer): List<EndpointTriplet> {
        if (server.provider == ServerProvider.CLOUDFLARE) {
            return listOf(EndpointTriplet(server.pingUrl, server.downloadUrl, server.uploadUrl))
        }
        if (server.provider == ServerProvider.LIBRESPEED) {
            return buildList {
                add(EndpointTriplet(server.pingUrl, server.downloadUrl, server.uploadUrl))
                if (server.pingUrl.contains("/backend/")) {
                    add(
                        EndpointTriplet(
                            server.pingUrl.replace("/backend/", "/"),
                            server.downloadUrl.replace("/backend/", "/"),
                            server.uploadUrl.replace("/backend/", "/")
                        )
                    )
                }
                if (server.pingUrl.startsWith("http://")) {
                    add(
                        EndpointTriplet(
                            server.pingUrl.replaceFirst("http://", "https://"),
                            server.downloadUrl.replaceFirst("http://", "https://"),
                            server.uploadUrl.replaceFirst("http://", "https://")
                        )
                    )
                }
            }.distinct()
        }

        // OOKLA / CUSTOM ISP HTTP servers: probe HTTPS:8080, HTTP:8080 (/latency.txt & /speedtest/latency.txt) and port 80
        val cleanHost = server.host
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
        val bareHost = cleanHost.substringBefore(":")
        val hostWith8080 = if (cleanHost.contains(":")) cleanHost else "$bareHost:8080"
        val origUpload = server.uploadUrl

        return listOf(
            EndpointTriplet(server.pingUrl, server.downloadUrl, origUpload),
            EndpointTriplet(
                "https://$hostWith8080/latency.txt",
                "https://$hostWith8080/download?size=25000000",
                "https://$hostWith8080/upload"
            ),
            EndpointTriplet(
                "http://$hostWith8080/latency.txt",
                "http://$hostWith8080/download?size=25000000",
                "http://$hostWith8080/upload"
            ),
            EndpointTriplet(
                "http://$hostWith8080/speedtest/latency.txt",
                "http://$hostWith8080/speedtest/random4000x4000.jpg",
                origUpload.takeIf { it.contains("upload") } ?: "http://$hostWith8080/speedtest/upload.php"
            ),
            EndpointTriplet(
                "https://$bareHost/speedtest/latency.txt",
                "https://$bareHost/speedtest/random4000x4000.jpg",
                "https://$bareHost/speedtest/upload.php"
            ),
            EndpointTriplet(
                "http://$bareHost/speedtest/latency.txt",
                "http://$bareHost/speedtest/random4000x4000.jpg",
                "http://$bareHost/speedtest/upload.php"
            )
        ).distinctBy { it.pingUrl }
    }

    suspend fun verifyServer(server: SpeedServer): SpeedServer = withContext(Dispatchers.IO) {
        val candidates = buildCandidateTriplets(server)
        var resolvedServer = server
        var workingTriplet: EndpointTriplet? = null
        var lastError: String? = null
        val rtts = mutableListOf<Double>()

        for (triplet in candidates) {
            rtts.clear()
            // 1 warmup + 4 measured RTT probes using EventListener for accurate wire RTT
            for (attempt in 0 until 5) {
                val timing = TimingHolder()
                val timedClient = probeClient.newBuilder()
                    .eventListener(object : EventListener() {
                        override fun requestHeadersEnd(call: Call, request: Request) {
                            timing.reqEndNs = System.nanoTime()
                        }

                        override fun responseHeadersStart(call: Call) {
                            timing.respStartNs = System.nanoTime()
                        }
                    })
                    .build()

                val probeUrl = appendCacheBuster(triplet.pingUrl)
                val request = Request.Builder()
                    .url(probeUrl)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .get()
                    .build()

                val fallbackStartNs = System.nanoTime()
                try {
                    timedClient.newCall(request).execute().use { response ->
                        response.body?.close()
                        val fallbackMs = (System.nanoTime() - fallbackStartNs) / 1_000_000.0
                        val wireMs = if (timing.respStartNs > timing.reqEndNs && timing.reqEndNs > 0L) {
                            (timing.respStartNs - timing.reqEndNs) / 1_000_000.0
                        } else {
                            fallbackMs
                        }
                        if (response.isSuccessful || response.code == 204) {
                            if (attempt >= 1) rtts.add(wireMs)
                        } else {
                            lastError = "HTTP ${response.code}"
                            break
                        }
                    }
                } catch (e: Exception) {
                    lastError = e.localizedMessage ?: "Connection failed"
                    if (attempt == 0) break // Fast-fail dead candidate host/port
                }
            }

            if (rtts.size >= 2) {
                // Verify download endpoint actually returns data (quick Range check or tiny payload)
                val dlWorks = quickCheckDownloadEndpoint(triplet.downloadUrl, server.provider)
                if (dlWorks) {
                    workingTriplet = triplet
                    resolvedServer = server.copy(
                        pingUrl = triplet.pingUrl,
                        downloadUrl = triplet.downloadUrl,
                        uploadUrl = triplet.uploadUrl
                    )
                    break
                } else {
                    lastError = "Download endpoint failed"
                }
            }
        }

        if (workingTriplet != null && rtts.size >= 2) {
            val sorted = rtts.sorted()
            val medianPing = sorted[sorted.size / 2]
            val jitter = if (sorted.size >= 2) sorted.zipWithNext { a, b -> abs(a - b) }.average() else 0.0
            resolvedServer.copy(
                status = ServerStatus.AVAILABLE,
                pingMs = (medianPing * 10.0).roundToInt() / 10.0,
                jitterMs = (jitter * 10.0).roundToInt() / 10.0,
                lastCheckedAt = System.currentTimeMillis(),
                errorMessage = null
            )
        } else {
            resolvedServer.copy(
                status = ServerStatus.UNAVAILABLE,
                pingMs = null,
                jitterMs = null,
                lastCheckedAt = System.currentTimeMillis(),
                errorMessage = lastError ?: "No response"
            )
        }
    }

    private fun quickCheckDownloadEndpoint(downloadUrl: String, provider: ServerProvider): Boolean {
        val probeUrl = when (provider) {
            ServerProvider.CLOUDFLARE -> "$downloadUrl?bytes=1024&cb=${System.nanoTime()}"
            ServerProvider.LIBRESPEED -> appendCacheBuster(downloadUrl)
            ServerProvider.OOKLA, ServerProvider.CUSTOM -> {
                if (downloadUrl.contains("size=")) {
                    downloadUrl.replace(Regex("size=\\d+"), "size=16384") + "&cb=${System.nanoTime()}"
                } else {
                    appendCacheBuster(downloadUrl)
                }
            }
        }
        val req = Request.Builder()
            .url(probeUrl)
            .header("Range", "bytes=0-1023")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .get()
            .build()
        return runCatching {
            probeClient.newCall(req).execute().use { resp ->
                resp.body?.close()
                resp.isSuccessful || resp.code == 206
            }
        }.getOrDefault(false)
    }

    suspend fun verifyAllServers(servers: List<SpeedServer>): List<SpeedServer> = coroutineScope {
        servers.map { server ->
            async { verifyServer(server) }
        }.awaitAll()
    }

    suspend fun probeVpnPeer(peer: VpnPeerProbe): VpnPeerProbe =
        withContext(Dispatchers.IO) {
            val ports = listOf(443, 80, 22)
            for (port in ports) {
                val startNs = System.nanoTime()
                val ok = runCatching {
                    Socket().use { sock ->
                        sock.connect(InetSocketAddress(peer.endpointIp, port), 1400)
                        true
                    }
                }.getOrDefault(false)
                if (ok) {
                    val ms = ((System.nanoTime() - startNs) / 1_000_000.0 * 10.0).roundToInt() / 10.0
                    return@withContext peer.copy(isChecking = false, reachable = true, pingMs = ms)
                }
            }
            val startNs = System.nanoTime()
            val icmpOk = runCatching {
                InetAddress.getByName(peer.endpointIp).isReachable(1400)
            }.getOrDefault(false)
            if (icmpOk) {
                val ms = ((System.nanoTime() - startNs) / 1_000_000.0 * 10.0).roundToInt() / 10.0
                peer.copy(isChecking = false, reachable = true, pingMs = ms)
            } else {
                peer.copy(isChecking = false, reachable = false, pingMs = null)
            }
        }

    private fun appendCacheBuster(url: String): String {
        val sep = if (url.contains("?")) "&" else "?"
        return "$url${sep}cb=${System.nanoTime()}"
    }
}
