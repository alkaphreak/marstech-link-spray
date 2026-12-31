package fr.marstech.mtlinkspray.adapter.inbound.web.shortener
import org.junit.jupiter.api.BeforeEach
import fr.marstech.mtlinkspray.domain.shared.ApiCaller
import fr.marstech.mtlinkspray.domain.shared.ApiKeyResolver
import fr.marstech.mtlinkspray.domain.shortener.LinkStats
import fr.marstech.mtlinkspray.MtLinkSprayApplication
import fr.marstech.mtlinkspray.config.SecurityConfig
import fr.marstech.mtlinkspray.config.ValidationConfig
import fr.marstech.mtlinkspray.adapter.inbound.web.common.GlobalRestExceptionHandler
import fr.marstech.mtlinkspray.domain.shortener.ShortenerService
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

// Full MVC slice with ValidationConfig, so @Validated runs through the same proxy as in production
@WebMvcTest(controllers = [ShortenerApiController::class])
@ContextConfiguration(classes = [MtLinkSprayApplication::class])
@Import(GlobalRestExceptionHandler::class, SecurityConfig::class, ValidationConfig::class)
class ShortenerApiControllerTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    // ApiKeyGate checks the key on creation routes (MLS-292); the mock accepts any key
    @MockitoBean
    lateinit var apiKeyResolver: ApiKeyResolver

    @MockitoBean
    lateinit var shortenerService: ShortenerService

    @BeforeEach
    fun acceptAnyKey() {
        whenever(apiKeyResolver.resolve(anyOrNull())).thenReturn(ApiCaller(apiKeyId = "key1", namespace = "app"))
    }

    @Test
    fun shouldGetShortenedUrl() {
        val inputUrl = "https://example.com"
        val shortenedUrl = "https://short.ly/abc123"

        whenever(shortenerService.shorten(any<String>(), any(), org.mockito.kotlin.eq("key1"))).thenReturn(shortenedUrl)

        mockMvc.perform(get("/api/url-shortener/shorten").param("url", inputUrl))
            .andExpect(status().isOk)
            .andExpect(content().string(shortenedUrl))
    }

    @Test
    fun shouldReturn400ForMissingUrl() {
        mockMvc.perform(get("/api/url-shortener/shorten"))
            .andExpect(status().isBadRequest)
    }

    @Test
    fun shouldReturn400ForBlankUrl() {
        mockMvc.perform(get("/api/url-shortener/shorten").param("url", ""))
            .andExpect(status().isBadRequest)
    }

    @Test
    fun shouldReturn400ForWhitespaceUrl() {
        mockMvc.perform(get("/api/url-shortener/shorten").param("url", "   "))
            .andExpect(status().isBadRequest)
    }

    @Test
    fun shouldReturn400WithFieldErrorForInvalidUrl() {
        mockMvc.perform(get("/api/url-shortener/shorten").param("url", "notaurl"))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.fieldErrors[0].field").value("url"))
            .andExpect(jsonPath("$.fieldErrors[0].message").value("URL must have a protocol (e.g., http:// or https://)"))
    }

    @Test
    fun shouldHandleServiceException() {
        whenever(shortenerService.shorten(any<String>(), any(), anyOrNull()))
            .thenThrow(IllegalArgumentException("Service error"))

        mockMvc.perform(get("/api/url-shortener/shorten").param("url", "https://example.com"))
            .andExpect(status().isBadRequest)
    }

    @Test
    fun shouldReturn500WhenServiceReturnsNull() {
        // Given
        val inputUrl = "https://example.com"
        whenever(shortenerService.shorten(any<String>(), any(), org.mockito.kotlin.eq("key1"))).thenReturn(null)

        // When / Then
        mockMvc.perform(get("/api/url-shortener/shorten").param("url", inputUrl))
            .andExpect(status().isInternalServerError)
    }

    @Test
    fun shouldCreateShortenedUrlWith201() {
        // Given
        val shortenedUrl = "https://short.ly/abc123"
        whenever(shortenerService.shorten(any<String>(), any(), org.mockito.kotlin.eq("key1"))).thenReturn(shortenedUrl)

        // When / Then
        mockMvc.perform(post("/api/url-shortener").contentType(APPLICATION_JSON).content("""{"url":"https://example.com"}"""))
            .andExpect(status().isCreated)
            .andExpect(header().string("Location", shortenedUrl))
            .andExpect(jsonPath("$.shortUrl").value(shortenedUrl))
    }

    @Test
    fun shouldReturn400WithFieldErrorForInvalidUrlInBody() {
        mockMvc.perform(post("/api/url-shortener").contentType(APPLICATION_JSON).content("""{"url":"notaurl"}"""))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.fieldErrors[0].field").value("url"))
    }

    @Test
    fun shouldReturn500OnPostWhenServiceReturnsNull() {
        // Given
        whenever(shortenerService.shorten(any<String>(), any(), org.mockito.kotlin.eq("key1"))).thenReturn(null)

        // When / Then
        mockMvc.perform(post("/api/url-shortener").contentType(APPLICATION_JSON).content("""{"url":"https://example.com"}"""))
            .andExpect(status().isInternalServerError)
    }
    @Test
    fun shouldReturnLinkStats() {
        whenever(shortenerService.getStats("abc123")).thenReturn(LinkStats(3, null, 2))

        mockMvc.perform(get("/api/url-shortener/abc123/stats"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.clickCount").value(3))
            .andExpect(jsonPath("$.botClickCount").value(2))
    }

    @Test
    fun shouldReturn404ForStatsOfUnknownLink() {
        whenever(shortenerService.getStats("nope")).thenThrow(NoSuchElementException("Short link 'nope' does not exist"))

        mockMvc.perform(get("/api/url-shortener/nope/stats"))
            .andExpect(status().isNotFound)
    }
}
