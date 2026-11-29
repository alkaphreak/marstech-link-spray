package fr.marstech.mtlinkspray.config

import fr.marstech.mtlinkspray.config.module.Module
import fr.marstech.mtlinkspray.config.module.Modules
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class NatsConfigTest {

    private val runner = ApplicationContextRunner().withUserConfiguration(NatsConfig::class.java)

    @Test
    fun noNatsWithoutCredentials() {
        runner.run { assertFalse(it.containsBean("natsModuleRegistry")) }
        runner.withPropertyValues("mt.link-spray.nats.credentials=")
            .run { assertFalse(it.containsBean("natsModuleRegistry")) }
    }

    @Test
    fun unreachableServerDoesNotBlockStartup() {
        val started = System.nanoTime()
        runner.withPropertyValues(
            "mt.link-spray.nats.credentials=/nonexistent.creds",
            "mt.link-spray.nats.url=nats://127.0.0.1:1",
            "${Modules.PROPERTY}=apikey,cron",
        ).run {
            val registry = it.getBean(NatsModuleRegistry::class.java)
            assertTrue(registry.isRunning)
            assertEquals(setOf(Module.APIKEY, Module.CRON), registry.modules)
            Thread.sleep(500) // let the first failed attempt report DISCONNECTED, so stop() sees a reconnecting connection
            assertTrue(connectThreadAlive(), "the retrying connection thread must be detectable")
        }
        assertTrue(System.nanoTime() - started < 5_000_000_000, "startup and shutdown must not wait on NATS")
        val deadline = System.nanoTime() + 3_000_000_000
        while (connectThreadAlive() && System.nanoTime() < deadline) Thread.sleep(50)
        assertFalse(connectThreadAlive(), "stop() must end the retrying connection")
    }

    private fun connectThreadAlive() = Thread.getAllStackTraces().keys.any { it.name == "NATS - async connection" && it.isAlive }
}
