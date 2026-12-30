package fr.marstech.mtlinkspray.domain.shortener
import java.time.LocalDateTime

/** Short link storage, implemented by the Mongo adapter. */
interface ShortLinkStore {

    /**
     * Creates a link to [targetUrl] under an id drawn from [newId], never overwriting an existing one: when the
     * id is already taken, a new one is drawn, up to [attempts] tries, and the last failure propagates (MLS-246).
     * [apiKeyId] is the key that created it (MLS-295).
     */
    fun createWithFreeId(targetUrl: String, apiKeyId: String?, attempts: Int, newId: () -> String): ShortLink

    fun findById(id: String): ShortLink?

    fun existsById(id: String): Boolean

    fun findAllIds(): Set<String>

    /** Atomic: concurrent clicks are never lost (MLS-261). */
    fun countClick(id: String, clickedAt: LocalDateTime)

    /** Robots only bump their own counter, never the last-click date (MLS-273). */
    fun countBotClick(id: String)

    /** Enables or disables a link in one atomic write; false when no link has this [id] (MLS-17). */
    fun setEnabled(id: String, isEnabled: Boolean): Boolean
}
