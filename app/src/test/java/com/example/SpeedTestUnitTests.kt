package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.SpeedTestDatabase
import com.example.data.local.SpeedTestRepository
import com.example.model.QualityTier
import com.example.model.ServerProvider
import com.example.model.TestResult
import com.example.network.DnsBenchmarkService
import com.example.network.QualityEvaluator
import com.example.network.ServerVerifier
import com.example.network.SpeedTestEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SpeedTestUnitTests {

    private lateinit var db: SpeedTestDatabase
    private lateinit var repo: SpeedTestRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, SpeedTestDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = SpeedTestRepository(db.speedTestDao())
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun qualityEvaluator_highSpeedLowLatency_returnsExcellent() {
        val eval = QualityEvaluator.evaluate(
            downloadMbps = 250.0,
            uploadMbps = 95.0,
            pingMs = 14.0,
            jitterMs = 2.0,
            packetLossPercent = 0.0,
            loadedLatencyMs = 22.0
        )
        assertEquals(QualityTier.EXCELLENT, eval.overallTier)
        assertEquals(QualityTier.EXCELLENT, eval.gaming.tier)
        assertEquals(QualityTier.EXCELLENT, eval.streaming.tier)
        assertTrue(eval.overallScore >= 85)
    }

    @Test
    fun qualityEvaluator_highLossAndLatency_degradesGamingScore() {
        val eval = QualityEvaluator.evaluate(
            downloadMbps = 18.0,
            uploadMbps = 3.0,
            pingMs = 135.0,
            jitterMs = 32.0,
            packetLossPercent = 4.0,
            loadedLatencyMs = 240.0
        )
        assertEquals(QualityTier.POOR, eval.gaming.tier)
    }

    @Test
    fun qualityEvaluator_bufferbloatGrade_mapsLatencyDeltasAccurately() {
        assertEquals("--", QualityEvaluator.computeBufferbloatGrade(0.0, 20.0))
        assertEquals("A+", QualityEvaluator.computeBufferbloatGrade(18.0, 21.0))
        assertEquals("A", QualityEvaluator.computeBufferbloatGrade(20.0, 34.0))
        assertEquals("B", QualityEvaluator.computeBufferbloatGrade(20.0, 62.0))
        assertEquals("C", QualityEvaluator.computeBufferbloatGrade(20.0, 120.0))
        assertEquals("D", QualityEvaluator.computeBufferbloatGrade(20.0, 230.0))
        assertEquals("F", QualityEvaluator.computeBufferbloatGrade(20.0, 380.0))
    }

    @Test
    fun serverVerifier_parsesLibreSpeedDirectoryJsonCorrectly() {
        val sampleJson = """
            [
              {
                "name": "Frankfurt, Germany (LibreSpeed)",
                "server": "//fra.example.org/backend/",
                "dlURL": "garbage.php",
                "ulURL": "empty.php",
                "pingURL": "empty.php"
              },
              {
                "name": "Insecure HTTP Node",
                "server": "http://insecure.example.org/",
                "dlURL": "garbage.php",
                "ulURL": "empty.php",
                "pingURL": "empty.php"
              }
            ]
        """.trimIndent()

        val verifier = ServerVerifier()
        val parsed = verifier.parseLibreSpeedDirectory(sampleJson, limit = 5)
        assertEquals(1, parsed.size)
        val node = parsed.first()
        assertEquals("Frankfurt", node.city)
        assertEquals("Germany", node.country)
        assertEquals("https://fra.example.org/backend/garbage.php", node.downloadUrl)
        assertEquals("https://fra.example.org/backend/empty.php", node.uploadUrl)
    }

    @Test
    fun serverVerifier_parsesOoklaServersJsonCorrectly() {
        val sampleJson = """
            [
              {
                "id": "12345",
                "name": "Baghdad",
                "country": "Iraq",
                "sponsor": "Earthlink Telecom",
                "host": "speedtest1.earthlinktele.com:8080",
                "url": "http://speedtest1.earthlinktele.com:8080/speedtest/upload.php"
              }
            ]
        """.trimIndent()

        val verifier = ServerVerifier()
        val parsed = verifier.parseOoklaServersJson(sampleJson, limit = 5)
        assertEquals(1, parsed.size)
        val node = parsed.first()
        assertEquals("ookla-12345", node.id)
        assertEquals(ServerProvider.OOKLA, node.provider)
        assertEquals("Earthlink Telecom (Baghdad)", node.name)
        assertEquals("Baghdad", node.city)
        assertEquals("Iraq", node.country)
        assertEquals("http://speedtest1.earthlinktele.com:8080/latency.txt", node.pingUrl)
        assertEquals("http://speedtest1.earthlinktele.com:8080/speedtest/upload.php", node.uploadUrl)
    }

    @Test
    fun speedTestEngine_adaptiveUploadChunk_scalesWithoutHugeBuffers() {
        val engine = SpeedTestEngine(ServerVerifier(), DnsBenchmarkService())
        assertEquals(128L * 1024L, engine.chooseAdaptiveUploadChunkBytes(isWarmup = true, estimatedMbps = 200.0))
        assertEquals(256L * 1024L, engine.chooseAdaptiveUploadChunkBytes(isWarmup = false, estimatedMbps = 12.0))
        assertEquals(512L * 1024L, engine.chooseAdaptiveUploadChunkBytes(isWarmup = false, estimatedMbps = 35.0))
        assertEquals(1024L * 1024L, engine.chooseAdaptiveUploadChunkBytes(isWarmup = false, estimatedMbps = 85.0))
        assertEquals(1536L * 1024L, engine.chooseAdaptiveUploadChunkBytes(isWarmup = false, estimatedMbps = 220.0))
    }

    @Test
    fun roomRepository_savesAndDeletesResults() = runBlocking {
        val result = TestResult(
            timestamp = 1700000000000L,
            serverId = "cf-global",
            serverName = "Cloudflare Speed Edge",
            serverLocation = "Nearest Edge PoP, Global Anycast",
            serverProvider = ServerProvider.CLOUDFLARE,
            downloadMbps = 185.4,
            uploadMbps = 64.2,
            pingMs = 18.5,
            jitterMs = 2.1,
            packetLossPercent = 0.0,
            idleLatencyMs = 18.5,
            downloadLoadedLatencyMs = 31.0,
            uploadLoadedLatencyMs = 29.0,
            dnsResponseMs = 14.2,
            connectionType = "Wi-Fi",
            ispName = "Example Fiber",
            publicIp = null
        )

        val insertedId = repo.saveTestResult(result)
        val stored = repo.testResults.first()
        assertEquals(1, stored.size)
        assertEquals(185.4, stored.first().downloadMbps, 0.01)

        repo.deleteTestResult(insertedId)
        val afterDelete = repo.testResults.first()
        assertTrue(afterDelete.isEmpty())
    }

    @Test
    fun gaugeScaleMapping_alignsWithNonLinearMarks() {
        assertEquals(0f, com.example.ui.components.speedToGaugeFraction(0.0, highRange = false), 0.001f)
        // 50 Mbps is the 6th mark out of 8 segments (index 6 / 8 = 0.75)
        assertEquals(0.75f, com.example.ui.components.speedToGaugeFraction(50.0, highRange = false), 0.001f)
        // 100 Mbps is the top mark on standard scale
        assertEquals(1.0f, com.example.ui.components.speedToGaugeFraction(100.0, highRange = false), 0.001f)
    }

    @Test
    fun repository_includesEarthlinkWataniAndHayatIraqServers() {
        val ids = repo.builtInServers().map { it.id }
        assertTrue(ids.contains("cf-global"))
        assertTrue(ids.contains("iq-earthlink-bgw"))
        assertTrue(ids.contains("iq-watani-bgw"))
        assertTrue(ids.contains("iq-hayat-bgw"))
        assertTrue(ids.contains("ls-clouvider-fra"))
        assertTrue(ids.contains("ls-helsinki-fi"))
    }
}
