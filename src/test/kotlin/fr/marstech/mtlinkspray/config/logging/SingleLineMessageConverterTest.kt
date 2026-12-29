package fr.marstech.mtlinkspray.config.logging

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.encoder.PatternLayoutEncoder
import ch.qos.logback.classic.joran.JoranConfigurator
import ch.qos.logback.classic.spi.LoggingEvent
import ch.qos.logback.core.ConsoleAppender
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/** Runs the production `logback-spring.xml`: the test profile logs through `logback-test.xml`. */
internal class SingleLineMessageConverterTest {

    private val context = LoggerContext()

    @AfterEach
    fun stopContext() = context.stop()

    private fun logged(logger: String, message: String, vararg args: Any): String {
        JoranConfigurator().also { it.context = context }
            .doConfigure(checkNotNull(javaClass.getResource("/logback-spring.xml")))
        val console = context.getLogger("ROOT").getAppender("CONSOLE") as ConsoleAppender
        val event = LoggingEvent("", context.getLogger(logger), Level.INFO, message, null, args)
        return (console.encoder as PatternLayoutEncoder).layout.doLayout(event)
    }

    @Test
    fun shouldKeepOurMessagesOnOneLineWhateverTheArgument() {
        // Given
        val forged = "x\r\n2026-12-29 INFO forged\u2028\u0085\u001B[31m"

        // When
        val line = logged("fr.marstech.mtlinkspray.domain.Any", "Value: {}", forged)

        // Then
        assertThat(line).endsWith("Value: x\\r\\n2026-12-29 INFO forged\\u2028\\u0085\\u001b[31m\n")
        assertThat(line.count { it == '\n' }).isEqualTo(1)
    }

    @Test
    fun shouldKeepJarDetailsInStackTraces() {
        logged("fr.marstech.mtlinkspray.domain.Any", "any")
        assertThat(context.isPackagingDataEnabled).isTrue()
    }

    @Test
    fun shouldLeaveOrdinaryTextUntouched() {
        assertThat(logged("fr.marstech.mtlinkspray.domain.Any", "Clé {}\t(été)", "a\\b")).endsWith("Clé a\\b\t(été)\n")
    }

    @Test
    fun shouldKeepTheLineBreaksOfOtherLoggers() {
        assertThat(logged("org.springframework.boot.diagnostics.Any", "one\ntwo")).endsWith("one\ntwo\n")
    }
}
