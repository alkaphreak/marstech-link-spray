package fr.marstech.mtlinkspray.domain.cron
import fr.marstech.mtlinkspray.adapter.outbound.http.JdkWebhookClient
import fr.marstech.mtlinkspray.domain.shared.ApiKeyResolver
import fr.marstech.mtlinkspray.domain.shared.MailPort
import fr.marstech.mtlinkspray.domain.shared.ApiCaller
import fr.marstech.mtlinkspray.adapter.outbound.mongo.cron.CronJobEntity
import fr.marstech.mtlinkspray.adapter.outbound.mongo.cron.CronRunEntity
import fr.marstech.mtlinkspray.adapter.outbound.mongo.cron.CronJobRepository
import fr.marstech.mtlinkspray.adapter.outbound.mongo.cron.CronRunRepository
import fr.marstech.mtlinkspray.adapter.outbound.mongo.cron.MongoCronStore
import fr.marstech.mtlinkspray.adapter.outbound.scheduler.SpringCronScheduler
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.data.mongodb.core.MongoTemplate
import org.bson.Document
import org.springframework.data.mongodb.core.FindAndModifyOptions
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.net.InetAddress
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.*

class CronJobServiceTest {

    private val jobRepository: CronJobRepository = mock()
    private val runRepository: CronRunRepository = mock()
    private val apiKeyResolver: ApiKeyResolver = mock()
    private val mailPort: MailPort = mock()
    private val httpClient: HttpClient = mock()
    private val mongoTemplate: MongoTemplate = mock()
    private val scheduler = SpringCronScheduler()
    private lateinit var service: CronJobService

    private val job = CronJobEntity(
        id = "job-1", namespace = "ns", name = "ping", schedule = "0 */5 * * * *", method = "GET",
        url = "https://example.com/health", timeoutSeconds = 1, failureThreshold = 3,
    )

    private val key = ApiCaller(apiKeyId = "key-1", namespace = "ns")

    @BeforeEach
    fun setUp() {
        service = CronJobService(MongoCronStore(jobRepository, runRepository, mongoTemplate, 30), scheduler, apiKeyResolver, mailPort, JdkWebhookClient(httpClient), 2)
        service.resolve = { arrayOf(InetAddress.getByName("93.184.215.14")) }
        whenever(apiKeyResolver.resolve("key")).thenReturn(key)
        whenever(apiKeyResolver.isNamespaceEnabled("ns")).thenReturn(true)
        whenever(jobRepository.save(any<CronJobEntity>())).thenAnswer { it.arguments[0] }
    }

    @AfterEach
    fun tearDown() = service.stop()

    private fun request(
        name: String, schedule: String, url: String, isEnabled: Boolean = true, headers: Map<String, String> = emptyMap(),
    ) = CronJobDraft(name, schedule, "GET", url, headers, null, 10, 3, isEnabled)

    private fun givenResponse(status: Int) {
        val response: HttpResponse<InputStream> = mock()
        whenever(response.statusCode()).thenReturn(status)
        whenever(response.body()).thenReturn(InputStream.nullInputStream())
        whenever(httpClient.sendAsync(any<HttpRequest>(), any<HttpResponse.BodyHandler<InputStream>>()))
            .thenReturn(CompletableFuture.completedFuture(response))
    }

    // The atomic update returns the counter as stored after the run.
    private fun givenStoredJob(failuresAfterRun: Int) {
        whenever(jobRepository.findById("job-1")).thenReturn(Optional.of(job))
        whenever(mongoTemplate.findAndModify(any<Query>(), any<Update>(), any<FindAndModifyOptions>(), eq(CronJobEntity::class.java)))
            .thenReturn(job.copy(consecutiveFailures = failuresAfterRun))
    }

    private fun storedUpdate(): Document =
        argumentCaptor<Update>().apply { verify(mongoTemplate).findAndModify(any<Query>(), capture(), any<FindAndModifyOptions>(), eq(CronJobEntity::class.java)) }
            .firstValue.updateObject

    @Test
    fun shouldResetFailuresWhenRunSucceeds() {
        // Given
        givenStoredJob(failuresAfterRun = 0)
        givenResponse(204)
        // When
        service.execute("job-1")
        // Then
        assertEquals(0, (storedUpdate()["\$set"] as Document)["consecutiveFailures"])
        verify(mailPort, never()).sendMail(any(), any())
    }

