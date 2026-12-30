package fr.marstech.mtlinkspray.domain.shortener
import fr.marstech.mtlinkspray.adapter.inbound.web.shortener.RequestLinkUrls
import fr.marstech.mtlinkspray.domain.shared.ClientContext
import fr.marstech.mtlinkspray.adapter.outbound.ratelimit.AnonymousQuota
import jakarta.servlet.http.HttpServletRequest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

internal class SprayServiceShortenAndSprayTest {

    private val shortenerService: ShortenerService = mock(ShortenerService::class.java)
    private val sprayService: SprayService = SprayService(shortenerService, AnonymousQuota("Write", 1, 0))
    private lateinit var httpServletRequest: HttpServletRequest
    private lateinit var links: RequestLinkUrls
    private val client = ClientContext(ipAddress = null, apiKeyId = "key1")

    @BeforeEach
    fun setUp() {
        httpServletRequest = mock(HttpServletRequest::class.java)
        `when`(httpServletRequest.serverName).thenReturn("localhost")
        `when`(httpServletRequest.serverPort).thenReturn(80)
        `when`(httpServletRequest.scheme).thenReturn("http")
        links = RequestLinkUrls(httpServletRequest)
    }

    @Test
    fun shortenAndSprayShouldReturnShortenedSprayUrl() {
        // Given
        val urls = listOf("https://example.com", "https://example.org")
        val shortUrl1 = "http://localhost/abc"
        val shortUrl2 = "http://localhost/def"
        val finalShortUrl = "http://localhost/xyz"

        `when`(shortenerService.store("https://example.com", links, "key1")).thenReturn(shortUrl1)
        `when`(shortenerService.store("https://example.org", links, "key1")).thenReturn(shortUrl2)
        val sprayUrl = links.spray(listOf(shortUrl1, shortUrl2))
        `when`(shortenerService.store(sprayUrl, links, "key1")).thenReturn(finalShortUrl)

        // When
        val children = mutableListOf<String>()
        val result = sprayService.shortenAndSpray(urls, client, links) { children += it }

        // Then: only the per-URL links reach the callback, not the final spray link
        assertEquals(finalShortUrl, result)
        assertEquals(listOf(shortUrl1, shortUrl2), children)
    }

    @Test
    fun shortenAndSprayShouldThrowExceptionWhenUrlShorteningFails() {
        // Given
        val urls = listOf("https://example.com")
        `when`(shortenerService.store("https://example.com", links, "key1")).thenReturn(null)

        // When / Then
        assertThrows(UrlShorteningException::class.java) {
            sprayService.shortenAndSpray(urls, client, links)
        }
    }

    @Test
    fun shortenAndSprayShouldThrowExceptionWhenSprayUrlShorteningFails() {
        // Given
        val urls = listOf("https://example.com")
        val shortUrl = "http://localhost/abc"
        `when`(shortenerService.store("https://example.com", links, "key1")).thenReturn(shortUrl)
        val sprayUrl = links.spray(listOf(shortUrl))
        `when`(shortenerService.store(sprayUrl, links, "key1")).thenReturn(null)

        // When / Then
        assertThrows(UrlShorteningException::class.java) {
            sprayService.shortenAndSpray(urls, client, links)
        }
    }

    @Test
    fun shortenAndSprayShouldHandleSingleUrl() {
        // Given
        val urls = listOf("https://single.example.com")
        val shortUrl = "http://localhost/s1"
        val finalShortUrl = "http://localhost/final"
        `when`(shortenerService.store("https://single.example.com", links, "key1")).thenReturn(shortUrl)
        val sprayUrl = links.spray(listOf(shortUrl))
        `when`(shortenerService.store(sprayUrl, links, "key1")).thenReturn(finalShortUrl)

        // When
        val result = sprayService.shortenAndSpray(urls, client, links)

        // Then
        assertEquals(finalShortUrl, result)
    }

    @Test
    fun shortenAndSprayShouldSpendOneTokenPerLinkBeforeShortening() {
        // Given: 2 URLs cost 3 tokens, and this IP already spent 1 of its 3
        val quota = AnonymousQuota("Write", 3, 600_000)
        quota.count("unknown")
        val limited = SprayService(shortenerService, quota)

        // When / Then
        assertThrows(fr.marstech.mtlinkspray.domain.shared.QuotaExceededException::class.java) {
            limited.shortenAndSpray(listOf("https://example.com", "https://example.org"), client, links)
        }
        org.mockito.Mockito.verifyNoInteractions(shortenerService)
    }

    @Test
    fun shortenAndSprayShouldRejectMoreThanOneHundredUrls() {
        // When / Then
        val e = assertThrows(IllegalArgumentException::class.java) {
            sprayService.shortenAndSpray(List(101) { "https://example.com/$it" }, client, links)
        }
        org.junit.jupiter.api.Assertions.assertEquals("A spray holds at most 100 URLs", e.message)
        org.mockito.Mockito.verifyNoInteractions(shortenerService)
    }

    @Test
    fun shortenAndSprayShouldCreateNothingWhenOneUrlIsMalicious() {
        val urls = listOf("https://example.com", "https://evil.example")
        org.mockito.Mockito.doThrow(fr.marstech.mtlinkspray.domain.shared.ForbiddenException("malicious"))
            .`when`(shortenerService).rejectMalicious(urls)

        assertThrows(fr.marstech.mtlinkspray.domain.shared.ForbiddenException::class.java) {
            sprayService.shortenAndSpray(urls, client, links)
        }
        org.mockito.Mockito.verify(shortenerService, org.mockito.Mockito.never()).store("https://example.com", links, "key1")
    }
}
