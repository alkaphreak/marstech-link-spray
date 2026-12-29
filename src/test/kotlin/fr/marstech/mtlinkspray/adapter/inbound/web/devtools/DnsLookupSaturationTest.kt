package fr.marstech.mtlinkspray.adapter.inbound.web.devtools

import fr.marstech.mtlinkspray.domain.cron.CronStore
import fr.marstech.mtlinkspray.domain.devtools.DnsClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.bean.override.mockito.MockReset
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers.ofString
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS

/** MLS-301: with resolvers that never answer, a burst of lookups larger than the thread pool leaves the liveness check up. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
internal class DnsLookupSaturationTest(
    @param:Value("\${local.server.port}") private val port: Int,
    @param:Value("\${server.tomcat.threads.max}") private val requestThreads: Int,
) {

    @MockitoBean
    private lateinit var dnsClient: DnsClient

    // Same reason as in McpEndpointTest: no MongoDB for the cron store's startup calls
    @MockitoBean(reset = MockReset.NONE)
    private lateinit var cronStore: CronStore

    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()

    @Test
    fun shouldKeepAnsweringLivenessWhileLookupsHang() {
        // Given
        val burst = requestThreads + 10
        val refused = CountDownLatch(burst - ACCEPTED)
        val release = CountDownLatch(1)
        doAnswer { release.await(); listOf("1.2.3.4") }.whenever(dnsClient).query(any(), any(), any())

        // When
        val lookups = (1..burst).map {
            http.sendAsync(request("/api/dns?name=example.com"), ofString()).thenApply { response ->
                response.statusCode().also { status -> if (status == 503) refused.countDown() }
            }
        }

        // Then
        try {
            assertTrue(refused.await(20, SECONDS), "lookups beyond the limit are refused while the others hang")
            assertEquals(200, http.send(request("/actuator/health/liveness"), ofString()).statusCode())
        } finally {
            release.countDown()
        }
        CompletableFuture.allOf(*lookups.toTypedArray()).get(20, SECONDS)
        assertEquals(ACCEPTED, lookups.count { it.get() == 200 })
    }

    private fun request(path: String) =
        HttpRequest.newBuilder(URI("http://localhost:$port$path")).timeout(Duration.ofSeconds(30)).build()

    private companion object {
        const val ACCEPTED = 16
    }
}
