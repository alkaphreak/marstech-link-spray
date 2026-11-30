package fr.marstech.mtlinkspray.domain.cron
import fr.marstech.mtlinkspray.domain.shared.ApiKeyResolver
import fr.marstech.mtlinkspray.domain.shared.MailPort
import org.slf4j.LoggerFactory
import java.net.InetAddress
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledFuture

/**
 * Cron jobs (MLS-220, ADR 0003): stored through [CronStore], scheduled in memory by [CronSchedulerPort].
 * Only the instance holding the [CronClusterPort] lease schedules them (ADR 0008, step B): it loads every
 * job when it takes the lease, drops them all when it loses it, reschedules a job on each
 * [CronClusterPort.publishChanged] event and re-reads the store every [RESYNC_TICKS] ticks, so a lost event
 * costs a delay, not an edit.
 */
class CronJobService(
    private val store: CronStore,
    private val cron: CronSchedulerPort,
    private val apiKeyResolver: ApiKeyResolver,
    private val mailPort: MailPort,
    private val webhook: WebhookClient,
    private val maxJobsPerNamespace: Int,
    private val cluster: CronClusterPort = LocalCronCluster,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private class Scheduled(val schedule: String, val future: ScheduledFuture<*>)

    // Writes under lock: a lease change, an event and an API write never interleave
    private val lock = Any()
    private val futures = ConcurrentHashMap<String, Scheduled>()
    @Volatile
    private var holding = false
    private var ticks = 0
    internal var resolve: (String) -> Array<InetAddress> = InetAddress::getAllByName

    /** Tries for the lease now, then every [LEASE_TICK]; called once the application is ready. */
    fun start() {
        cluster.onChanged(::onChanged)
        tick()
        cron.repeat(LEASE_TICK, ::tick)
    }

    /** Takes, keeps or loses the lease; the holder also re-reads the store every [RESYNC_TICKS] ticks. */
    internal fun tick() {
        // Outside the lock: a slow NATS round trip must not block API writes waiting in onChanged
        val held = try {
            cluster.holdLease()
        } catch (e: RuntimeException) {
            log.warn("Cron lease check failed: {}", e.toString())
            false
        }
        synchronized(lock) { apply(held) }
    }

    private fun apply(held: Boolean) {
        when {
            held && !holding -> {
                holding = true
                ticks = 0
                resync()
                log.info("Cron lease taken, {} job(s) scheduled", futures.size)
            }
            !held && holding -> {
                holding = false
                futures.keys.toList().forEach(::cancel)
                log.warn("Cron lease lost, jobs unscheduled")
            }
            held && ++ticks % RESYNC_TICKS == 0 -> resync()
            else -> Unit
        }
    }

    /** Schedules what the store holds: new or re-enabled jobs, changed expressions; drops the others. */
    private fun resync() {
        val jobs = try {
            store.findEnabledJobs()
        } catch (e: RuntimeException) {
            return log.error("Cron jobs not reloaded, next try in {}", LEASE_TICK.multipliedBy(RESYNC_TICKS.toLong()), e)
        }
        val ids = jobs.mapTo(HashSet()) { it.id }
        futures.keys.filterNot(ids::contains).forEach(::cancel)
        jobs.filter { futures[it.id]?.schedule != it.schedule }.forEach(::reschedule)
    }

    /** A job was written or deleted, on this instance or another one. */
    internal fun onChanged(jobId: String): Unit = synchronized(lock) {
        if (!holding) return
        val job = try {
            store.findJob(jobId)
        } catch (e: RuntimeException) {
            return log.warn("Cron job {} not reloaded, the next resync will: {}", jobId, e.toString())
        }
        if (job?.isEnabled == true) reschedule(job) else cancel(jobId)
    }

    /** Job id to expression, for the tests. */
    internal fun scheduled(): Map<String, String> = futures.mapValues { it.value.schedule }

    /**
     * Stops the scheduler when the service bean is destroyed, before the store it depends on: a running
     * job never meets a closed MongoDB client.
     */
    fun stop() = cron.shutdown()

    fun list(apiKey: String?): List<CronJob> = store.findJobs(namespaceOf(apiKey))

    fun get(apiKey: String?, id: String): CronJob =
        store.findJob(namespaceOf(apiKey), id) ?: throw NoSuchElementException("Cron job $id not found")

    fun create(apiKey: String?, request: CronJobDraft): CronJob {
        val namespace = namespaceOf(apiKey)
        // ponytail: count then save is not atomic, concurrent POSTs can pass the limit by a few
        require(store.countJobs(namespace) < maxJobsPerNamespace) { "Limit of $maxJobsPerNamespace cron jobs reached" }
        validate(request)
        val job = with(request) {
            CronJob(
                namespace = namespace, name = name, schedule = schedule, method = method, url = url, headers = headers,
                body = body, timeoutSeconds = timeoutSeconds, failureThreshold = failureThreshold, isEnabled = isEnabled,
            )
        }
        return store.saveJob(job).also { changed(it.id) }
    }

    fun update(apiKey: String?, id: String, request: CronJobDraft): CronJob {
        val existing = get(apiKey, id)
        // Same URL: no DNS check now (each run checks it), so a job whose host stopped resolving can still be paused.
        validate(request, checkUrl = request.url != existing.url)
        // A changed target starts a fresh failure count.
        return store.saveJob(request.applyTo(existing).copy(consecutiveFailures = 0)).also { changed(it.id) }
    }

    fun delete(apiKey: String?, id: String) {
        val job = get(apiKey, id)
        store.deleteJob(job.id)
        store.deleteRuns(job.id)
        changed(job.id)
    }

    fun runs(apiKey: String?, id: String, limit: Int): List<CronRun> = store.findRuns(get(apiKey, id).id, limit)

    /** From the stored expression, so every instance answers it, not only the lease holder. */
    fun nextRunAt(job: CronJob): Instant? =
        if (job.isEnabled) cron.next(job.schedule, LocalDateTime.now(ZoneOffset.UTC))?.toInstant(ZoneOffset.UTC)
        else null

    /**
     * Runs a job once and records the result. Reads the job fresh so an API update made since scheduling applies.
     * Skipped, without a run record, while the namespace's API key is disabled.
     */
    fun execute(jobId: String) {
        val job = store.findJob(jobId)?.takeIf { it.isEnabled } ?: return
        // A disabled or deleted key stops its jobs, and re-enabling it resumes them.
        if (!apiKeyResolver.isNamespaceEnabled(job.namespace)) return
        val startedAt = Instant.now()
        val (httpStatus, error) = call(job)
        val status = if (error == null) CronRunStatus.OK else CronRunStatus.FAILED
        store.saveRun(CronRun(jobId = job.id, startedAt = startedAt, durationMs = Duration.between(startedAt, Instant.now()).toMillis(), status = status, httpStatus = httpStatus, error = error))
        // Atomic: an update resetting the counter during the call is not overwritten by a stale value.
        // Threshold read from the stored job too: a PUT during the call may have changed it.
        val stored = store.recordRunResult(job.id, startedAt, status) ?: return
        if (status == CronRunStatus.FAILED && stored.consecutiveFailures == stored.failureThreshold) alert(stored, stored.consecutiveFailures, error)
    }

    private fun call(job: CronJob): Pair<Int?, String?> {
        try {
            // Again at run time: DNS may have changed since creation.
            // ponytail: this lookup is outside the job timeout, and HttpClient resolves again (DNS rebinding); pin the IP with a custom resolver if the oracle matters
            CronJobValidator.validateUrl(job.url, resolve)
        } catch (e: IllegalArgumentException) {
            return null to (e.message ?: "Rejected URL")
        }
        return webhook.send(job.toWebhookRequest()).let { it.httpStatus to it.error }
    }

    private fun alert(job: CronJob, failures: Int, error: String?) = try {
        mailPort.sendMail(
            "[sol4.space cron] ${job.name} failed $failures times",
            "Job ${job.id} (${job.namespace}): ${job.method} ${job.url}\nLast error: $error\nNo new alert until it succeeds again.",
        )
    } catch (e: RuntimeException) {
        log.warn("Cron alert mail not sent for job {}: {}", job.id, e.toString())
    }

    private fun validate(request: CronJobDraft, checkUrl: Boolean = true) {
        CronJobValidator.validateSchedule(request.schedule, cron)
        if (checkUrl) CronJobValidator.validateUrl(request.url, resolve)
        require(request.headers.all { (k, v) -> k.length <= 256 && v.length <= 4096 }) { "Header name or value too long" }
        // A request the client cannot build (restricted header...) fails at 400 now, not at every run.
        webhook.check(with(request) { WebhookRequest(method, url, headers, body, timeoutSeconds) })
    }

    /** Reloads the job here when this instance holds the lease, and tells the holder elsewhere. */
    private fun changed(jobId: String) {
        onChanged(jobId)
        try {
            cluster.publishChanged(jobId)
        } catch (e: RuntimeException) {
            log.warn("Cron change of job {} not published, the holder's next resync applies it: {}", jobId, e.toString())
        }
    }

    // Callers hold the lock
    private fun reschedule(job: CronJob) {
        cancel(job.id)
        if (job.isEnabled && holding) {
            cron.schedule(job.schedule) { execute(job.id) }?.let { futures[job.id] = Scheduled(job.schedule, it) }
        }
    }

    private fun cancel(jobId: String) {
        futures.remove(jobId)?.future?.cancel(false)
    }

    private fun namespaceOf(apiKey: String?) = apiKeyResolver.resolve(apiKey).namespace

    private fun CronJobDraft.applyTo(base: CronJob) = base.copy(
        name = name, schedule = schedule, method = method, url = url, headers = headers, body = body,
        timeoutSeconds = timeoutSeconds, failureThreshold = failureThreshold, isEnabled = isEnabled,
    )

    private fun CronJob.toWebhookRequest() = WebhookRequest(method, url, headers, body, timeoutSeconds)

    companion object {
        // ponytail: fixed timings, a lease TTL of 30 s (NatsCronCluster) leaves 2 missed ticks; make them settings if a host needs others
        val LEASE_TICK: Duration = Duration.ofSeconds(10)
        const val RESYNC_TICKS = 30
    }
}
