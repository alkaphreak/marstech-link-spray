package fr.marstech.mtlinkspray.adapter.inbound.web.devtools

import jakarta.validation.Valid
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** POST, so the hashed text stays out of URLs and access logs. */
@RestController
@RequestMapping("/api/hash")
class HashApiController {

    @PostMapping
    fun hash(@Valid request: HashRequest): HashResponse = HashResponse.of(requireNotNull(request.text))
}
