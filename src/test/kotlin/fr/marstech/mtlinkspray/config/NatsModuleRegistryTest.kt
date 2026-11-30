package fr.marstech.mtlinkspray.config

import fr.marstech.mtlinkspray.config.module.Module
import io.nats.client.Connection
import io.nats.client.Dispatcher
import io.nats.client.ConnectionListener.Events
import io.nats.client.Options
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import java.util.concurrent.CompletableFuture

class NatsModuleRegistryTest {

    private val registry = NatsModuleRegistry(Options.Builder(), setOf(Module.APIKEY), "1.0.0")

    private fun connection(status: Connection.Status) = mock<Connection> {
        on { this.status } doReturn status
        on { drain(any()) } doReturn CompletableFuture.completedFuture(true)
        on { createDispatcher() } doReturn mock<Dispatcher>()
    }

    @Test
    fun liveConnectionIsDrainedOnStop() {
        // Given a connection that went through its events
        val conn = connection(Connection.Status.CONNECTED)
        listOf(Events.CONNECTED, Events.DISCONNECTED, Events.RECONNECTED, Events.RESUBSCRIBED)
            .forEach { registry.onEvent(conn, it) }
        // When
        registry.stop()
        // Then
        verify(conn).drain(any())
        verify(conn).close()
    }

    @Test
    fun reconnectingConnectionIsClosedWithoutDrain() {
        // Given
        val conn = connection(Connection.Status.RECONNECTING)
        registry.onEvent(conn, Events.DISCONNECTED)
        // When
        registry.stop()
        // Then
        verify(conn, never()).drain(any())
        verify(conn).close()
    }

    @Test
    fun serviceStartsOnceAcrossReconnects() {
        // Given
        val conn = connection(Connection.Status.CONNECTED)
        // When
        listOf(Events.CONNECTED, Events.RECONNECTED, Events.RECONNECTED).forEach { registry.onEvent(conn, it) }
        // Then
        verify(conn, times(1)).createDispatcher()
    }

    @Test
    fun metadataListsTheEnabledModules() {
        // Given
        val registry = NatsModuleRegistry(Options.Builder(), setOf(Module.CRON, Module.APIKEY), "1.0.0")
        // When / Then
        assertEquals(mapOf("modules" to "apikey:v1,cron:v1"), registry.metadata())
    }

    @Test
    fun eventAfterStopClosesItsConnection() {
        // Given
        registry.stop()
        val conn = connection(Connection.Status.CONNECTED)
        // When
        registry.onEvent(conn, Events.CONNECTED)
        // Then
        verify(conn).close()
    }
}
