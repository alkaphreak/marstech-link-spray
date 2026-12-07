package fr.marstech.mtlinkspray.adapter.inbound.web.shortener
import fr.marstech.mtlinkspray.adapter.inbound.web.common.NetworkUtils.clientContext
import fr.marstech.mtlinkspray.domain.signature.ResourceType.SHORT_LINK
import fr.marstech.mtlinkspray.domain.signature.ResourceType.SPRAY
import fr.marstech.mtlinkspray.domain.shortener.SprayService
import fr.marstech.mtlinkspray.domain.signature.WriteSignatureService
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.servlet.ModelAndView
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ViewSprayControllerTest {

    private val sprayService: SprayService = mock(SprayService::class.java)
    private val writeSignatureService: WriteSignatureService = mock(WriteSignatureService::class.java)
    private val controller = ViewSprayController(sprayService, writeSignatureService)

    @Test
    fun getSprayPageShouldReturnCorrectView() {
        val request = MockHttpServletRequest()
        val result: ModelAndView = controller.getSprayPage(request)

        assertEquals("spray", result.viewName)
        assertNotNull(result.model["headers"])
    }

    @Test
    fun postSprayShouldReturnCorrectViewWithModel() {
        val request = MockHttpServletRequest()
        // MLS-293: the plain form shortens too
        whenever(sprayService.shortenAndSpray(any(), any(), any(), any())).thenReturn("http://localhost/abc123")
        val result: ModelAndView = controller.getLink("https://example.com", null, request)

        assertEquals("spray", result.viewName)
        assertNotNull(result.model["linkList"])
        assertNotNull(result.model["linkListText"])
        assertNotNull(result.model["linkSpray"])
    }

    @Test
    fun postSprayShouldReturnEmptyLinkListWhenInputIsBlank() {
        // Given
        val request = MockHttpServletRequest()

        // When
        val result: ModelAndView = controller.getLink("   ", null, request)

        // Then
        assertEquals("spray", result.viewName)
        val linkList = result.model["linkList"] as? List<*>
        assertNotNull(linkList)
        assertTrue(linkList.isEmpty())
    }

    @Test
    fun getSprayOpenShouldListOnlyThisHostsShortLinks() {
        val request = MockHttpServletRequest().apply { serverName = "sol4.app" }
        val sprayList = listOf(
            "https://sol4.app/abc12", "http://SOL4.APP/Xy9", "https://sol4.app/s-Ab_1", // this host's short links: kept
            "https://example.com", "https://sol4.space/abc12", "https://sol4.app/spray/open?spray=x",
            "https://sol4.app/abc12?x=1", "javascript:alert(1)", "https://evil.example@sol4.app.evil/abc", "https://evil.example@sol4.app/abc12",
        )
        val response = MockHttpServletResponse()
        val result: ModelAndView = controller.getSpray(sprayList, request, response)

        assertEquals("noindex, nofollow", response.getHeader("X-Robots-Tag"))
        assertEquals("spray", result.viewName)
        assertEquals(listOf("https://sol4.app/abc12", "http://SOL4.APP/Xy9", "https://sol4.app/s-Ab_1"), result.model["spray"])
        assertEquals(7, result.model["sprayIgnored"])
    }

    @Test
    fun postShortenedSprayShouldReturnCorrectViewWithShortenedLink() {
        // Given
        val request = MockHttpServletRequest()
        val shortenedUrl = "http://localhost/abc123"
        val childUrl = "http://localhost/child1"
        val fp = "ab".repeat(32)
        whenever(sprayService.shortenAndSpray(eq(listOf("https://example.com")), eq(clientContext(request)), any(), any()))
            .thenAnswer { invocation ->
                invocation.getArgument<(String) -> Unit>(3).invoke(childUrl)
                shortenedUrl
            }

        // When
        val result: ModelAndView = controller.getShortenedSpray("https://example.com", fp, request)

        // Then: the child short link is signed as well as the spray
        assertEquals("spray", result.viewName)
        assertNotNull(result.model["linkList"])
        assertNotNull(result.model["linkListText"])
        assertEquals(shortenedUrl, result.model["linkSpray"])
        assertEquals(true, result.model["linkSprayShortened"])
        verify(writeSignatureService).record(SHORT_LINK, childUrl, fp, clientContext(request))
        verify(writeSignatureService).record(SPRAY, shortenedUrl, fp, clientContext(request))
    }
}