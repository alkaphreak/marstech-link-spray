package fr.marstech.mtlinkspray.adapter.outbound.ratelimit
import fr.marstech.mtlinkspray.domain.shared.QuotaExceededException
import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import fr.marstech.mtlinkspray.adapter.inbound.web.common.NetworkUtils.IP_LITERAL
import fr.marstech.mtlinkspray.domain.shared.QuotaPort
import io.github.bucket4j.Bandwidth
import io.github.bucket4j.Bucket
import io.github.bucket4j.BucketConfiguration
import io.github.bucket4j.distributed.proxy.ProxyManager
import org.slf4j.LoggerFactory
import java.net.InetAddress
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.TimeUnit.NANOSECONDS

/**
 * Per-IP request quota: [quota] tokens per [windowMillis], refilled gradually (token bucket,
 * MLS-161, ADR 0006). Used for anonymous callers of the native-workload APIs (OCR, image
 * compression) and for the public write routes. A window of 0 or less disables the quota.
 * With [shared] (NATS KV, ADR 0008 step C) the buckets are shared by every instance; when it fails, the
 * local buckets take over, so a NATS outage lets requests through with per-instance limits.
 */
class AnonymousQuota(
    private val name: String,
    private val quota: Int,
    windowMillis: Long,
    private val hint: String = "retry later or send an X-Api-Key",
    private val shared: ProxyManager<String>? = null,
    private val nanoTime: () -> Long = System::nanoTime,
) : QuotaPort {

    private val window = Duration.ofMillis(windowMillis)
    private val sharedFailing = AtomicBoolean(false)

    @Volatile
    private var sharedRetryAt = 0L
    private val keyPrefix = name.lowercase().replace(Regex("[^a-z0-9]+"), "-")

    // Bounded so a flood of spoofed IPs cannot grow the heap of the 512 MB instance (MLS-238)
    private val buckets: Cache<String, Bucket> = Caffeine.newBuilder()
        .maximumSize(MAX_TRACKED_CLIENTS)
        .expireAfterAccess(window.coerceAtLeast(Duration.ofMillis(1)))
        .build()

    /** Spends [tokens] for [clientIp], or throws a 429 with Retry-After when its bucket holds fewer. */
    override fun count(clientIp: String, tokens: Long) {
        if (window.isZero || window.isNegative) return
        // Never fits, whatever the wait: a 429 would send the client into pointless retries
        require(tokens <= quota) { "$name request of $tokens exceeds the quota of $quota" }
        val key = clientKey(clientIp)
        val local = buckets.get(key) { Bucket.builder().addLimit(limit()).build() }.tryConsumeAndReturnRemaining(tokens)
        // Tokens spent here are part of the shared total, so a local refusal is a shared one too: no NATS call for it
        val probe = if (local.isConsumed) shared?.let { trySharedConsume(it, key, tokens) } ?: local else local
        if (!probe.isConsumed) {
            throw QuotaExceededException("$name quota of $quota reached: $hint", NANOSECONDS.toSeconds(probe.nanosToWaitForRefill) + 1)
        }
    }

    private fun trySharedConsume(shared: ProxyManager<String>, key: String, tokens: Long) = if (nanoTime() - sharedRetryAt < 0) null else try {
        shared.builder().build(sharedKey(key)) { BucketConfiguration.builder().addLimit(limit()).build() }
            .tryConsumeAndReturnRemaining(tokens)
            .also { if (sharedFailing.compareAndSet(true, false)) log.info("{} quota shared again through NATS", name) }
    } catch (e: Exception) {
        // A slow or failing NATS is skipped for a while rather than paid on every request; logged once per outage
        sharedRetryAt = nanoTime() + SHARED_COOLDOWN.toNanos()
        if (sharedFailing.compareAndSet(false, true)) log.warn("{} quota falls back to this instance: {}", name, e.toString())
        null
    }

    private fun limit() = Bandwidth.builder().capacity(quota.toLong()).refillGreedy(quota.toLong(), window).build()

    /** A NATS KV key allows only `[-/_=.A-Za-z0-9]`: the IPv6 `::/64` form and any odd header value map to `_`. */
    internal fun sharedKey(clientKey: String) = "$keyPrefix.${clientKey.replace(Regex("[^A-Za-z0-9_-]"), "_").take(100)}"


    companion object {
        private val log = LoggerFactory.getLogger(AnonymousQuota::class.java)
        private const val MAX_TRACKED_CLIENTS = 10_000L
        val SHARED_COOLDOWN: Duration = Duration.ofSeconds(30)
        private val IP_LITERAL_REGEX = Regex(IP_LITERAL)

        /**
         * One key per IPv4 address, one per IPv6 /64: a single IPv6 subscriber holds a whole /64 and
         * would otherwise get a fresh bucket per address.
         */
        @Suppress("kotlin:S1313") // Sonar, hard-coded IP: "::/64" is the suffix of the key, not an address
        fun clientKey(clientIp: String): String {
            if (!clientIp.contains(':') || !clientIp.matches(IP_LITERAL_REGEX)) return clientIp
            // InetAddress parses as a literal only when the first character is a hex digit or ':', anything
            // else (".:1" matches the regex) would go to a blocking DNS lookup; IPv4-mapped forms come back as IPv4
            if (Character.digit(clientIp[0], 16) == -1 && clientIp[0] != ':') return clientIp
            val bytes = runCatching { InetAddress.getByName(clientIp).address }.getOrNull() ?: return clientIp
            if (bytes.size == 4) return InetAddress.getByAddress(bytes).hostAddress
            return bytes.take(8).joinToString(":", postfix = "::/64") { "%02x".format(it) }
        }
    }
}