    @Test
    fun shouldSendOneAlertWhenFailuresReachThreshold() {
        // Given
        givenStoredJob(failuresAfterRun = 3)
        givenResponse(503)
        // When
        service.execute("job-1")
        // Then
        val run = argumentCaptor<CronRunEntity>().apply { verify(runRepository).save(capture()) }.firstValue
        assertEquals(CronRunStatus.FAILED, run.status)
        assertEquals(503, run.httpStatus)
        assertEquals(1, (storedUpdate()["\$inc"] as Document)["consecutiveFailures"])
        verify(mailPort).sendMail(any(), any())
    }

    @Test
    fun shouldAlertOnStoredThresholdWhenChangedDuringRun() {
        // Given: the job had threshold 3 when the run started, a PUT lowered it to 1
        whenever(jobRepository.findById("job-1")).thenReturn(Optional.of(job))
        whenever(mongoTemplate.findAndModify(any<Query>(), any<Update>(), any<FindAndModifyOptions>(), eq(CronJobEntity::class.java)))
            .thenReturn(job.copy(consecutiveFailures = 1, failureThreshold = 1))
        givenResponse(500)
        // When
        service.execute("job-1")
        // Then
        verify(mailPort).sendMail(any(), any())
    }

    @Test
    fun shouldSkipRunWhenJobDisabledSinceScheduling() {
        // Given
        whenever(jobRepository.findById("job-1")).thenReturn(Optional.of(job.copy(isEnabled = false)))
        // When
        service.execute("job-1")
        // Then
        verify(httpClient, never()).sendAsync(any<HttpRequest>(), any<HttpResponse.BodyHandler<InputStream>>())
        verify(runRepository, never()).save(any<CronRunEntity>())
    }

    @Test
    fun shouldNotAlertAgainPastThreshold() {
        // Given
        givenStoredJob(failuresAfterRun = 4)
        givenResponse(500)
        // When
        service.execute("job-1")
        // Then
        verify(mailPort, never()).sendMail(any(), any())
    }

    @Test
    fun shouldKeepRecordingWhenAlertMailFails() {
        // Given
        givenStoredJob(failuresAfterRun = 3)
        givenResponse(500)
        whenever(mailPort.sendMail(any(), any())).thenThrow(RuntimeException("smtp down"))
        // When
        service.execute("job-1")
        // Then
        verify(runRepository).save(any<CronRunEntity>())
    }

    @Test
    fun shouldFailRunWithoutCallingWhenHostNowResolvesPrivate() {
        // Given
        givenStoredJob(failuresAfterRun = 1)
        service.resolve = { arrayOf(InetAddress.getByName("10.0.0.5")) }
        // When
        service.execute("job-1")
        // Then
        verify(httpClient, never()).sendAsync(any<HttpRequest>(), any<HttpResponse.BodyHandler<InputStream>>())
        assertEquals(1, (storedUpdate()["\$inc"] as Document)["consecutiveFailures"])
    }

    @Test
    fun shouldRecordTimeoutWhenResponseNeverComes() {
        // Given
        givenStoredJob(failuresAfterRun = 1)
        whenever(httpClient.sendAsync(any<HttpRequest>(), any<HttpResponse.BodyHandler<InputStream>>())).thenReturn(CompletableFuture())
        // When
        service.execute("job-1")
        // Then
        val run = argumentCaptor<CronRunEntity>().apply { verify(runRepository).save(capture()) }.firstValue
        assertEquals("Timeout after 1 s", run.error)
    }

    @Test
    fun shouldRecordGenericErrorWhenConnectionFails() {
        // Given
        givenStoredJob(failuresAfterRun = 1)
        whenever(httpClient.sendAsync(any<HttpRequest>(), any<HttpResponse.BodyHandler<InputStream>>()))
            .thenReturn(CompletableFuture.failedFuture(java.net.ConnectException("Connection refused: 10.0.0.1:22")))
        // When
        service.execute("job-1")
        // Then
        val run = argumentCaptor<CronRunEntity>().apply { verify(runRepository).save(capture()) }.firstValue
        assertEquals("Connection failed", run.error)
    }

    @Test
    fun shouldSurviveJobLoadingFailureAtStartup() {
        whenever(jobRepository.findByIsEnabledTrue()).thenThrow(RuntimeException("mongo down"))
        service.start()
        assertEquals(emptyMap<String, String>(), service.scheduled())
    }

