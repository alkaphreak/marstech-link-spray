package fr.marstech.mtlinkspray.domain.shortener
import java.time.LocalDateTime

/** A short link as the domain sees it: its id is the first path segment of the short URL. */
data class ShortLink(
    val id: String,
    val targetUrl: String,
    val creationDate: LocalDateTime = LocalDateTime.now(),
    val clickCount: Long = 0,
    val lastClickedAt: LocalDateTime? = null,
    /** Redirects requested by robots, kept out of [clickCount] (MLS-273). */
    val botClickCount: Long = 0,
    /** A disabled link no longer redirects, e.g. taken down after an abuse report (MLS-17). */
    val isEnabled: Boolean = true,
    /** Disabled with all the content of its API key: undoing that enables the link again (MLS-295). */
    val isDisabledWithKey: Boolean = false,
    /** Past this date the link no longer redirects; never set by the shortener today (MLS-17). */
    val expiresAt: LocalDateTime? = null,
) {
    /** Whether the link redirects at [now]: enabled and not expired. */
    fun isActiveAt(now: LocalDateTime): Boolean = isEnabled && (expiresAt == null || now.isBefore(expiresAt))
}
