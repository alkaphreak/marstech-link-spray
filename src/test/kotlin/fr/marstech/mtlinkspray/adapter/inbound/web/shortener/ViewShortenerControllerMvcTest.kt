package fr.marstech.mtlinkspray.adapter.inbound.web.shortener
import org.junit.jupiter.api.BeforeEach
import fr.marstech.mtlinkspray.domain.shared.ApiCaller
import fr.marstech.mtlinkspray.domain.shared.ApiKeyResolver
import fr.marstech.mtlinkspray.MtLinkSprayApplication
import fr.marstech.mtlinkspray.config.SecurityConfig
import fr.marstech.mtlinkspray.config.ValidationConfig
import fr.marstech.mtlinkspray.adapter.inbound.web.common.RootApiController
import fr.marstech.mtlinkspray.adapter.inbound.web.common.GlobalRestExceptionHandler
import fr.marstech.mtlinkspray.domain.shared.ForbiddenException
import fr.marstech.mtlinkspray.domain.shortener.ShortenerService
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

// MLS-59: the web form must enforce the same URL rules (length, protocol) as the API
// RootApiController: the page layout reads @rootApiController.version
@WebMvcTest(controllers = [ViewShortenerController::class, RootApiController::class])
@ContextConfiguration(classes = [MtLinkSprayApplication::class])
@Import(GlobalRestExceptionHandler::class, SecurityConfig::class, ValidationConfig::class)
class ViewShortenerControllerMvcTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    // ApiKeyGate checks the key on creation routes (MLS-292); the mock accepts any key
    @MockitoBean
    lateinit var apiKeyResolver: ApiKeyResolver

    @MockitoBean
    lateinit var shortenerService: ShortenerService

    @MockitoBean
    lateinit var writeSignatureService: fr.marstech.mtlinkspray.domain.signature.WriteSignatureService

    @BeforeEach
    fun acceptAnyKey() {
        whenever(apiKeyResolver.resolve(anyOrNull())).thenReturn(ApiCaller(apiKeyId = "key1", namespace = "app"))
    }

    @Test
    fun shouldRecordWriteSignatureWithFingerprint() {
        // Given
        whenever(shortenerService.shorten(any<String>(), any(), org.mockito.kotlin.eq("key1"))).thenReturn("https://short.ly/abc123")

        // When
        mockMvc.perform(post("/shortener").param(INPUT_LINK, "https://example.com").param("fp", "ab".repeat(32)))
            .andExpect(status().isOk)

        // Then
        verify(writeSignatureService).record(
            org.mockito.kotlin.eq(fr.marstech.mtlinkspray.domain.signature.ResourceType.SHORT_LINK),
            org.mockito.kotlin.eq("https://short.ly/abc123"),
            org.mockito.kotlin.eq("ab".repeat(32)),
            any(),
        )
    }

    @Test
    fun shouldShortenValidUrl() {
        // Given
        whenever(shortenerService.shorten(any<String>(), any(), org.mockito.kotlin.eq("key1"))).thenReturn("https://short.ly/abc123")

        // When / Then
        mockMvc.perform(post("/shortener").param(INPUT_LINK, "https://example.com"))
            .andExpect(status().isOk)
    }

    @Test
    fun shouldRejectUrlLongerThan2048Characters() {
        // Given
        val tooLong = "https://example.com/" + "a".repeat(2049)

        // When / Then
        mockMvc.perform(post("/shortener").param(INPUT_LINK, tooLong))
            .andExpect(status().isBadRequest)
        verify(shortenerService, never()).shorten(any<String>(), any(), anyOrNull())
    }

    @Test
    fun shouldRejectNonHttpProtocol() {
        // When / Then
        mockMvc.perform(post("/shortener").param(INPUT_LINK, "ftp://example.com/file"))
            .andExpect(status().isBadRequest)
        verify(shortenerService, never()).shorten(any<String>(), any(), anyOrNull())
    }

    @Test
    fun shouldRenderA403PageForAMaliciousUrl() {
        // Given (MLS-120)
        whenever(shortenerService.shorten(any<String>(), any(), anyOrNull())).thenThrow(ForbiddenException(ShortenerService.MALICIOUS_URL))

        // When / Then
        mockMvc.perform(post("/shortener").param(INPUT_LINK, "https://evil.example").accept(MediaType.TEXT_HTML))
            .andExpect(status().isForbidden)
    }

    private companion object {
        const val INPUT_LINK = "input-link"
    }
}