    @Test
    fun shouldRecordTimeoutWhenClientTimesOut() {
        givenStoredJob(failuresAfterRun = 1)
        whenever(httpClient.sendAsync(any<HttpRequest>(), any<HttpResponse.BodyHandler<InputStream>>()))
            .thenReturn(CompletableFuture.failedFuture(java.net.http.HttpTimeoutException("request timed out")))
        service.execute("job-1")
        val run = argumentCaptor<CronRunEntity>().apply { verify(runRepository).save(capture()) }.firstValue
        assertEquals("Timeout after 1 s", run.error)
    }

    @Test
    fun shouldNotAlertWhenJobDeletedDuringRun() {
        // Given: found before the call, gone when the run state is written
        whenever(jobRepository.findById("job-1")).thenReturn(Optional.of(job.copy(failureThreshold = 1)))
        givenResponse(500)
        // When
        service.execute("job-1")
        // Then
        verify(mailPort, never()).sendMail(any(), any())
    }

    @Test
    fun shouldSkipRunWhenApiKeyDisabled() {
        // Given
        givenStoredJob(failuresAfterRun = 0)
        whenever(apiKeyResolver.isNamespaceEnabled("ns")).thenReturn(false)
        // When
        service.execute("job-1")
        // Then
        verify(httpClient, never()).sendAsync(any<HttpRequest>(), any<HttpResponse.BodyHandler<InputStream>>())
        verify(runRepository, never()).save(any<CronRunEntity>())
    }

    @Test
    fun shouldIgnoreRunOfDeletedJob() {
        whenever(jobRepository.findById("job-1")).thenReturn(Optional.empty())
        service.execute("job-1")
        verify(runRepository, never()).save(any<CronRunEntity>())
    }

    @Test
    fun shouldCreateAndScheduleJobInCallerNamespace() {
        // Given
        whenever(jobRepository.countByNamespace("ns")).thenReturn(0)
        // When
        val created = service.create("key", request(name = "ping", schedule = "0 */5 * * * *", url = "https://example.com"))
        // Then
        assertEquals("ns", created.namespace)
        assertNotNull(service.nextRunAt(created))
    }

    @Test
    fun shouldNotScheduleDisabledJob() {
        whenever(jobRepository.countByNamespace("ns")).thenReturn(0)
        val created = service.create("key", request(name = "ping", schedule = "0 */5 * * * *", url = "https://example.com", isEnabled = false))
        assertNull(service.nextRunAt(created))
    }

    @Test
    fun shouldRejectCreationPastNamespaceLimit() {
        whenever(jobRepository.countByNamespace("ns")).thenReturn(2)
        assertThrows<IllegalArgumentException> {
            service.create("key", request(name = "ping", schedule = "0 */5 * * * *", url = "https://example.com"))
        }
    }

    @Test
    fun shouldRejectRestrictedHeaderAtCreation() {
        whenever(jobRepository.countByNamespace("ns")).thenReturn(0)
        assertThrows<IllegalArgumentException> {
            service.create("key", request(name = "ping", schedule = "0 */5 * * * *", url = "https://example.com", headers = mapOf("Host" to "internal")))
        }
    }

    @Test
    fun shouldResetFailuresAndUnscheduleOnUpdate() {
        // Given
        whenever(jobRepository.findByIdAndNamespace("job-1", "ns")).thenReturn(Optional.of(job.copy(consecutiveFailures = 5)))
        // When
        val updated = service.update("key", "job-1", request(name = "ping", schedule = "0 0 * * * *", url = "https://example.com", isEnabled = false))
        // Then
        assertEquals(0, updated.consecutiveFailures)
        assertEquals("0 0 * * * *", updated.schedule)
        assertNull(service.nextRunAt(updated))
    }

    @Test
    fun shouldPauseJobWhoseHostNoLongerResolves() {
        // Given
        whenever(jobRepository.findByIdAndNamespace("job-1", "ns")).thenReturn(Optional.of(job))
        service.resolve = { throw java.net.UnknownHostException(it) }
        // When
        val updated = service.update("key", "job-1", request(name = job.name, schedule = job.schedule, url = job.url, isEnabled = false))
        // Then
        assertEquals(false, updated.isEnabled)
    }

