package fr.marstech.mtlinkspray.domain.apikey

import fr.marstech.mtlinkspray.domain.shared.ApiKeyContent
import fr.marstech.mtlinkspray.domain.shared.ApiKeyContentCount
import fr.marstech.mtlinkspray.domain.shared.ApiKeyContentItem
import fr.marstech.mtlinkspray.domain.shared.ConflictException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime

/** What an API key created, listed and taken down as a whole when the key leaks (MLS-295). */
@Service
class ApiKeyContentService(
    private val apiKeyStore: ApiKeyStore,
    /** Null, not empty, when no enabled module records its key: Spring has no bean to inject. */
    contents: List<ApiKeyContent>?,
) {
    private val contents = contents.orEmpty().sortedBy { it.kind }

    fun getContent(id: String, since: LocalDateTime?): ApiKeyContentReport {
        val apiKey = findKey(id)
        return ApiKeyContentReport(apiKey, contents.map {
            ApiKeyContentSection(it.kind, it.count(id, since), it.findLatest(id, since, MAX_LISTED))
        })
    }

    /**
     * Disables what the key created from [since] on: it answers 404, and stays stored for [restore].
     * Throws [ConflictException] (409) while the key is enabled, since it could go on creating content.
     */
    fun disable(id: String, since: LocalDateTime?): Long {
        val apiKey = findKey(id)
        if (apiKey.isEnabled) throw ConflictException("Disable the API key before its content")
        return contents.sumOf { it.disable(id, since) }
            .also { log.info("API key content disabled: id={}, since={}, count={}", apiKey.id, since, it) }
    }

    /** Undoes [disable]; what was disabled on its own stays disabled. */
    fun restore(id: String): Long {
        val apiKey = findKey(id)
        return contents.sumOf { it.restore(id) }
            .also { log.info("API key content restored: id={}, count={}", apiKey.id, it) }
    }

    private fun findKey(id: String): ApiKey =
        apiKeyStore.findById(id) ?: throw NoSuchElementException("API key $id not found")

    companion object {
        private val log = LoggerFactory.getLogger(ApiKeyContentService::class.java)
        const val MAX_LISTED = 100
    }
}

data class ApiKeyContentReport(val apiKey: ApiKey, val sections: List<ApiKeyContentSection>) {
    val enabled: Long get() = sections.sumOf { it.count.enabled }
    val restorable: Long get() = sections.sumOf { it.count.restorable }

    /** e.g. "3 pastes, 12 short links": what a disabling would touch. */
    val enabledSummary: String get() = sections.joinToString(", ") { "${it.count.enabled} ${it.kind}" }
}

data class ApiKeyContentSection(val kind: String, val count: ApiKeyContentCount, val latest: List<ApiKeyContentItem>)
