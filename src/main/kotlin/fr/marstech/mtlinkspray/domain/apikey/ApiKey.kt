package fr.marstech.mtlinkspray.domain.apikey

import java.security.MessageDigest
import java.time.LocalDateTime
import java.util.HexFormat
import java.util.UUID

/**
 * A client application ("app") authorized to call the API (MLS-203). MLS itself is treated as an
 * app like any other.
 *
 * The API key handed out to clients has the form `{keyId}.{secret}`: [keyId] is a public,
 * non-secret identifier used for fast lookup, while only the hash of the secret part
 * ([secretHash]) is kept - the raw secret is never stored.
 */
data class ApiKey(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val keyId: String,
    val secretHash: String,
    val namespace: String,
    val creationDate: LocalDateTime = LocalDateTime.now(),
    val isEnabled: Boolean = true,
) {
    /**
     * Non-secret tag of the current secret, sent back by the regenerate form so a replayed
     * submission (F5 on the result page) is refused instead of rotating the key again (MLS-285).
     */
    val secretFingerprint: String
        get() = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(secretHash.toByteArray())).take(16)
}
