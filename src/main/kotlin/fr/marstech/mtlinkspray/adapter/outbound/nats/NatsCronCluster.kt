package fr.marstech.mtlinkspray.adapter.outbound.nats

import fr.marstech.mtlinkspray.config.NatsModuleRegistry
import fr.marstech.mtlinkspray.domain.cron.CronClusterPort
import io.nats.client.Connection
import io.nats.client.JetStreamApiException
import io.nats.client.KeyValue
import io.nats.client.api.KeyValueConfiguration
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.UUID

/**
 * The cron lease is the key `cron` of the KV bucket `sol4-leases`, created here when missing, whose entries
 * expire after [LEASE_TTL] (ADR 0008, step B). The holder renews it with a compare-and-set on its revision;
 * another instance takes it with `create`, which succeeds only once the key has expired. No connection, or any
 * error, answers false: no instance schedules rather than two. Edits travel on [SUBJECT].
 */
class NatsCronCluster(
    private val registry: NatsModuleRegistry,
    private val instanceId: ByteArray = UUID.randomUUID().toString().toByteArray(),
) : CronClusterPort {

    // All state guarded by this: the lease tick and an API thread's publish never race on it
    private var handler: ((String) -> Unit)? = null
    private var subscribedOn: Connection? = null
    private var bucket: KeyValue? = null
    private var bucketOn: Connection? = null
    private var revision: Long? = null

    @Synchronized
    override fun holdLease(): Boolean {
        val conn = registry.connection() ?: return lost()
        subscribe(conn)
        return try {
            val kv = bucket(conn)
            revision = revision?.let { renew(kv, it) } ?: take(kv)
            true
        } catch (e: JetStreamApiException) {
            // Wrong last sequence: the key is someone else's. Any other code (no JetStream, no right, quota) is a setup fault
            if (e.apiErrorCode != WRONG_LAST_SEQUENCE) log.warn("Cron lease not taken: {}", e.toString())
            lost()
        } catch (e: Exception) {
            log.warn("Cron lease not checked: {}", e.toString())
            lost()
        }
    }

    // A stale revision (our key expired) falls back to create, which a live holder refuses
    private fun renew(kv: KeyValue, rev: Long): Long? = try {
        kv.update(KEY, instanceId, rev)
    } catch (_: JetStreamApiException) {
        null
    }

    // Our own key still alive after a reconnect (revision dropped meanwhile) is taken back, not waited out
    private fun take(kv: KeyValue): Long = try {
        kv.create(KEY, instanceId)
    } catch (e: JetStreamApiException) {
        val entry = kv.get(KEY)
        if (entry?.value?.contentEquals(instanceId) != true) throw e
        kv.update(KEY, instanceId, entry.revision)
    }

    private fun lost(): Boolean {
        revision = null
        return false
    }

    private fun bucket(conn: Connection): KeyValue {
        bucket?.takeIf { bucketOn === conn }?.let { return it }
        try {
            conn.keyValueManagement().create(KeyValueConfiguration.builder().name(BUCKET).ttl(LEASE_TTL).maxHistoryPerKey(1).build())
        } catch (e: JetStreamApiException) {
            // An identical existing bucket succeeds: an error is a different config or no right to create it
            log.warn("Bucket {} not created, opening it as it is: {}", BUCKET, e.toString())
        }
        return conn.keyValue(BUCKET).also {
            // A bucket made elsewhere without our TTL would keep a dead holder's key forever
            check(it.status.ttl == LEASE_TTL) { "Bucket $BUCKET has TTL ${it.status.ttl}, expected $LEASE_TTL" }
            bucket = it
            bucketOn = conn
        }
    }

    /** On the first tick with a live connection: the subscription survives reconnects. */
    private fun subscribe(conn: Connection) {
        val h = handler ?: return
        if (subscribedOn === conn) return
        conn.createDispatcher { h(String(it.data)) }.subscribe(SUBJECT)
        subscribedOn = conn
    }

    @Synchronized
    override fun onChanged(handler: (String) -> Unit) {
        this.handler = handler
    }

    override fun publishChanged(jobId: String) {
        registry.connection()?.publish(SUBJECT, jobId.toByteArray())
            ?: log.warn("Cron change of job {} not published, NATS down", jobId)
    }

    companion object {
        private val log = LoggerFactory.getLogger(NatsCronCluster::class.java)
        const val BUCKET = "sol4-leases"
        const val KEY = "cron"
        const val SUBJECT = "sol4.cron.changed.v1"

        const val WRONG_LAST_SEQUENCE = 10071

        // ponytail: a holder that stops leaves up to 40 s without cron (TTL plus one tick) (missed fires are not caught up); release the key on shutdown if that gap matters
        val LEASE_TTL: Duration = Duration.ofSeconds(30)
    }
}
