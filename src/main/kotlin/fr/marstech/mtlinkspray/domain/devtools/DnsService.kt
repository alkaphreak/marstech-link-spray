package fr.marstech.mtlinkspray.domain.devtools

import fr.marstech.mtlinkspray.domain.shared.BusyException
import org.springframework.stereotype.Service
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit.SECONDS

@Service
class DnsService(private val dnsClient: DnsClient) {

    // At most MAX_PROPAGATIONS at once for the whole instance (512 MB, MLS-300): more are refused, since slow
    // resolvers would otherwise hold every request thread, the liveness check's included.
    // Daemon threads that end when idle: no shutdown needed.
    private val propagations = Semaphore(MAX_PROPAGATIONS)
    private val pool = ThreadPoolExecutor(
        MAX_WORKERS, MAX_WORKERS, 30, SECONDS, LinkedBlockingQueue(), Thread.ofPlatform().daemon().factory()
    ).apply { allowCoreThreadTimeOut(true) }

    // Same reason for the simple lookups (REST, page and MCP), which run on the request thread itself (MLS-301)
    private val lookups = Semaphore(MAX_LOOKUPS)

    /** One query on Cloudflare; [BusyException] (503) when too many run, [reverse] included. */
    fun lookup(name: String, type: String): DnsLookupResult = limitedQuery(name, type.uppercase())

    /** PTR query on Cloudflare, under the same limit as [lookup]. */
    fun reverse(ip: String): DnsLookupResult = limitedQuery(ptrName(ip), "PTR")

    /** The same query on every [fr.marstech.mtlinkspray.domain.devtools.PublicDnsResolver], in parallel; [BusyException] (503) when too many run. */
    fun propagation(name: String, type: String): DnsPropagationResult {
        val recordType = type.uppercase()
        if (!propagations.tryAcquire()) throw BusyException("Too many propagation checks are running, retry in a few seconds")
        val results = try {
            PublicDnsResolver.entries
                .map { pool.submit<DnsLookupResult> { query(it, name, recordType) } }
                .map { it.get() }
        } finally {
            propagations.release()
        }
        val answers = results.filter { it.error == null || it.nxdomain }.map { if (it.nxdomain) null else it.records.toSet() }
        val complete = answers.size == results.size
        return DnsPropagationResult(name, recordType, results, complete, consistent = complete && answers.distinct().size == 1)
    }

    private fun limitedQuery(name: String, type: String): DnsLookupResult {
        if (!lookups.tryAcquire()) throw BusyException("Too many DNS lookups are running, retry in a few seconds")
        return try {
            query(PublicDnsResolver.CLOUDFLARE, name, type)
        } finally {
            lookups.release()
        }
    }

    private fun query(resolver: PublicDnsResolver, name: String, type: String): DnsLookupResult {
        val start = System.nanoTime()
        val response = try {
            DnsLookupResult(name, type, resolver.label, dnsClient.query(resolver.address, name, type), 0)
        } catch (e: DnsQueryException) {
            DnsLookupResult(name, type, resolver.label, emptyList(), 0, error = e.reason, nxdomain = e.nxdomain)
        }
        return response.copy(timeMs = (System.nanoTime() - start) / 1_000_000)
    }

    companion object {
        internal const val MAX_PROPAGATIONS = 4

        /** Leaves most of the request threads (`server.tomcat.threads.max`, 50) free when the resolver is slow. */
        internal const val MAX_LOOKUPS = 16
        private val MAX_WORKERS = MAX_PROPAGATIONS * PublicDnsResolver.entries.size

        /** in-addr.arpa / ip6.arpa name of an IP literal (validated upstream, so no lookup happens here). */
        fun ptrName(ip: String): String {
            val bytes = try {
                InetAddress.getByName(ip).address
            } catch (e: UnknownHostException) {
                throw IllegalArgumentException("Invalid IP address: $ip", e)
            }
            return if (bytes.size == 4) {
                bytes.reversed().joinToString(".") { (it.toInt() and 0xff).toString() } + ".in-addr.arpa"
            } else {
                bytes.flatMap { listOf((it.toInt() shr 4) and 0xf, it.toInt() and 0xf) }
                    .reversed().joinToString(".") { it.toString(16) } + ".ip6.arpa"
            }
        }
    }
}
