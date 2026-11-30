package fr.marstech.mtlinkspray.adapter.outbound.nats

import fr.marstech.mtlinkspray.config.NatsModuleRegistry
import io.nats.client.Connection
import io.nats.client.Dispatcher
import io.nats.client.JetStreamApiException
import io.nats.client.KeyValue
import io.nats.client.KeyValueManagement
import io.nats.client.api.KeyValueEntry
import io.nats.client.api.KeyValueStatus
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class NatsCronClusterTest {

    private val id = "me".toByteArray()
    private val status: KeyValueStatus = mock { on { ttl } doReturn NatsCronCluster.LEASE_TTL }
    private val kv: KeyValue = mock { on { status } doReturn status }
    private val dispatcher: Dispatcher = mock()
    private val conn: Connection = mock {
        on { keyValueManagement() } doReturn mock<KeyValueManagement>()
        on { keyValue(NatsCronCluster.BUCKET) } doReturn kv
        on { createDispatcher(any()) } doReturn dispatcher
    }
    private val registry: NatsModuleRegistry = mock { on { connection() } doReturn conn }
    private val cluster = NatsCronCluster(registry, id)

    @Test
    fun takesFreeLeaseThenRenewsItsRevision() {
        // Given
        whenever(kv.create(NatsCronCluster.KEY, id)).thenReturn(1)
        whenever(kv.update(NatsCronCluster.KEY, id, 1)).thenReturn(2)
        // When / Then
        assertTrue(cluster.holdLease())
        assertTrue(cluster.holdLease())
        verify(kv).update(NatsCronCluster.KEY, id, 1)
    }

    @Test
    fun leaseHeldElsewhereIsRefused() {
        whenever(kv.create(NatsCronCluster.KEY, id)).thenThrow(mock<JetStreamApiException>())
        assertFalse(cluster.holdLease())
    }

    @Test
    fun staleRevisionFallsBackToCreate() {
        // Given a holder whose key expired and was taken
        whenever(kv.create(NatsCronCluster.KEY, id)).thenReturn(1).thenThrow(mock<JetStreamApiException>())
        whenever(kv.update(NatsCronCluster.KEY, id, 1)).thenThrow(mock<JetStreamApiException>())
        assertTrue(cluster.holdLease())
        // When / Then
        assertFalse(cluster.holdLease())
    }

    @Test
    fun ownLiveKeyIsTakenBackAfterReconnect() {
        // Given our key still alive, its revision forgotten while the connection was down
        val entry: KeyValueEntry = mock {
            on { value } doReturn id
            on { revision } doReturn 7
        }
        whenever(kv.create(NatsCronCluster.KEY, id)).thenThrow(mock<JetStreamApiException>())
        whenever(kv.get(NatsCronCluster.KEY)).thenReturn(entry)
        whenever(kv.update(NatsCronCluster.KEY, id, 7)).thenReturn(8)
        // When / Then
        assertTrue(cluster.holdLease())
    }

    @Test
    fun bucketWithoutLeaseTtlHoldsNothing() {
        whenever(status.ttl).thenReturn(java.time.Duration.ZERO)
        assertFalse(cluster.holdLease())
        verify(kv, never()).create(any(), any<ByteArray>())
    }

    @Test
    fun noConnectionHoldsNothing() {
        whenever(registry.connection()).thenReturn(null)
        assertFalse(cluster.holdLease())
        verify(kv, never()).create(any(), any<ByteArray>())
    }

    @Test
    fun subscribesOnceTheHandlerIsSet() {
        // Given
        whenever(kv.create(NatsCronCluster.KEY, id)).thenReturn(1)
        cluster.onChanged { }
        // When
        cluster.holdLease()
        cluster.holdLease()
        // Then
        verify(dispatcher).subscribe(NatsCronCluster.SUBJECT)
    }

    @Test
    fun publishesJobIdOnSubject() {
        cluster.publishChanged("job-1")
        verify(conn).publish(eq(NatsCronCluster.SUBJECT), eq("job-1".toByteArray()))
    }
}
