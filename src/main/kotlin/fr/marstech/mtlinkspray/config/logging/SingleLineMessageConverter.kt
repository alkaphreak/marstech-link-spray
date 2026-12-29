package fr.marstech.mtlinkspray.config.logging

import ch.qos.logback.classic.pattern.MessageConverter
import ch.qos.logback.classic.spi.ILoggingEvent

/**
 * Replaces Logback's `%m` (see `logback-spring.xml`): control characters in our own messages are written
 * escaped, so a value received from outside cannot forge a log line (MARSTECH-1024). Other loggers keep
 * their line breaks, Spring Boot's startup failure report needs them. Stack traces are not covered.
 */
class SingleLineMessageConverter : MessageConverter() {

    override fun convert(event: ILoggingEvent): String? {
        val message = super.convert(event)
        return if (event.loggerName.startsWith(OWN_LOGGERS)) message?.replace(CONTROL_CHARACTERS, ::escape) else message
    }

    private fun escape(match: MatchResult): String = when (val char = match.value[0]) {
        '\n' -> "\\n"
        '\r' -> "\\r"
        else -> "\\u%04x".format(char.code)
    }

    private companion object {
        const val OWN_LOGGERS = "fr.marstech."

        /** C0 and C1 controls (ESC included, it drives terminals) except tab, and the Unicode line separators. */
        val CONTROL_CHARACTERS = Regex("[\\u0000-\\u0008\\u000A-\\u001F\\u007F-\\u009F\\u2028\\u2029]")
    }
}
