package com.example.network

import com.example.model.LiveTestState
import com.example.model.ServerProvider
import com.example.model.ServerStatus
import com.example.model.SpeedSample
import com.example.model.SpeedServer
import com.example.model.TestDurationPreset
import com.example.model.TestPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.EventListener
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

class SpeedTestEngine(
    private val serverVerifier: ServerVerifier,
    private val dnsBenchmarkService: DnsBenchmarkService
) {
    private class WireTiming {
        @Volatile var reqHeadersEndNs: Long = 0L
        @Volatile var respHeadersStartNs: Long = 0L
    }

    private data class ConfirmedChunk(
        val completedAtMs: Long,
        val bytes: Long,
        val wireDurationMs: Double
    )

    private val transferClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(10, 2, TimeUnit.MINUTES))
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    // Reusable 64KB pseudo-random buffer to avoid allocations/GC pressure during upload
    private val uploadChunkBuffer: ByteArray by lazy {
        ByteArray(64 * 1024).also { Random(2026).nextBytes(it) }
    }

    fun runSpeedTest(
        preferredServer: SpeedServer,
        backupServers: List<SpeedServer>,
        failoverLabelPrefix: String,
        durationPreset: TestDurationPreset = TestDurationPreset.BALANCED
    ): Flow<LiveTestState> = flow {
        var state = LiveTestState(
            phase = TestPhase.VERIFYING_SERVER,
            progress = 0.02f,
            activeServer = preferredServer,
            downloadCompleted = false,
            uploadCompleted = false
        )
        emit(state)

        // 1. Verify selected server or fail over to working verified backup
        val candidates = buildList {
            add(preferredServer)
            backupServers.filter { it.id != preferredServer.id }.forEach { add(it) }
        }

        var workingServer: SpeedServer? = null
        var failoverMsg: String? = null

        for ((index, candidate) in candidates.withIndex()) {
            val verified = serverVerifier.verifyServer(candidate)
            if (verified.status == ServerStatus.AVAILABLE) {
                workingServer = verified
                if (index > 0) {
                    failoverMsg = "$failoverLabelPrefix ${verified.name}"
                }
                break
            }
        }

        if (workingServer == null) {
            emit(
                state.copy(
                    phase = TestPhase.ERROR,
                    errorMessage = "All selected servers are unreachable. Check internet connection."
                )
            )
            return@flow
        }

        state = state.copy(
            activeServer = workingServer,
            failoverNotice = failoverMsg,
            phase = TestPhase.DNS_CHECK,
            progress = 0.08f
        )
        emit(state)

        // 2. Independent 1.1.1.1 DNS Response Time check
        val dnsResult = dnsBenchmarkService.measureCloudflare1111()
        state = state.copy(
            dnsResponseMs = dnsResult.responseMs ?: 0.0,
            phase = TestPhase.PING_JITTER,
            progress = 0.14f
        )
        emit(state)

        // 3. Warm up transferClient TCP/TLS socket + measure real Idle Latency, Jitter & Packet Loss
        val latencyMetrics = measureIdleLatencyAndLoss(workingServer.pingUrl)
        if (latencyMetrics.successfulCount == 0) {
            emit(
                state.copy(
                    phase = TestPhase.ERROR,
                    errorMessage = "Server ping probes failed during test."
                )
            )
            return@flow
        }

        state = state.copy(
            pingMs = latencyMetrics.pingMs,
            idleLatencyMs = latencyMetrics.pingMs,
            jitterMs = latencyMetrics.jitterMs,
            packetLossPercent = latencyMetrics.packetLossPercent,
            phase = TestPhase.DOWNLOAD,
            progress = 0.22f
        )
        emit(state)

        // 4. Multi-Connection Real Download + Loaded Latency
        // Note: downloadMbps stays 0.0 (deferred) while Download runs; only currentSpeedMbps drives the live gauge!
        val dlResult = measureDownloadWithLoadedLatency(
            server = workingServer,
            durationMs = durationPreset.downloadMs,
            onProgress = { progressFraction, instantMbps, samples, loadedLat, bytesRead ->
                state = state.copy(
                    phase = TestPhase.DOWNLOAD,
                    progress = 0.22f + progressFraction * 0.39f,
                    currentSpeedMbps = instantMbps,
                    downloadMbps = 0.0,
                    downloadCompleted = false,
                    downloadSamples = samples,
                    downloadLoadedLatencyMs = loadedLat,
                    bytesTransferred = bytesRead
                )
                emit(state)
            }
        )

        val dlStability = QualityEvaluator.computeStabilityPercent(dlResult.samples)
        val interimBloat = QualityEvaluator.computeBufferbloatGrade(latencyMetrics.pingMs, dlResult.loadedLatencyMs)

        // Download complete: lock and reveal the final Download Mbps on the top Download card
        state = state.copy(
            downloadMbps = dlResult.finalMbps,
            downloadCompleted = true,
            currentSpeedMbps = 0.0,
            downloadLoadedLatencyMs = dlResult.loadedLatencyMs,
            downloadSamples = dlResult.samples,
            stabilityScorePercent = dlStability,
            bufferbloatGrade = interimBloat,
            phase = TestPhase.UPLOAD,
            progress = 0.62f
        )
        emit(state)

        // 5. Server-ACK Verified Real Upload + Loaded Latency
        // uploadMbps stays 0.0 (deferred) until Upload completes; only currentSpeedMbps updates the gauge!
        val ulResult = measureUploadWithLoadedLatency(
            server = workingServer,
            durationMs = durationPreset.uploadMs,
            onProgress = { progressFraction, instantMbps, samples, loadedLat, bytesSent ->
                state = state.copy(
                    phase = TestPhase.UPLOAD,
                    progress = 0.62f + progressFraction * 0.36f,
                    currentSpeedMbps = instantMbps,
                    uploadMbps = 0.0,
                    uploadCompleted = false,
                    uploadSamples = samples,
                    uploadLoadedLatencyMs = loadedLat,
                    bytesTransferred = dlResult.totalBytes + bytesSent
                )
                emit(state)
            }
        )

        val finalLoadedMax = maxOf(dlResult.loadedLatencyMs, ulResult.loadedLatencyMs)
        val finalBloatGrade = QualityEvaluator.computeBufferbloatGrade(latencyMetrics.pingMs, finalLoadedMax)

        emit(
            state.copy(
                phase = TestPhase.COMPLETE,
                progress = 1f,
                currentSpeedMbps = dlResult.finalMbps,
                downloadMbps = dlResult.finalMbps,
                uploadMbps = ulResult.finalMbps,
                downloadCompleted = true,
                uploadCompleted = true,
                uploadLoadedLatencyMs = ulResult.loadedLatencyMs,
                uploadSamples = ulResult.samples,
                bufferbloatGrade = finalBloatGrade,
                stabilityScorePercent = dlStability,
                bytesTransferred = dlResult.totalBytes + ulResult.totalBytes
            )
        )
    }.flowOn(Dispatchers.IO)

    private data class LatencyMetrics(
        val pingMs: Double,
        val jitterMs: Double,
        val packetLossPercent: Double,
        val successfulCount: Int
    )

    private suspend fun measureIdleLatencyAndLoss(pingUrl: String): LatencyMetrics {
        repeat(3) {
            if (!currentCoroutineContext().isActive) throw CancellationException()
            executeSingleWirePing(pingUrl)
            delay(30)
        }

        val totalMeasuredProbes = 14
        val rtts = mutableListOf<Double>()
        var failures = 0

        for (i in 0 until totalMeasuredProbes) {
            if (!currentCoroutineContext().isActive) throw CancellationException()
            val rtt = executeSingleWirePing(pingUrl)
            if (rtt != null && rtt > 0.1) {
                rtts.add(rtt)
            } else {
                failures++
            }
            delay(45)
        }

        if (rtts.isEmpty()) {
            return LatencyMetrics(0.0, 0.0, 100.0, 0)
        }

        val sorted = rtts.sorted()
        val keepCount = (sorted.size * 0.8).roundToInt().coerceAtLeast(1)
        val trimmed = sorted.take(keepCount)
        val medianPing = sorted[sorted.size / 2]
        val robustPing = round1((trimmed.average() + medianPing) / 2.0)

        val cleanSeries = rtts.filter { it <= medianPing * 3.5 }.ifEmpty { rtts }
        var rfcJitter = 0.0
        for (i in 1 until cleanSeries.size) {
            val d = abs(cleanSeries[i] - cleanSeries[i - 1])
            rfcJitter += (d - rfcJitter) / 16.0
        }
        val medianDelta = if (cleanSeries.size >= 2) {
            cleanSeries.zipWithNext { a, b -> abs(a - b) }.sorted().let { it[it.size / 2] }
        } else 0.0
        val finalJitter = round1((rfcJitter * 0.4 + medianDelta * 0.6))

        val loss = round1((failures.toDouble() / totalMeasuredProbes.toDouble()) * 100.0)
        return LatencyMetrics(robustPing, finalJitter, loss, rtts.size)
    }

    private fun executeSingleWirePing(pingUrl: String): Double? {
        val timing = WireTiming()
        val timedClient = transferClient.newBuilder()
            .eventListener(object : EventListener() {
                override fun requestHeadersEnd(call: Call, request: Request) {
                    timing.reqHeadersEndNs = System.nanoTime()
                }

                override fun responseHeadersStart(call: Call) {
                    timing.respHeadersStartNs = System.nanoTime()
                }
            })
            .build()

        val sep = if (pingUrl.contains("?")) "&" else "?"
        val request = Request.Builder()
            .url("${pingUrl}${sep}r=${System.nanoTime()}")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .get()
            .build()

        val fallbackStartNs = System.nanoTime()
        return try {
            timedClient.newCall(request).execute().use { resp ->
                resp.body?.close()
                val fallbackMs = (System.nanoTime() - fallbackStartNs) / 1_000_000.0
                if (resp.isSuccessful || resp.code == 204) {
                    if (timing.respHeadersStartNs > timing.reqHeadersEndNs && timing.reqHeadersEndNs > 0L) {
                        (timing.respHeadersStartNs - timing.reqHeadersEndNs) / 1_000_000.0
                    } else {
                        fallbackMs
                    }
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private data class TransferResult(
        val finalMbps: Double,
        val loadedLatencyMs: Double,
        val samples: List<SpeedSample>,
        val totalBytes: Long
    )

    private suspend fun measureDownloadWithLoadedLatency(
        server: SpeedServer,
        durationMs: Long,
        onProgress: suspend (Float, Double, List<SpeedSample>, Double, Long) -> Unit
    ): TransferResult = coroutineScope {
        val warmupMs = 1100L
        val concurrency = 4
        val totalBytes = AtomicLong(0L)
        val loadedLatencies = mutableListOf<Double>()
        val samples = mutableListOf<SpeedSample>()
        val startMs = System.currentTimeMillis()

        val workerJobs = List(concurrency) { workerIndex ->
            launch(Dispatchers.IO) {
                val readBuffer = ByteArray(16 * 1024)
                while (isActive && (System.currentTimeMillis() - startMs) < durationMs) {
                    val dlUrl = buildDownloadUrl(server, workerIndex)
                    val request = Request.Builder()
                        .url(dlUrl)
                        .cacheControl(CacheControl.FORCE_NETWORK)
                        .get()
                        .build()
                    try {
                        transferClient.newCall(request).execute().use { resp ->
                            if (!resp.isSuccessful && resp.code != 206) {
                                delay(120)
                                return@use
                            }
                            val source = resp.body?.source() ?: return@use
                            val stream = source.inputStream()
                            while (isActive && (System.currentTimeMillis() - startMs) < durationMs) {
                                val read = stream.read(readBuffer)
                                if (read <= 0) break
                                totalBytes.addAndGet(read.toLong())
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        delay(120)
                    }
                }
            }
        }

        val latencyProbeJob = launch(Dispatchers.IO) {
            delay(650)
            while (isActive && (System.currentTimeMillis() - startMs) < durationMs) {
                executeSingleWirePing(server.pingUrl)?.let { rtt ->
                    synchronized(loadedLatencies) { loadedLatencies.add(rtt) }
                }
                delay(750)
            }
        }

        var prevBytes = 0L
        var prevTimeMs = startMs
        var steadyStartBytes = 0L
        var steadyStartTimeMs = 0L
        var smoothedMbps = 0.0

        while (isActive) {
            delay(200)
            val nowMs = System.currentTimeMillis()
            val elapsedMs = nowMs - startMs
            val currentBytes = totalBytes.get()

            if (elapsedMs >= warmupMs && steadyStartTimeMs == 0L) {
                steadyStartBytes = currentBytes
                steadyStartTimeMs = nowMs
            }

            val deltaMs = (nowMs - prevTimeMs).coerceAtLeast(1L)
            val deltaBytes = (currentBytes - prevBytes).coerceAtLeast(0L)
            val instantMbps = (deltaBytes * 8.0) / (deltaMs / 1000.0) / 1_000_000.0
            smoothedMbps = if (smoothedMbps == 0.0) instantMbps else (smoothedMbps * 0.74 + instantMbps * 0.26)

            prevBytes = currentBytes
            prevTimeMs = nowMs

            samples.add(SpeedSample(elapsedMs, round2(smoothedMbps), TestPhase.DOWNLOAD))
            val currentLoadedLat = synchronized(loadedLatencies) {
                if (loadedLatencies.isNotEmpty()) round1(loadedLatencies.sorted().let { it[it.size / 2] }) else 0.0
            }
            val progress = (elapsedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            onProgress(progress, round2(smoothedMbps), samples.toList(), currentLoadedLat, currentBytes)

            if (elapsedMs >= durationMs) break
        }

        workerJobs.forEach { it.cancel() }
        latencyProbeJob.cancel()

        val finalBytes = totalBytes.get()
        val endMs = System.currentTimeMillis()
        val measuredDurationSec = if (steadyStartTimeMs > 0L && endMs > steadyStartTimeMs) {
            (endMs - steadyStartTimeMs) / 1000.0
        } else {
            ((endMs - startMs).coerceAtLeast(1L)) / 1000.0
        }
        val measuredBytes = if (steadyStartTimeMs > 0L) {
            (finalBytes - steadyStartBytes).coerceAtLeast(0L)
        } else {
            finalBytes
        }

        val finalMbps = round2((measuredBytes * 8.0) / measuredDurationSec / 1_000_000.0)
        val finalLoadedLat = synchronized(loadedLatencies) {
            if (loadedLatencies.isNotEmpty()) round1(loadedLatencies.sorted().let { it[it.size / 2] }) else 0.0
        }

        TransferResult(finalMbps, finalLoadedLat, samples, finalBytes)
    }

    /**
     * Server-ACK Verified Real Upload Measurement:
     * Sends discrete adaptive HTTP POST chunks (128 KB warmup -> 256 KB..1.5 MB scaled to speed)
     * and credits bytes ONLY AFTER receiving HTTP 200/204 response from the server, completely
     * eliminating phantom >100 Mbps OS TCP socket-buffer (SO_SNDBUF) spikes.
     */
    private suspend fun measureUploadWithLoadedLatency(
        server: SpeedServer,
        durationMs: Long,
        onProgress: suspend (Float, Double, List<SpeedSample>, Double, Long) -> Unit
    ): TransferResult = coroutineScope {
        val warmupMs = 1200L
        val concurrency = 3
        val confirmedBytes = AtomicLong(0L)
        val estimatedMbpsRef = AtomicLong(10_000L) // Fixed-point * 1000 for adaptive chunk sizing
        val confirmedChunks = mutableListOf<ConfirmedChunk>()
        val loadedLatencies = mutableListOf<Double>()
        val samples = mutableListOf<SpeedSample>()
        val startMs = System.currentTimeMillis()

        val workerJobs = List(concurrency) {
            launch(Dispatchers.IO) {
                var chunkIndex = 0
                while (isActive && (System.currentTimeMillis() - startMs) < durationMs) {
                    val elapsed = System.currentTimeMillis() - startMs
                    val estMbps = estimatedMbpsRef.get() / 1000.0
                    val chunkBytes = chooseAdaptiveUploadChunkBytes(
                        isWarmup = elapsed < warmupMs || chunkIndex == 0,
                        estimatedMbps = estMbps
                    )
                    chunkIndex++

                    val body = createBoundedUploadBody(chunkBytes)
                    val sep = if (server.uploadUrl.contains("?")) "&" else "?"
                    val request = Request.Builder()
                        .url("${server.uploadUrl}${sep}r=${System.nanoTime()}")
                        .cacheControl(CacheControl.FORCE_NETWORK)
                        .post(body)
                        .build()

                    val reqStartNs = System.nanoTime()
                    try {
                        transferClient.newCall(request).execute().use { resp ->
                            resp.body?.close()
                            val reqDoneMs = System.currentTimeMillis()
                            val wireMs = (System.nanoTime() - reqStartNs) / 1_000_000.0
                            if ((resp.isSuccessful || resp.code == 204) && wireMs > 0.5) {
                                // Only credit bytes AFTER full server HTTP response ACK!
                                confirmedBytes.addAndGet(chunkBytes)
                                val chunkMbps = (chunkBytes * 8.0) / (wireMs / 1000.0) / 1_000_000.0
                                estimatedMbpsRef.set((chunkMbps * 1000.0).toLong().coerceIn(500L, 2_000_000L))
                                synchronized(confirmedChunks) {
                                    confirmedChunks.add(ConfirmedChunk(reqDoneMs, chunkBytes, wireMs))
                                }
                            } else {
                                delay(120)
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        delay(120)
                    }
                }
            }
        }

        val latencyProbeJob = launch(Dispatchers.IO) {
            delay(650)
            while (isActive && (System.currentTimeMillis() - startMs) < durationMs) {
                executeSingleWirePing(server.pingUrl)?.let { rtt ->
                    synchronized(loadedLatencies) { loadedLatencies.add(rtt) }
                }
                delay(750)
            }
        }

        var steadyStartBytes = 0L
        var steadyStartTimeMs = 0L
        var smoothedMbps = 0.0

        while (isActive) {
            delay(200)
            val nowMs = System.currentTimeMillis()
            val elapsedMs = nowMs - startMs
            val currentConfirmed = confirmedBytes.get()

            if (elapsedMs >= warmupMs && steadyStartTimeMs == 0L) {
                steadyStartBytes = currentConfirmed
                steadyStartTimeMs = nowMs
            }

            // Compute live speed strictly from server-confirmed chunks inside a sliding 2.2s window
            val instantMbps = synchronized(confirmedChunks) {
                val windowStart = nowMs - 2200L
                val recent = confirmedChunks.filter { it.completedAtMs >= windowStart && it.completedAtMs >= startMs + 400L }
                if (recent.isNotEmpty()) {
                    val sumBytes = recent.sumOf { it.bytes }
                    val spanSec = ((nowMs - maxOf(windowStart, startMs)).coerceAtLeast(350L)) / 1000.0
                    (sumBytes * 8.0) / spanSec / 1_000_000.0
                } else {
                    val postWarmBytes = (currentConfirmed - steadyStartBytes).coerceAtLeast(0L)
                    if (steadyStartTimeMs > 0L && nowMs > steadyStartTimeMs && postWarmBytes > 0L) {
                        (postWarmBytes * 8.0) / ((nowMs - steadyStartTimeMs) / 1000.0) / 1_000_000.0
                    } else if (currentConfirmed > 0L && elapsedMs > 300L) {
                        (currentConfirmed * 8.0) / (elapsedMs / 1000.0) / 1_000_000.0
                    } else 0.0
                }
            }

            smoothedMbps = if (smoothedMbps == 0.0) instantMbps else (smoothedMbps * 0.72 + instantMbps * 0.28)
            samples.add(SpeedSample(elapsedMs, round2(smoothedMbps), TestPhase.UPLOAD))

            val currentLoadedLat = synchronized(loadedLatencies) {
                if (loadedLatencies.isNotEmpty()) round1(loadedLatencies.sorted().let { it[it.size / 2] }) else 0.0
            }
            val progress = (elapsedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            onProgress(progress, round2(smoothedMbps), samples.toList(), currentLoadedLat, currentConfirmed)

            if (elapsedMs >= durationMs) break
        }

        workerJobs.forEach { it.cancel() }
        latencyProbeJob.cancel()

        val finalBytes = confirmedBytes.get()
        val endMs = System.currentTimeMillis()

        val postWarmBytes = if (steadyStartTimeMs > 0L) {
            (finalBytes - steadyStartBytes).coerceAtLeast(0L)
        } else {
            finalBytes
        }

        val finalMbps = if (steadyStartTimeMs > 0L && endMs > steadyStartTimeMs && postWarmBytes > 0L) {
            val durSec = (endMs - steadyStartTimeMs) / 1000.0
            round2((postWarmBytes * 8.0) / durSec / 1_000_000.0)
        } else {
            val durSec = ((endMs - startMs).coerceAtLeast(1L)) / 1000.0
            round2((finalBytes * 8.0) / durSec / 1_000_000.0)
        }

        val finalLoadedLat = synchronized(loadedLatencies) {
            if (loadedLatencies.isNotEmpty()) round1(loadedLatencies.sorted().let { it[it.size / 2] }) else 0.0
        }

        TransferResult(finalMbps, finalLoadedLat, samples, finalBytes)
    }

    internal fun chooseAdaptiveUploadChunkBytes(isWarmup: Boolean, estimatedMbps: Double): Long {
        if (isWarmup) return 128L * 1024L
        return when {
            estimatedMbps >= 150.0 -> 1536L * 1024L
            estimatedMbps >= 60.0 -> 1024L * 1024L
            estimatedMbps >= 20.0 -> 512L * 1024L
            estimatedMbps >= 5.0 -> 256L * 1024L
            else -> 128L * 1024L
        }
    }

    private fun buildDownloadUrl(server: SpeedServer, workerIndex: Int): String {
        val base = server.downloadUrl
        val sep = if (base.contains("?")) "&" else "?"
        return when (server.provider) {
            ServerProvider.CLOUDFLARE -> {
                val bytes = 25_000_000L
                "${base}${sep}bytes=$bytes&w=$workerIndex&r=${System.nanoTime()}"
            }
            ServerProvider.LIBRESPEED -> {
                if (base.contains("ckSize=")) {
                    "${base}${sep}w=$workerIndex&r=${System.nanoTime()}"
                } else {
                    "${base}${sep}ckSize=100&w=$workerIndex&r=${System.nanoTime()}"
                }
            }
            ServerProvider.OOKLA, ServerProvider.CUSTOM -> "${base}${sep}w=$workerIndex&r=${System.nanoTime()}"
        }
    }

    private fun createBoundedUploadBody(payloadSizeBytes: Long): RequestBody = object : RequestBody() {
        override fun contentType() = "application/octet-stream".toMediaType()
        override fun contentLength(): Long = payloadSizeBytes

        override fun writeTo(sink: BufferedSink) {
            var remaining = payloadSizeBytes
            while (remaining > 0) {
                val toWrite = minOf(remaining, uploadChunkBuffer.size.toLong()).toInt()
                sink.write(uploadChunkBuffer, 0, toWrite)
                remaining -= toWrite
            }
            sink.flush()
        }
    }

    private fun round1(value: Double): Double = (value * 10.0).roundToInt() / 10.0
    private fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
