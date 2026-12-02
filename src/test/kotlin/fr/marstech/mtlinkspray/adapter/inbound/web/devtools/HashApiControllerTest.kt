package fr.marstech.mtlinkspray.adapter.inbound.web.devtools

import fr.marstech.mtlinkspray.MtLinkSprayApplication
import fr.marstech.mtlinkspray.adapter.inbound.web.common.GlobalRestExceptionHandler
import fr.marstech.mtlinkspray.config.SecurityConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@WebMvcTest(controllers = [HashApiController::class])
@ContextConfiguration(classes = [MtLinkSprayApplication::class])
@Import(GlobalRestExceptionHandler::class, SecurityConfig::class)
class HashApiControllerTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @Test
    fun shouldReturnKnownDigestsOfAbc() {
        // Given / When / Then: FIPS 180 and RFC 1321 test vectors for "abc"
        mockMvc.perform(post("/api/hash").param("text", "abc"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.md5").value(ABC_MD5))
            .andExpect(jsonPath("$.sha1").value("a9993e364706816aba3e25717850c26c9cd0d89d"))
            .andExpect(jsonPath("$.sha256").value("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))
            .andExpect(jsonPath("$.sha512").value(ABC_SHA512))
    }

    @Test
    fun shouldRejectMissingText() {
        mockMvc.perform(post("/api/hash"))
            .andExpect(status().isBadRequest)
    }

    @Test
    fun shouldRejectTooLongText() {
        mockMvc.perform(post("/api/hash").param("text", "a".repeat(HashRequest.MAX_TEXT_LENGTH + 1)))
            .andExpect(status().isBadRequest)
    }

    @Test
    fun shouldMatchExpectedDigestIgnoringCaseAndSpaces() {
        val hashes = HashResponse.of("abc")
        assertEquals(listOf("MD5"), hashes.matching("  ${ABC_MD5.uppercase()} "))
        assertEquals(listOf("SHA-512"), hashes.matching(ABC_SHA512))
        assertEquals(emptyList<String>(), hashes.matching("nope"))
    }

    companion object {
        const val ABC_MD5 = "900150983cd24fb0d6963f7d28e17f72"
        const val ABC_SHA512 = "ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a" +
            "2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f"
    }
}
