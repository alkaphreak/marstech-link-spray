package fr.marstech.mtlinkspray.config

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

    private fun authHandler(credentials: String) =
        if (credentials.trimStart().startsWith("-----BEGIN")) Nats.staticCredentials(credentials.toByteArray())
        else Nats.credentials(credentials)
}

/**
 * Connects in the background, so startup and the health check `/` never wait on NATS, then
 * registers each enabled module as service `sol4-<module>`, listed by `$SRV.PING`. Stopping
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
    private val registered = mutableSetOf<Module>()

    @Volatile
    private var running = false

    override fun start() {
        val listener = ConnectionListener { conn, event ->
            synchronized(this) {
                if (stopped) return@ConnectionListener conn.close()
                connection = conn // set on the first event, so stop() closes even a connection still retrying
            }
            when (event) {
                // A first connect that had to retry reports RECONNECTED, never CONNECTED
                ConnectionListener.Events.CONNECTED, ConnectionListener.Events.RECONNECTED -> register(conn)
                ConnectionListener.Events.DISCONNECTED -> log.warn("NATS disconnected, reconnecting")
                else -> log.info("NATS {}", event)
            }
        }
        // Retries forever while the server is unreachable, until stop() closes the connection
        Nats.connectAsynchronously(options.connectionListener(listener).maxReconnects(-1).build(), true)
        running = true
    }

    /** Each module once: jnats re-establishes the services' subscriptions after a reconnect. */
    @Synchronized
    private fun register(conn: Connection) {
        for (module in modules - registered) {
            runCatching {
                ServiceBuilder().connection(conn)
                    .name("sol4-${module.id}")
                    .version(version)
                    .metadata(mapOf("contracts" to CONTRACTS))
                    .build()
                    .startService()
                registered += module
            }.onFailure { log.warn("NATS service sol4-{} not registered, retried on reconnect: {}", module.id, it.toString()) }
        }
        log.info("NATS connected, {} of {} module service(s) registered", registered.size, modules.size)
    }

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
    }
}
