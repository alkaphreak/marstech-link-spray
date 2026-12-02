package fr.marstech.mtlinkspray.adapter.inbound.web.devtools

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

data class HashRequest(
    @field:NotNull(message = "Text is required")
    @field:Size(max = HashRequest.MAX_TEXT_LENGTH, message = "Text must not exceed 100000 characters")
    val text: String? = null,
) {
    companion object {
        const val MAX_TEXT_LENGTH = 100_000
    }
}
