package fr.marstech.mtlinkspray.config

import fr.marstech.mtlinkspray.adapter.outbound.nats.NatsKvProxyManager
import fr.marstech.mtlinkspray.config.module.Module
import io.nats.client.Connection
import io.nats.client.ConnectionListener
import io.nats.client.Nats
import io.nats.client.Options
import io.nats.service.ServiceBuilder
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.SmartLifecycle
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment
import java.time.Duration

/**
 * `mt.link-spray.nats.*`: [credentials] is the instance's creds, a file path or the file content itself
 * (a platform that only injects env vars); NATS stays off while it is unset (ADR 0008).
 */
@ConfigurationProperties("mt.link-spray.nats")
data class NatsProperties(
    val url: String = "tls://connect.ngs.global",
    val credentials: String = "",
)

/** The outbound NATS connection and the Service API registry of the enabled modules (ADR 0008 step A2). */
@ConditionalOnExpression("'\${mt.link-spray.nats.credentials:}' != ''")
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NatsProperties::class)
class NatsConfig {

    @Bean
    fun natsModuleRegistry(p: NatsProperties, environment: Environment) = NatsModuleRegistry(
        Options.Builder().server(p.url).authHandler(authHandler(p.credentials)),
        Module.enabled(environment),
        environment.getProperty("build.version", "0.0.0"),
    )

    /** One instance for every limiter, so the KV bucket is opened once (ADR 0008 step C). */
    @Bean
    fun natsKvProxyManager(registry: NatsModuleRegistry) = NatsKvProxyManager(registry)

    private fun authHandler(credentials: String) =
        if (credentials.trimStart().startsWith("-----BEGIN")) Nats.staticCredentials(credentials.toByteArray())
        else Nats.credentials(credentials)
}

/**
 * Connects in the background, so startup and the health check `/` never wait on NATS, then
 * registers the instance as one Service API service `sol4` whose `modules` metadata lists its
 * enabled modules with their contract version (`apikey:v1,cron:v1`), so `$SRV.INFO.sol4` tells which instance enables what. One service per
 * instance, not per module: each service holds 9 subscriptions, and the Synadia Personal plan
 * caps a connection at 100 (12 module services were refused, MLS-286). Stopping
 * drains a live connection, which takes the instance out of the registry at once, and closes
 * one still reconnecting.
 */
class NatsModuleRegistry(
    private val options: Options.Builder,
    val modules: Set<Module>,
    private val version: String,
) : SmartLifecycle {

    // Guarded by this: a listener event racing stop() either closes its own connection or is seen by stop()
    private var connection: Connection? = null
    private var stopped = false
    private var registered = false

    @Volatile
    private var running = false

    override fun start() {
        // Retries forever while the server is unreachable, until stop() closes the connection
        Nats.connectAsynchronously(options.connectionListener(::onEvent).maxReconnects(-1).build(), true)
        running = true
    }

    internal fun onEvent(conn: Connection, event: ConnectionListener.Events) {
        synchronized(this) {
            if (stopped) return conn.close()
            connection = conn // set on the first event, so stop() closes even a connection still retrying
        }
        when (event) {
            // A first connect that had to retry reports RECONNECTED, never CONNECTED
            ConnectionListener.Events.CONNECTED, ConnectionListener.Events.RECONNECTED -> register(conn)
            ConnectionListener.Events.DISCONNECTED -> log.warn("NATS disconnected, reconnecting")
            else -> log.info("NATS {}", event)
        }
    }

    /** Once: jnats re-establishes the service's subscriptions after a reconnect. */
    @Synchronized
    private fun register(conn: Connection) {
        if (registered) return log.info("NATS reconnected")
        runCatching {
            ServiceBuilder().connection(conn)
                .name(SERVICE)
                .version(version)
                .metadata(metadata())
                .build()
                .startService()
            registered = true
            // ponytail: success is not server-confirmed: a refused subscription only shows later as an async
            // jnats error, and a failed start is retried only on reconnect. Check `$SRV.PING.sol4` after a deploy;
            // add a startup self-ping and a retry timer once step B reads the registry.
            log.info("NATS connected, service {} started with modules {}", SERVICE, metadata()["modules"])
        }.onFailure { log.warn("NATS service {} not started, retried on reconnect: {}", SERVICE, it.toString()) }
    }

    /** The connection while it is up, null while connecting, reconnecting or stopped. */
    @Synchronized
    fun connection(): Connection? = connection?.takeIf { it.status == Connection.Status.CONNECTED }

    /** Contract version per module, so one module can move to v2 while the others stay on v1 (ADR 0008, Mixed versions). */
    internal fun metadata() = mapOf("modules" to modules.map { "${it.id}:$CONTRACTS" }.sorted().joinToString(","))

    override fun stop() {
        val conn = synchronized(this) {
            stopped = true
            connection.also { connection = null }
        }
        if (conn != null) {
            // Drain only a live connection: on one still reconnecting, drain waits its whole timeout
            if (conn.status == Connection.Status.CONNECTED) {
                runCatching { conn.drain(DRAIN_TIMEOUT).get() }
                    .onFailure { log.warn("NATS drain failed: {}", it.toString()) }
            }
            conn.close()
        }
        running = false
    }

    override fun isRunning() = running

    companion object {
        private val log = LoggerFactory.getLogger(NatsModuleRegistry::class.java)
        private val DRAIN_TIMEOUT = Duration.ofSeconds(5)

        /** Every module serves contract v1 until a delegated call changes one (ADR 0008, Mixed versions). */
        const val CONTRACTS = "v1"
        const val SERVICE = "sol4"
    }
}