    @Test
    fun shouldRejectUpdateToUnresolvableNewUrl() {
        // Given
        whenever(jobRepository.findByIdAndNamespace("job-1", "ns")).thenReturn(Optional.of(job))
        service.resolve = { throw java.net.UnknownHostException(it) }
        // When / Then
        assertThrows<IllegalArgumentException> {
            service.update("key", "job-1", request(name = job.name, schedule = job.schedule, url = "https://other.example.com"))
        }
    }

    @Test
    fun shouldDeleteJobAndItsRuns() {
        whenever(jobRepository.findByIdAndNamespace("job-1", "ns")).thenReturn(Optional.of(job))
        service.delete("key", "job-1")
        verify(jobRepository).deleteById("job-1")
        verify(runRepository).deleteByJobId("job-1")
    }

    @Test
    fun shouldHideJobOfAnotherNamespace() {
        whenever(jobRepository.findByIdAndNamespace("job-1", "ns")).thenReturn(Optional.empty())
        assertThrows<NoSuchElementException> { service.get("key", "job-1") }
    }

    @Test
    fun shouldScheduleEnabledJobsAtStartup() {
        whenever(jobRepository.findByIsEnabledTrue()).thenReturn(listOf(job))
        service.start()
        assertEquals(mapOf("job-1" to job.schedule), service.scheduled())
    }

    /** A lease the test hands out or takes back, and the published events. */
    private class FakeCluster(var held: Boolean) : CronClusterPort {
        val published = mutableListOf<String>()
        var handler: ((String) -> Unit)? = null
        override fun holdLease() = held
        override fun publishChanged(jobId: String) { published += jobId }
        override fun onChanged(handler: (String) -> Unit) { this.handler = handler }
    }

    private fun clustered(cluster: FakeCluster) =
        CronJobService(MongoCronStore(jobRepository, runRepository, mongoTemplate, 30), scheduler, apiKeyResolver, mailPort, JdkWebhookClient(httpClient), 2, cluster)

    @Test
    fun shouldDropEveryJobWhenLeaseIsLost() {
        // Given a holder with one job
        whenever(jobRepository.findByIsEnabledTrue()).thenReturn(listOf(job))
        val cluster = FakeCluster(held = true)
        val holder = clustered(cluster).apply { start() }
        assertEquals(setOf("job-1"), holder.scheduled().keys)
        // When
        cluster.held = false
        holder.tick()
        // Then
        assertEquals(emptyMap<String, String>(), holder.scheduled())
    }

    @Test
    fun shouldPublishButNotScheduleEditOutsideLeaseHolder() {
        // Given an instance without the lease
        whenever(jobRepository.countByNamespace("ns")).thenReturn(0)
        val cluster = FakeCluster(held = false)
        val other = clustered(cluster).apply { start() }
        // When
        val created = other.create("key", request(name = "ping", schedule = "0 */5 * * * *", url = "https://example.com"))
        // Then: the holder hears of it, this instance answers nextRunAt from the expression alone
        assertEquals(listOf(created.id), cluster.published)
        assertEquals(emptyMap<String, String>(), other.scheduled())
        assertNotNull(other.nextRunAt(created))
    }

    @Test
    fun shouldRescheduleOrDropJobOnChangeEvent() {
        // Given a holder with no job yet
        val cluster = FakeCluster(held = true)
        val holder = clustered(cluster).apply { start() }
        // When another instance created job-1
        whenever(jobRepository.findById("job-1")).thenReturn(Optional.of(job))
        cluster.handler!!("job-1")
        // Then
        assertEquals(mapOf("job-1" to job.schedule), holder.scheduled())
        // When it was deleted
        whenever(jobRepository.findById("job-1")).thenReturn(Optional.empty())
        cluster.handler!!("job-1")
        // Then
        assertEquals(emptyMap<String, String>(), holder.scheduled())
    }

    @Test
    fun shouldApplyMissedEditAtResync() {
        // Given a holder scheduling job-1
        whenever(jobRepository.findByIsEnabledTrue()).thenReturn(listOf(job))
        val holder = clustered(FakeCluster(held = true)).apply { start() }
        // When its expression changed with no event, and a resync comes
        whenever(jobRepository.findByIsEnabledTrue()).thenReturn(listOf(job.copy(schedule = "0 0 * * * *")))
        repeat(CronJobService.RESYNC_TICKS) { holder.tick() }
        // Then
        assertEquals(mapOf("job-1" to "0 0 * * * *"), holder.scheduled())
    }
}
