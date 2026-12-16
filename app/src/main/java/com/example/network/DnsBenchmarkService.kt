package com.example.network

import com.example.model.DnsBenchmarkResult
import com.example.model.DnsResolverProbe
import com.example.model.PortProbeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class DnsBenchmarkService(
    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4500, TimeUnit.MILLISECONDS)
        .readTimeout(4500, TimeUnit.MILLISECONDS)
        .build()
) {
    private data class ResolverDef(
        val id: String,
        val name: String,
        val ip: String,
        val dohUrl: String
    )

    private val resolvers = listOf(
        ResolverDef("cf", "Cloudflare 1.1.1.1", "1.1.1.1", "https://1.1.1.1/dns-query?name=cloudflare.com&type=A"),
        ResolverDef("google", "Google Public DNS", "8.8.8.8", "https://dns.google/resolve?name=google.com&type=A"),
        ResolverDef("quad9", "Quad9 Security DNS", "9.9.9.9", "https://dns.quad9.net:5053/dns-query?name=quad9.net&type=A"),
        ResolverDef("adguard", "AdGuard DNS", "94.140.14.14", "https://dns.adguard-dns.com/resolve?name=adguard.com&type=A"),
        ResolverDef("opendns", "Cisco OpenDNS", "208.67.222.222", "https://doh.opendns.com/dns-query?name=opendns.com&type=A")
    )

    suspend fun measureCloudflare1111(): DnsBenchmarkResult = withContext(Dispatchers.IO) {
        val url = "https://1.1.1.1/dns-query?name=cloudflare.com&type=A"
        val samples = mutableListOf<Double>()
        var resolvedIp: String? = null
        var lastError: String? = null

        // 1 warmup + 4 measured probes for realistic DoH latency
        for (i in 0 until 5) {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/dns-json")
                .cacheControl(CacheControl.FORCE_NETWORK)
                .get()
                .build()

            val startNs = System.nanoTime()
            try {
                baseClient.newCall(request).execute().use { response ->
                    val body = response.body?.string()
                    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
                    if (response.isSuccessful && !body.isNullOrBlank()) {
                        if (resolvedIp == null) {
                            resolvedIp = parseResolvedIp(body)
                        }
                        if (i > 0) {
                            samples.add(elapsedMs)
                        }
                    } else {
                        lastError = "HTTP ${response.code}"
                    }
                }
            } catch (e: Exception) {
                lastError = e.localizedMessage ?: "DNS request failed"
            }
        }

        if (samples.isEmpty()) {
            DnsBenchmarkResult(
                resolverName = "Cloudflare 1.1.1.1",
                endpoint = "https://1.1.1.1/dns-query",
                responseMs = null,
                timestamp = System.currentTimeMillis(),
                error = lastError ?: "Unreachable"
            )
        } else {
            val sorted = samples.sorted()
            val median = sorted[sorted.size / 2]
            DnsBenchmarkResult(
                resolverName = "Cloudflare 1.1.1.1",
                endpoint = "https://1.1.1.1/dns-query",
                responseMs = round1(median),
                minMs = round1(sorted.first()),
                maxMs = round1(sorted.last()),
                resolvedAddress = resolvedIp,
                timestamp = System.currentTimeMillis(),
                error = null
            )
        }
    }

    /**
     * Benchmarks 5 major public DNS resolvers in parallel (using real HTTPS DoH with TCP :53 fallback).
     */
    suspend fun benchmarkAllResolvers(): List<DnsResolverProbe> = coroutineScope {
        resolvers.map { def ->
            async(Dispatchers.IO) {
                val samples = mutableListOf<Double>()
                for (attempt in 0 until 3) {
                    val req = Request.Builder()
                        .url(def.dohUrl)
                        .header("Accept", "application/dns-json")
                        .cacheControl(CacheControl.FORCE_NETWORK)
                        .get()
                        .build()
                    val t0 = System.nanoTime()
                    val ok = runCatching {
                        baseClient.newCall(req).execute().use { resp ->
                            resp.body?.close()
                            resp.isSuccessful
                        }
                    }.getOrDefault(false)
                    val ms = (System.nanoTime() - t0) / 1_000_000.0
                    if (ok && attempt > 0) {
                        samples.add(ms)
                    } else if (!ok && attempt > 0) {
                        // Fallback real TCP port 53 connect probe directly to resolver IP
                        val tcp0 = System.nanoTime()
                        val tcpOk = runCatching {
                            Socket().use { s ->
                                s.connect(InetSocketAddress(def.ip, 53), 1800)
                                true
                            }
                        }.getOrDefault(false)
                        if (tcpOk) {
                            samples.add((System.nanoTime() - tcp0) / 1_000_000.0)
                        }
                    }
                }
                if (samples.isEmpty()) {
                    DnsResolverProbe(
                        id = def.id,
                        name = def.name,
                        ip = def.ip,
                        dohUrl = def.dohUrl,
                        reachable = false
                    )
                } else {
                    val sorted = samples.sorted()
                    DnsResolverProbe(
                        id = def.id,
                        name = def.name,
                        ip = def.ip,
                        dohUrl = def.dohUrl,
                        latencyMs = round1(sorted[sorted.size / 2]),
                        minMs = round1(sorted.first()),
                        maxMs = round1(sorted.last()),
                        reachable = true
                    )
                }
            }
        }.awaitAll().sortedWith(compareBy<DnsResolverProbe> { it.reachable != true }.thenBy { it.latencyMs ?: Double.MAX_VALUE })
    }

    /**
     * Real single latency probe to 1.1.1.1 (TCP :443 or HTTP) for the Live Continuous Ping Monitor.
     */
    suspend fun singlePingProbe(host: String = "1.1.1.1", port: Int = 443): Double? = withContext(Dispatchers.IO) {
        val t0 = System.nanoTime()
        val ok = runCatching {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(host, port), 1800)
                true
            }
        }.getOrDefault(false)
        if (ok) round1((System.nanoTime() - t0) / 1_000_000.0) else null
    }

    /**
     * Probes TCP handshake reachability across key internet service ports.
     */
    suspend fun runTcpPortScan(targets: List<PortProbeResult>): List<PortProbeResult> = coroutineScope {
        targets.map { item ->
            async(Dispatchers.IO) {
                val t0 = System.nanoTime()
                val ok = runCatching {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(item.host, item.port), 1800)
                        true
                    }
                }.getOrDefault(false)
                val ms = if (ok) round1((System.nanoTime() - t0) / 1_000_000.0) else null
                item.copy(isChecking = false, reachable = ok, latencyMs = ms)
            }
        }.awaitAll()
    }

    private fun parseResolvedIp(jsonText: String): String? {
        return runCatching {
            val obj = JSONObject(jsonText)
            val answers = obj.optJSONArray("Answer") ?: return null
            for (i in 0 until answers.length()) {
                val ans = answers.optJSONObject(i) ?: continue
                if (ans.optInt("type", 0) == 1) {
                    val data = ans.optString("data")
                    if (data.isNotBlank()) return data
                }
            }
            null
        }.getOrNull()
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
}
