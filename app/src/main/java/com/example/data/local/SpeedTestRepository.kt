package com.example.data.local

import com.example.model.ServerProvider
import com.example.model.SpeedServer
import com.example.model.TestResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SpeedTestRepository(private val dao: SpeedTestDao) {

    val testResults: Flow<List<TestResult>> = dao.observeTestResults()
        .map { list -> list.map { it.toDomain() } }

    val customServers: Flow<List<SpeedServer>> = dao.observeCustomServers()
        .map { list -> list.map { it.toDomain() } }

    suspend fun saveTestResult(result: TestResult): Long {
        return dao.insertTestResult(TestResultEntity.fromDomain(result))
    }

    suspend fun deleteTestResult(id: Long) {
        dao.deleteTestResultById(id)
    }

    suspend fun clearAllResults() {
        dao.deleteAllTestResults()
    }

    suspend fun saveCustomServer(server: SpeedServer) {
        dao.insertCustomServer(CustomServerEntity.fromDomain(server))
    }

    suspend fun deleteCustomServer(id: String) {
        dao.deleteCustomServerById(id)
    }

    /**
     * Built-in public speed test nodes:
     * - Cloudflare Global Anycast (routes to nearest Edge PoP including Iraq/Middle East/Europe)
     * - Iraqi ISP nodes (Earthlink, Al-Watani / الوطني للانترنت, Hayat FTTH Baghdad)
     *   supplemented by live Ookla + LibreSpeed directory discovery in ServerVerifier.
     * - Europe/US LibreSpeed nodes (Germany Frankfurt & Nuremberg, Finland Helsinki, UK, NL, US)
     * Every server starts UNCHECKED and is only marked AVAILABLE after live HTTP probe + DL verification.
     */
    fun builtInServers(): List<SpeedServer> = listOf(
        SpeedServer(
            id = "cf-global",
            name = "Cloudflare Speed Edge",
            country = "Global Anycast",
            city = "Nearest Edge PoP",
            provider = ServerProvider.CLOUDFLARE,
            host = "speed.cloudflare.com",
            pingUrl = "https://speed.cloudflare.com/__down?bytes=0",
            downloadUrl = "https://speed.cloudflare.com/__down",
            uploadUrl = "https://speed.cloudflare.com/__up",
            isCustom = false
        ),
        SpeedServer(
            id = "iq-earthlink-bgw",
            name = "Earthlink Telecom - Baghdad",
            country = "Iraq",
            city = "Baghdad",
            provider = ServerProvider.OOKLA,
            host = "speedtest1.earthlinktele.com:8080",
            pingUrl = "http://speedtest1.earthlinktele.com:8080/latency.txt",
            downloadUrl = "http://speedtest1.earthlinktele.com:8080/download?size=25000000",
            uploadUrl = "http://speedtest1.earthlinktele.com:8080/upload",
            isCustom = false
        ),
        SpeedServer(
            id = "iq-watani-bgw",
            name = "الوطني للانترنت - Al-Watani FTTH",
            country = "Iraq",
            city = "Baghdad",
            provider = ServerProvider.OOKLA,
            host = "speedtest2.earthlinktele.com:8080",
            pingUrl = "http://speedtest2.earthlinktele.com:8080/latency.txt",
            downloadUrl = "http://speedtest2.earthlinktele.com:8080/download?size=25000000",
            uploadUrl = "http://speedtest2.earthlinktele.com:8080/upload",
            isCustom = false
        ),
        SpeedServer(
            id = "iq-hayat-bgw",
            name = "Hayat FTTH - Baghdad",
            country = "Iraq",
            city = "Baghdad",
            provider = ServerProvider.OOKLA,
            host = "sp1.hayat-isp.net.prod.hosts.ooklaserver.net:8080",
            pingUrl = "http://sp1.hayat-isp.net.prod.hosts.ooklaserver.net:8080/latency.txt",
            downloadUrl = "http://sp1.hayat-isp.net.prod.hosts.ooklaserver.net:8080/download?size=25000000",
            uploadUrl = "http://sp1.hayat-isp.net.prod.hosts.ooklaserver.net:8080/upload",
            isCustom = false
        ),
        libreSpeedNode(
            id = "ls-clouvider-fra",
            name = "Clouvider Frankfurt",
            city = "Frankfurt",
            country = "Germany",
            base = "https://fra.speedtest.clouvider.net/backend"
        ),
        libreSpeedNode(
            id = "ls-nuremberg-de",
            name = "LibreSpeed Nuremberg",
            city = "Nuremberg",
            country = "Germany",
            base = "https://librespeed.lukas-heinrich.com"
        ),
        libreSpeedNode(
            id = "ls-helsinki-fi",
            name = "OpenSpeed Helsinki",
            city = "Helsinki",
            country = "Finland",
            base = "https://finew.openspeed.org/backend437"
        ),
        libreSpeedNode(
            id = "ls-clouvider-lon",
            name = "Clouvider London",
            city = "London",
            country = "United Kingdom",
            base = "https://lon.speedtest.clouvider.net/backend"
        ),
        libreSpeedNode(
            id = "ls-clouvider-ams",
            name = "Clouvider Amsterdam",
            city = "Amsterdam",
            country = "Netherlands",
            base = "https://ams.speedtest.clouvider.net/backend"
        ),
        libreSpeedNode(
            id = "ls-clouvider-nyc",
            name = "Clouvider New York",
            city = "New York",
            country = "United States",
            base = "https://nyc.speedtest.clouvider.net/backend"
        )
    )

    private fun libreSpeedNode(
        id: String,
        name: String,
        city: String,
        country: String,
        base: String
    ): SpeedServer {
        val clean = base.trimEnd('/')
        val host = runCatching { java.net.URI(clean).host ?: clean }.getOrDefault(clean)
        return SpeedServer(
            id = id,
            name = name,
            country = country,
            city = city,
            provider = ServerProvider.LIBRESPEED,
            host = host,
            pingUrl = "$clean/empty.php",
            downloadUrl = "$clean/garbage.php",
            uploadUrl = "$clean/empty.php",
            isCustom = false
        )
    }
}
