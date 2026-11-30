package fr.marstech.mtlinkspray.config

import fr.marstech.mtlinkspray.adapter.outbound.nats.NatsCronCluster
import fr.marstech.mtlinkspray.config.module.ConditionalOnModule
import fr.marstech.mtlinkspray.config.module.Module
import fr.marstech.mtlinkspray.domain.cron.CronJobService
import fr.marstech.mtlinkspray.domain.cron.LocalCronCluster
import fr.marstech.mtlinkspray.domain.cron.CronSchedulerPort
import fr.marstech.mtlinkspray.domain.cron.CronStore
import fr.marstech.mtlinkspray.domain.shared.ApiKeyResolver
import fr.marstech.mtlinkspray.domain.shared.MailPort
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.ApplicationListener
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import fr.marstech.mtlinkspray.domain.cron.WebhookClient

/** `mt.link-spray.cron.*` read by the service; `run-retention-days` is read by `MongoCronStore`. */
@ConfigurationProperties("mt.link-spray.cron")
data class CronProperties(val maxJobsPerNamespace: Int = 20)

/**
 * The cron job service with its limit, started once the application is ready (ADR 0007). With NATS on, the
 * instances share one lease (ADR 0008, step B); without it, this instance schedules alone.
 */
@ConditionalOnModule(Module.CRON)
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CronProperties::class)
class CronJobConfig {

    @Bean(destroyMethod = "stop")
    fun cronJobService(
        store: CronStore,
        cron: CronSchedulerPort,
        apiKeyResolver: ApiKeyResolver,
        mailPort: MailPort,
        webhook: WebhookClient,
        p: CronProperties,
        nats: ObjectProvider<NatsModuleRegistry>,
    ) = CronJobService(
        store, cron, apiKeyResolver, mailPort, webhook, p.maxJobsPerNamespace,
        nats.ifAvailable?.let(::NatsCronCluster) ?: LocalCronCluster,
    )

    // A listener bean, not @EventListener: the service is a plain class built here.
    @Bean
    fun cronJobStartup(service: CronJobService) = ApplicationListener<ApplicationReadyEvent> { service.start() }
}
