package fr.marstech.mtlinkspray.domain.shared

import java.time.LocalDateTime

/**
 * One kind of content recorded with the API key that created it (MLS-295), implemented by each
 * module that stores some. [since] limits every operation to what was created from that date on:
 * the owner's own content may share a leaked key.
 */
interface ApiKeyContent {
    /** Plural name shown on the admin page, e.g. "short links". */
    val kind: String

    /** The latest items first, at most [limit]. */
    fun findLatest(apiKeyId: String, since: LocalDateTime?, limit: Int): List<ApiKeyContentItem>

    fun count(apiKeyId: String, since: LocalDateTime?): ApiKeyContentCount

    /** Disables the enabled items and marks them for [restore]; returns how many. */
    fun disable(apiKeyId: String, since: LocalDateTime?): Long

    /** Enables again what [disable] disabled, never an item disabled on its own; returns how many. */
    fun restore(apiKeyId: String): Long
}

data class ApiKeyContentItem(
    val id: String,
    val label: String?,
    val creationDate: LocalDateTime,
    val isEnabled: Boolean,
)

/** [restorable] ignores the date filter: a restore covers every item disabled with the key. */
data class ApiKeyContentCount(val total: Long, val enabled: Long, val restorable: Long)
