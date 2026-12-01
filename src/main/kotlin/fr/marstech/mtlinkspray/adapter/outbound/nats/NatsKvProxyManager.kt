package fr.marstech.mtlinkspray.adapter.outbound.nats

import fr.marstech.mtlinkspray.config.NatsModuleRegistry
import io.github.bucket4j.distributed.proxy.ClientSideConfig
import io.github.bucket4j.distributed.proxy.generic.compare_and_swap.AbstractCompareAndSwapBasedProxyManager
import io.github.bucket4j.distributed.proxy.generic.compare_and_swap.AsyncCompareAndSwapOperation
import io.github.bucket4j.distributed.proxy.generic.compare_and_swap.CompareAndSwapOperation
import io.github.bucket4j.distributed.remote.RemoteBucketState
import io.nats.client.Connection
import io.nats.client.JetStreamApiException
import io.nats.client.KeyValue
import io.nats.client.KeyValueOptions
import io.nats.client.api.KeyValueConfiguration
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.Optional
import java.util.concurrent.CompletableFuture

/**
 * Bucket4j buckets shared by every instance, stored in the KV bucket `sol4-ratelimit` (ADR 0008, step C).
 * Bucket4j ships no NATS backend: a compare-and-swap writes with `create` when the key is absent and
 * `update` on the revision read just before, so a concurrent write from another instance makes Bucket4j retry.
 * No connection, or a call slower than [REQUEST_TIMEOUT], throws: the caller falls back to its local buckets.
 */
class NatsKvProxyManager(private val registry: NatsModuleRegistry) :
    AbstractCompareAndSwapBasedProxyManager<String>(ClientSideConfig.getDefault()) {

    private var bucket: KeyValue? = null
    private var bucketOn: Connection? = null

    override fun beginCompareAndSwapOperation(key: String): CompareAndSwapOperation {
        val kv = bucket(registry.connection() ?: throw IllegalStateException("NATS not connected"))
        return object : CompareAndSwapOperation {
            private var revision: Long? = null

            override fun getStateData(timeoutNanos: Optional<Long>): Optional<ByteArray> {
                val entry = kv.get(key)
                revision = entry?.revision
                return Optional.ofNullable(entry?.value)
            }

            override fun compareAndSwap(original: ByteArray?, updated: ByteArray, state: RemoteBucketState?, timeoutNanos: Optional<Long>) = try {
                revision?.let { kv.update(key, updated, it) } ?: kv.create(key, updated)
                true
            } catch (e: JetStreamApiException) {
                // Another instance wrote first (create on an existing key, or a stale revision): Bucket4j reads again
                if (e.apiErrorCode != NatsCronCluster.WRONG_LAST_SEQUENCE) throw e
                false
            }
        }
    }

    override fun beginAsyncCompareAndSwapOperation(key: String): AsyncCompareAndSwapOperation =
        throw UnsupportedOperationException("NATS KV rate limit is synchronous")

    override fun removeProxy(key: String) {
        registry.connection()?.let { bucket(it).delete(key) }
    }

    override fun removeAsync(key: String): CompletableFuture<Void> =
        CompletableFuture.failedFuture(UnsupportedOperationException("NATS KV rate limit is synchronous"))

    override fun isAsyncModeSupported() = false

    @Synchronized
    private fun bucket(conn: Connection): KeyValue {
        bucket?.takeIf { bucketOn === conn }?.let { return it }
        try {
            conn.keyValueManagement().create(
                KeyValueConfiguration.builder().name(BUCKET).ttl(MAX_AGE).maxHistoryPerKey(1).maxBucketSize(MAX_BYTES).build(),
            )
        } catch (e: JetStreamApiException) {
            // An identical existing bucket succeeds: an error is a different config or no right to create it
            log.warn("Bucket {} not created, opening it as it is: {}", BUCKET, e.toString())
        }
        return conn.keyValue(BUCKET, KeyValueOptions.builder().jsRequestTimeout(REQUEST_TIMEOUT).build()).also {
            // A bucket made elsewhere without our TTL would keep clients far past their window, or forever
            check(it.status.ttl == MAX_AGE) { "Bucket $BUCKET has TTL ${it.status.ttl}, expected $MAX_AGE" }
            bucket = it
            bucketOn = conn
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(NatsKvProxyManager::class.java)
        const val BUCKET = "sol4-ratelimit"

        // ponytail: one TTL for every limiter, the longest default window (abuse, OCR, image compression); a window set
        // above it resets early, a bucket per limiter if one ever needs it
        val MAX_AGE: Duration = Duration.ofHours(1)

        // On a request thread: a slow NATS must cost little before the local buckets take over
        val REQUEST_TIMEOUT: Duration = Duration.ofMillis(500)

        // A flood of spoofed clients fills it, then writes fail and the instances fall back to their local buckets
        const val MAX_BYTES = 16L * 1024 * 1024
    }
}
