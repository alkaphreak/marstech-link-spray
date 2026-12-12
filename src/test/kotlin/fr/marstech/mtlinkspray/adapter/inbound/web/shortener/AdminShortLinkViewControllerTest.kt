package fr.marstech.mtlinkspray.adapter.inbound.web.shortener

import fr.marstech.mtlinkspray.MtLinkSprayApplication
import fr.marstech.mtlinkspray.config.SecurityConfig
import fr.marstech.mtlinkspray.domain.shortener.ShortLink
import fr.marstech.mtlinkspray.domain.shortener.ShortenerService
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.*

@WebMvcTest(controllers = [AdminShortLinkViewController::class])
@ContextConfiguration(classes = [MtLinkSprayApplication::class])
@Import(SecurityConfig::class)
class AdminShortLinkViewControllerTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @MockitoBean
    lateinit var shortenerService: ShortenerService

    private val admin = httpBasic("admin", "test-admin-password")

    private fun givenLink(isEnabled: Boolean = true) =
        ShortLink(id = "aB3xY9", targetUrl = "https://example.com/target", isEnabled = isEnabled)

    @Test
    fun getLinksShouldRequireAuthentication() {
        mockMvc.perform(get("/admin/links"))
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun getLinksWithoutIdShouldShowTheLookupFormOnly() {
        mockMvc.perform(get("/admin/links").with(admin))
            .andExpect(status().isOk)
            .andExpect(view().name("admin/links"))
            .andExpect(model().attributeDoesNotExist("link", "searchedId"))
        verify(shortenerService, never()).getLink("aB3xY9")
    }

    @Test
    fun getLinksShouldShowTheLinkFoundFromItsShortUrl() {
        // Given
        `when`(shortenerService.getLink("aB3xY9")).thenReturn(givenLink())

        // When / Then: a full short URL is reduced to its id
        mockMvc.perform(get("/admin/links").param("id", " https://sol4.app/aB3xY9?utm=x ").with(admin))
            .andExpect(status().isOk)
            .andExpect(model().attribute("searchedId", "aB3xY9"))
            .andExpect(content().string(containsString("https://example.com/target")))
            .andExpect(content().string(containsString("/admin/links/aB3xY9/toggle")))
            .andExpect(content().string(containsString("name=\"_csrf\"")))
    }

    @Test
    fun getLinksShouldSayWhenNoLinkHasTheId() {
        // Given
        `when`(shortenerService.getLink("nope")).thenThrow(NoSuchElementException("Short link 'nope' does not exist"))

        // When / Then
        mockMvc.perform(get("/admin/links").param("id", "nope").with(admin))
            .andExpect(status().isOk)
            .andExpect(model().attributeDoesNotExist("link"))
            .andExpect(content().string(containsString("No short link has the id")))
    }

    @Test
    fun getLinksShouldNotHideAStoreFailureAsAnUnknownId() {
        // Given
        `when`(shortenerService.getLink("aB3xY9")).thenThrow(IllegalStateException("MongoDB unavailable"))

        // When / Then
        mockMvc.perform(get("/admin/links").param("id", "aB3xY9").with(admin))
            .andExpect(status().is5xxServerError)
            .andExpect(content().string(not(containsString("MongoDB unavailable"))))
    }

    @Test
    fun postToggleShouldBeRejectedWithoutCsrfToken() {
        mockMvc.perform(post("/admin/links/aB3xY9/toggle").param("isEnabled", "false").with(admin))
            .andExpect(status().isForbidden)
        verify(shortenerService, never()).setEnabled("aB3xY9", false)
    }

    @Test
    fun postToggleShouldDisableTheLinkAndRedirectToIt() {
        // Given
        `when`(shortenerService.setEnabled("aB3xY9", false)).thenReturn(givenLink(isEnabled = false))

        // When / Then
        mockMvc.perform(post("/admin/links/aB3xY9/toggle").param("isEnabled", "false").with(admin).with(csrf()))
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin/links?id=aB3xY9"))
        verify(shortenerService).setEnabled("aB3xY9", false)
    }

    @Test
    fun toLinkIdShouldAcceptABareIdOrAShortUrl() {
        assertEquals("aB3xY9", AdminShortLinkViewController.toLinkId("aB3xY9"))
        assertEquals("aB3xY9", AdminShortLinkViewController.toLinkId("https://sol4.app/aB3xY9/"))
        assertEquals("aB3xY9", AdminShortLinkViewController.toLinkId("https://sol4.app/aB3xY9#top"))
    }
}
