package fr.marstech.mtlinkspray.domain.paste

import java.time.LocalDateTime
import java.util.UUID

data class Paste(
    val id: String = UUID.randomUUID().toString(),
    val title: String? = null,
    val content: String,
    val language: PastebinTextLanguageEnum = PastebinTextLanguageEnum.TEXT,
    val passwordHash: String? = null,
    val isPrivate: Boolean = false,
    val isPasswordProtected: Boolean = false,
    val creationDate: LocalDateTime = LocalDateTime.now(),
    val expiresAt: LocalDateTime? = null,
    val authorIpAddress: String? = null,
    /** The API key that created the paste (MLS-295); null for older pastes. */
    val apiKeyId: String? = null,
    /** A disabled paste answers as an unknown one, e.g. taken down with a leaked key (MLS-295). */
    val isEnabled: Boolean = true,
) {
    /** Whether the paste can be read at [now]: enabled and not expired (MLS-302). */
    fun isReadableAt(now: LocalDateTime): Boolean = isEnabled && (expiresAt == null || now.isBefore(expiresAt))
}
