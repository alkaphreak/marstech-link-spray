package fr.marstech.mtlinkspray.adapter.outbound.scheduler
import fr.marstech.mtlinkspray.config.module.ConditionalOnModule
import fr.marstech.mtlinkspray.config.module.Module
import fr.marstech.mtlinkspray.domain.cron.CronSchedulerPort
import jakarta.annotation.PreDestroy
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler
import org.springframework.scheduling.support.CronExpression
import org.springframework.scheduling.support.CronTrigger
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.ScheduledFuture

/** Spring `CronExpression` parsing (6 fields, seconds first) and a private [ThreadPoolTaskScheduler], in UTC. */
@ConditionalOnModule(Module.CRON)
@Component
class SpringCronScheduler : CronSchedulerPort {

    // Not a bean: an Executor bean would switch off Boot's applicationTaskExecutor.
    // ponytail: one shared pool, each run is capped by its timeout (10 s max); per-namespace limits if namespaces grow
    private val scheduler = ThreadPoolTaskScheduler().apply {
        poolSize = 4
        setThreadNamePrefix("cron-")
        initialize()
    }

    // Own thread for repeat (the lease tick): busy job threads must not delay it past the lease TTL
    private val ticker = ThreadPoolTaskScheduler().apply {
        setThreadNamePrefix("cron-tick-")
        initialize()
    }

    @PreDestroy
    override fun shutdown() {
        ticker.shutdown()
        scheduler.shutdown()
    }

    override fun next(expression: String, after: LocalDateTime): LocalDateTime? = CronExpression.parse(expression).next(after)

    override fun schedule(expression: String, task: Runnable): ScheduledFuture<*>? =
        scheduler.schedule(task, CronTrigger(expression, ZoneOffset.UTC))

    override fun repeat(delay: Duration, task: Runnable): ScheduledFuture<*> =
        ticker.scheduleWithFixedDelay(task, Instant.now().plus(delay), delay)
}
