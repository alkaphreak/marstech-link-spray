package fr.marstech.mtlinkspray.adapter.inbound.web.common
import fr.marstech.mtlinkspray.domain.apikey.ApiKeyService
import fr.marstech.mtlinkspray.domain.signature.WriteSignatureService
import org.hamcrest.Matchers.containsString
import fr.marstech.mtlinkspray.domain.dashboard.Dashboard
import fr.marstech.mtlinkspray.domain.dashboard.DashboardLink
import fr.marstech.mtlinkspray.domain.dashboard.DashboardTheme
import fr.marstech.mtlinkspray.domain.dashboard.DashboardService
import org.junit.jupiter.api.Test
import org.mockito.kotlin.whenever
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import fr.marstech.mtlinkspray.config.SecurityConfig
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

/**
 * Renders every Thymeleaf view through the full context (MLS-245): the per-controller unit tests
 * only check the view name, so a template that fails to parse (MLS-241: `[[...]]` in qr.html's
 * script read as an inline expression) still passed them.
 */
@SpringBootTest
@AutoConfigureMockMvc
internal class ViewRenderingTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    // No MongoDB in the test profile: the admin view lists API keys, so stub the service. The class
    // also implements ApiKeyResolver, so this one mock serves both types.
    @MockitoBean
    private lateinit var apiKeyService: ApiKeyService

    @MockitoBean
    private lateinit var writeSignatureService: WriteSignatureService

    @MockitoBean
    private lateinit var dashboardService: DashboardService

    @Value("\${mt.link-spray.admin.username}")
    private lateinit var adminUsername: String

    @Value("\${mt.link-spray.admin.password}")
    private lateinit var adminPassword: String

    @ParameterizedTest
    @CsvSource(
        "/, site-menu",
        "/qr, qrForm",
        "/spray, inputLinkList",
        "/mailto, mailtoForm",
        "/dns, dnsForm",
        "/ip, ipInfo",
        "/fingerprint, fingerprintRun",
        "/paste, inputPasteBinTextArea",
        "/random, randomForm",
        "/sleep, sleepForm",
        "/cron, cronKeyForm",
        "/uuid, uuid-value",
        "/hash, hashForm",
        "/shortener, input-link",
        "/dashboard, input-dashboard-name",
        "/abuse, inputAbuseDecsription",
        "/privacy, privacy-retention",
        "/api-key, api-key-status",
    )
    fun shouldRenderPublicView(path: String, elementId: String) {
        // Given / When / Then
        mockMvc.perform(get(path))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("id=\"$elementId\"")))
            .andExpect(header().string("Content-Security-Policy", SecurityConfig.CONTENT_SECURITY_POLICY))
            .andExpect(header().doesNotExist("Content-Security-Policy-Report-Only"))
    }

    @Test
    fun shouldRenderHashResultAndComparison() {
        // Given / When / Then: the POST branches of hash.html (MLS-106)
        mockMvc.perform(post("/hash").param("text", "abc").param("expected", "900150983cd24fb0d6963f7d28e17f72"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("id=\"hash-match\"")))
            .andExpect(content().string(containsString("id=\"hash-sha512\"")))
        mockMvc.perform(post("/hash").param("text", "a".repeat(100_001)))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("id=\"hash-error\"")))
    }

    @Test
    fun shouldRenderPublicLinkPage() {
        // Given
        whenever(dashboardService.getDashboardBySlug("me")).thenReturn(
            Dashboard(
                name = "Me", slug = "me", bio = "Hello", avatarUrl = "https://img.example/a.png", theme = DashboardTheme.DARK,
                items = listOf(DashboardLink(name = "Site", url = "https://example.com"))
            )
        )
        // When / Then
        mockMvc.perform(get("/p/me"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("data-bs-theme=\"dark\"")))
            .andExpect(content().string(containsString("id=\"dashboard-bio\"")))
            .andExpect(content().string(containsString("href=\"https://example.com\"")))
            .andExpect(header().string("Content-Security-Policy", SecurityConfig.CONTENT_SECURITY_POLICY))
    }

    @Test
    fun shouldRenderAdminApiKeysView() {
        // Given / When / Then
        mockMvc.perform(get("/admin/api-keys").with(httpBasic(adminUsername, adminPassword)))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("id=\"input-namespace\"")))
            .andExpect(header().string("Content-Security-Policy", SecurityConfig.CONTENT_SECURITY_POLICY))
    }

    @Test
    fun shouldRenderAdminSignaturesView() {
        // Given / When / Then
        mockMvc.perform(get("/admin/signatures?resourceId=abc").with(httpBasic(adminUsername, adminPassword)))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("No signature for this resource.")))
    }

    @Test
    fun shouldPutFingerprintFieldOnWriteForms() {
        // Given / When / Then
        listOf("/shortener", "/paste").forEach { path ->
            mockMvc.perform(get(path))
                .andExpect(content().string(containsString("data-fingerprint")))
                .andExpect(content().string(containsString("name=\"fp\"")))
        }
    }
}
