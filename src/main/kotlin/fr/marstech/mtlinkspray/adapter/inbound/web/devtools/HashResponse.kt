package fr.marstech.mtlinkspray.adapter.inbound.web.devtools

import java.security.MessageDigest

/** Lowercase hex digests of a UTF-8 text. MD5 and SHA-1 are broken: checksums only, never security. */
data class HashResponse(
    val md5: String,
    val sha1: String,
    val sha256: String,
    val sha512: String,
) {
    /** Names of the digests equal to [expected], case and surrounding spaces ignored. */
    fun matching(expected: String): List<String> {
        val wanted = expected.trim().lowercase()
        return mapOf("MD5" to md5, "SHA-1" to sha1, "SHA-256" to sha256, "SHA-512" to sha512)
            .filterValues { it == wanted }.keys.toList()
    }

    companion object {
        fun of(text: String): HashResponse {
            val bytes = text.toByteArray(Charsets.UTF_8)
            fun digest(algorithm: String) = MessageDigest.getInstance(algorithm).digest(bytes).toHexString()
            return HashResponse(digest("MD5"), digest("SHA-1"), digest("SHA-256"), digest("SHA-512"))
        }
    }
}
