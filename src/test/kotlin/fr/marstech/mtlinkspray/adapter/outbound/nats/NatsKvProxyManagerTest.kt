package fr.marstech.mtlinkspray.adapter.outbound.nats

import fr.marstech.mtlinkspray.adapter.outbound.ratelimit.AnonymousQuota
import fr.marstech.mtlinkspray.config.NatsModuleRegistry
import fr.marstech.mtlinkspray.domain.shared.QuotaExceededException
import io.nats.client.Connection
import io.nats.client.JetStreamApiException
import io.nats.client.KeyValue
import io.nats.client.KeyValueManagement
import io.nats.client.api.KeyValueEntry
import io.nats.client.api.KeyValueStatus
import java.io.IOException
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class NatsKvProxyManagerTest {

    // In-memory KV with NATS semantics: create fails on an existing key, update on a stale revision
    private val store = mutableMapOf<String, Pair<ByteArray, Long>>()
    private var conflictsToInject = 0
    private val status: KeyValueStatus = mock { on { ttl } doReturn NatsKvProxyManager.MAX_AGE }
    private val kv: KeyValue = mock { on { status } doReturn status }
    private val management: KeyValueManagement = mock()
    private val conn: Connection = mock {
        on { keyValueManagement() } doReturn management
        on { keyValue(eq(NatsKvProxyManager.BUCKET), any()) } doReturn kv
    }
    private var now = 0L
    private val registry: NatsModuleRegistry = mock { on { connection() } doReturn conn }

    init {
        whenever(kv.get(any<String>())).thenAnswer { inv ->
            store[inv.getArgument<String>(0)]?.let { (value, rev) ->
                mock<KeyValueEntry> { on { this.value } doReturn value; on { revision } doReturn rev }
            }
        }
        whenever(kv.create(any<String>(), any<ByteArray>())).thenAnswer { inv ->
            val key = inv.getArgument<String>(0)
            if (key in store) throw wrongLastSequence()
            store[key] = inv.getArgument<ByteArray>(1) to 1L
            1L
        }
        whenever(kv.update(any<String>(), any<ByteArray>(), any<Long>())).thenAnswer { inv ->
            val key = inv.getArgument<String>(0)
            val expected = inv.getArgument<Long>(2)
            if (conflictsToInject > 0) {
                conflictsToInject--
                store[key] = store.getValue(key).let { it.first to it.second + 1 } // another instance wrote meanwhile
            }
            if (store[key]?.second != expected) throw wrongLastSequence()
            store[key] = inv.getArgument<ByteArray>(1) to expected + 1
            expected + 1
        }
    }

    private fun wrongLastSequence(): JetStreamApiException =
        mock { on { apiErrorCode } doReturn NatsCronCluster.WRONG_LAST_SEQUENCE }

    private fun instance() = AnonymousQuota("Write", 2, 60_000, "retry later", NatsKvProxyManager(registry)) { now }

    @Test
    fun shouldShareTheBudgetAcrossInstances() {
        // Given two instances on the same KV bucket
        val first = instance()
        val second = instance()
        // When the client spends its whole budget on the first
        first.count("203.0.113.7")
        first.count("203.0.113.7")
        // Then the second refuses it
        assertThrows<QuotaExceededException> { second.count("203.0.113.7") }
    }

    @Test
    fun shouldRetryWhenAnotherInstanceWritesFirst() {
        // Given a bucket that exists, and a concurrent write on the next update
        val quota = instance()
        quota.count("203.0.113.7")
        conflictsToInject = 1
        // When / Then
        assertDoesNotThrow { quota.count("203.0.113.7") }
    }

    @Test
    fun shouldFallBackToLocalBucketsWhenNatsIsDown() {
        // Given no connection
        whenever(registry.connection()).thenReturn(null)
        val quota = instance()
        // When / Then the local bucket still enforces the limit
        quota.count("203.0.113.7")
        quota.count("203.0.113.7")
        assertThrows<QuotaExceededException> { quota.count("203.0.113.7") }
    }

    @Test
    fun shouldBuildValidKvKeysForIpv6Prefixes() {
        // Given an IPv6 client, whose key holds ':' and '/'
        val key = instance().sharedKey(AnonymousQuota.clientKey("2001:db8::1"))
        // Then only KV-safe characters remain
        assertTrue(key.matches(Regex("[-/_=.A-Za-z0-9]+")), key)
    }

    @Test
    fun shouldNotCallNatsWhenTheLocalBucketAlreadyRefuses() {
        // Given a client that spent its budget on this instance
        val quota = instance()
        quota.count("203.0.113.7")
        quota.count("203.0.113.7")
        clearInvocations(kv)
        // When / Then the refusal costs no KV call
        assertThrows<QuotaExceededException> { quota.count("203.0.113.7") }
        verify(kv, never()).get(any<String>())
    }

    @Test
    fun shouldSkipNatsDuringTheCooldownThenRecover() {
        // Given a KV that fails once with an error other than a conflict
        val quota = instance()
        whenever(kv.get(any<String>())).thenThrow(IOException("timeout")).thenReturn(null)
        clearInvocations(kv) // stubbing calls count as invocations
        // When the failing call falls back, the next one inside the cooldown skips NATS
        assertDoesNotThrow { quota.count("203.0.113.7") }
        assertDoesNotThrow { quota.count("198.51.100.1") }
        verify(kv, times(1)).get(any<String>())
        // Then after the cooldown NATS is used again
        now += AnonymousQuota.SHARED_COOLDOWN.toNanos()
        clearInvocations(kv)
        assertDoesNotThrow { quota.count("192.0.2.1") }
        verify(kv, atLeastOnce()).get(any<String>())
    }

    @Test
    fun shouldFallBackWhenUpdateFailsWithAnotherError() {
        // Given an existing key whose update hits a setup fault (no right, bucket full)
        val quota = instance()
        quota.count("203.0.113.7")
        val fault: JetStreamApiException = mock { on { apiErrorCode } doReturn 10_047 }
        whenever(kv.update(any<String>(), any<ByteArray>(), any<Long>())).thenThrow(fault)
        // When / Then the request still passes on the local bucket
        assertDoesNotThrow { quota.count("203.0.113.7") }
    }

    @Test
    fun shouldOpenTheBucketWhenCreateIsRefused() {
        // Given a bucket that already exists with another config, or no right to create it
        whenever(management.create(any())).thenThrow(mock<JetStreamApiException>())
        val quota = instance()
        // When / Then it is opened as it is and used
        quota.count("203.0.113.7")
        verify(kv).create(any<String>(), any<ByteArray>())
    }
}
