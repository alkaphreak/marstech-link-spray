package fr.marstech.mtlinkspray.adapter.inbound.web.shortener
import org.mockito.kotlin.anyOrNull
import org.junit.jupiter.api.BeforeEach
import fr.marstech.mtlinkspray.domain.shared.ApiCaller
import fr.marstech.mtlinkspray.domain.shared.ApiKeyResolver
import fr.marstech.mtlinkspray.domain.shortener.LinkUrls
import fr.marstech.mtlinkspray.config.SecurityConfig
import fr.marstech.mtlinkspray.domain.shortener.SprayService
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@WebMvcTest(SprayApiController::class)
@Import(SecurityConfig::class)
class SprayApiControllerTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    // ApiKeyGate checks the key on creation routes (MLS-292); the mock accepts any key
    @MockitoBean
    lateinit var apiKeyResolver: ApiKeyResolver

    @MockitoBean
    lateinit var sprayService: SprayService

    @BeforeEach
    fun acceptAnyKey() {
        whenever(apiKeyResolver.resolve(anyOrNull())).thenReturn(ApiCaller(apiKeyId = "key1", namespace = "app"))
    }

    @Test
    fun shouldReturn400ForEmptyLinkList() {
        get("/api/spray")
            .let(mockMvc::perform)
            .andExpect(status().isBadRequest)
    }

    @Test
    fun shouldReturn400ForBlankLinks() {
        get("/api/spray")
            .param("inputLinkList", "", "   ")
            .let(mockMvc::perform)
            .andExpect(status().isBadRequest)
    }

    @Test
    fun shouldReturnShortenedSprayLinkWhenShortenIsTrue() {
        // Given
        val expectedShortUrl = "http://localhost/xyz789"
        whenever(sprayService.shortenAndSpray(any(), any(), any<LinkUrls>())).thenReturn(expectedShortUrl)

        // When / Then
        get("/api/spray")
            .param("inputLinkList", "https://example.com", "https://example.org")
            .param("shorten", "true")
            .let(mockMvc::perform)
            .andExpect(status().isOk)
            .andExpect(content().string(expectedShortUrl))
    }

    /** MLS-293: a spray is always shortened, `shorten=false` or no `shorten` alike, since `/spray/open` lists short links only. */
    @Test
    fun shouldShortenEvenWithoutOrAgainstTheShortenParam() {
        val expectedShortUrl = "http://localhost/xyz789"
        whenever(sprayService.shortenAndSpray(any(), any(), any<LinkUrls>())).thenReturn(expectedShortUrl)

        for (shorten in listOf(null, "false")) {
            get("/api/spray")
                .param("inputLinkList", "https://example.com", "https://example.org")
                .apply { shorten?.let { param("shorten", it) } }
                .let(mockMvc::perform)
                .andExpect(status().isOk)
                .andExpect(content().string(expectedShortUrl))
        }
    }
}
