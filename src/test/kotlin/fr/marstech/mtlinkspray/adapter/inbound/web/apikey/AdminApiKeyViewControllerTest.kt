package fr.marstech.mtlinkspray.adapter.inbound.web.apikey
import fr.marstech.mtlinkspray.MtLinkSprayApplication
import fr.marstech.mtlinkspray.config.SecurityConfig
import fr.marstech.mtlinkspray.domain.apikey.ApiKey
import fr.marstech.mtlinkspray.domain.apikey.ApiKeyCreationResult
import fr.marstech.mtlinkspray.domain.apikey.ApiKeyService
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.eq
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.http.MediaType
import fr.marstech.mtlinkspray.adapter.inbound.web.common.RootApiController
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.*

// RootApiController: the error page layout reads @rootApiController.version
@WebMvcTest(controllers = [AdminApiKeyViewController::class, RootApiController::class])
@ContextConfiguration(classes = [MtLinkSprayApplication::class])
@Import(SecurityConfig::class)
class AdminApiKeyViewControllerTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @MockitoBean
    lateinit var apiKeyService: ApiKeyService

    private fun givenApiKey(): ApiKey = ApiKey(
        id = "id1",
        name = "Maeva App",
        keyId = "key123",
        secretHash = "hash",
        namespace = "maeva-app-1",
    )

    @Test
    fun getApiKeysShouldRequireAuthentication() {
        mockMvc.perform(get("/admin/api-keys"))
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun getApiKeysShouldReturnListWhenAuthenticated() {
        `when`(apiKeyService.listApiKeys()).thenReturn(listOf(givenApiKey()))

        mockMvc.perform(get("/admin/api-keys").with(httpBasic("admin", "test-admin-password")))
            .andExpect(status().isOk)
            .andExpect(view().name("admin/api-keys"))
            .andExpect(model().attributeExists("apiKeys"))
            .andExpect(content().string(containsString("name=\"_csrf\"")))
    }

    @Test
    fun postApiKeysShouldBeRejectedWithoutCsrfToken() {
        mockMvc.perform(
            post("/admin/api-keys")
                .with(httpBasic("admin", "test-admin-password"))
                .param("name", "Maeva App")
                .param("namespace", "maeva-app-1")
        )
            .andExpect(status().isForbidden)
    }

    @Test
    fun postApiKeysShouldCreateKeyAndRenderItWithoutRedirect() {
        val apiKey = givenApiKey()
        `when`(apiKeyService.createApiKey("Maeva App", "maeva-app-1"))
            .thenReturn(ApiKeyCreationResult(apiKey = apiKey, rawKey = "key123.s3cr3t"))
        `when`(apiKeyService.listApiKeys()).thenReturn(listOf(apiKey))

        mockMvc.perform(
            post("/admin/api-keys")
                .with(csrf())
                .with(httpBasic("admin", "test-admin-password"))
                .param("name", "Maeva App")
                .param("namespace", "maeva-app-1")
        )
            .andExpect(status().isOk)
            .andExpect(view().name("admin/api-keys"))
            .andExpect(model().attribute("newKeyName", "Maeva App"))
            .andExpect(content().string(containsString("data-key=\"key123.s3cr3t\"")))
            .andExpect(content().string(containsString("data-replace-url=\"/admin/api-keys\"")))
            .andExpect(content().string(containsString("/assets/js/mt-script.js")))
    }

    @Test
    fun postApiKeysShouldRequireAuthentication() {
        mockMvc.perform(
            post("/admin/api-keys")
                .with(csrf())
                .param("name", "Maeva App")
                .param("namespace", "maeva-app-1")
        )
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun toggleApiKeyShouldDisableAndRedirect() {
        doAnswer { givenApiKey().copy(isEnabled = false) }
            .`when`(apiKeyService).setEnabled(eq("id1"), eq(false))

        mockMvc.perform(
            post("/admin/api-keys/id1/toggle")
                .with(csrf())
                .with(httpBasic("admin", "test-admin-password"))
                .param("isEnabled", "false")
        )
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin/api-keys"))
    }

    @Test
    fun toggleApiKeyShouldRequireAuthentication() {
        mockMvc.perform(
            post("/admin/api-keys/id1/toggle")
                .with(csrf())
                .param("isEnabled", "false")
        )
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun regenerateSecretShouldRenderNewRawKeyWithoutRedirect() {
        // Given
        `when`(apiKeyService.regenerateSecret("id1", "fp1"))
            .thenReturn(ApiKeyCreationResult(apiKey = givenApiKey(), rawKey = "key123.n3wS3cr3t"))
        `when`(apiKeyService.listApiKeys()).thenReturn(listOf(givenApiKey()))

        // When / Then
        mockMvc.perform(
            post("/admin/api-keys/id1/regenerate")
                .with(csrf())
                .with(httpBasic("admin", "test-admin-password"))
                .param("secretFingerprint", "fp1")
        )
            .andExpect(status().isOk)
            .andExpect(model().attribute("newRawKey", "key123.n3wS3cr3t"))
            .andExpect(model().attribute("newKeyName", "Maeva App"))
    }

    @Test
    fun getViewShouldRenderEmptyListMessage() {
        `when`(apiKeyService.listApiKeys()).thenReturn(emptyList())

        mockMvc.perform(get("/admin/api-keys").with(httpBasic("admin", "test-admin-password")))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("No API key created yet.")))
    }

    @Test
    fun regenerateSecretShouldStillRenderNewRawKeyWhenListingFails() {
        `when`(apiKeyService.regenerateSecret("id1", "fp1"))
            .thenReturn(ApiKeyCreationResult(apiKey = givenApiKey(), rawKey = "key123.n3wS3cr3t"))
        `when`(apiKeyService.listApiKeys()).thenThrow(IllegalStateException("Mongo down"))

        mockMvc.perform(
            post("/admin/api-keys/id1/regenerate")
                .with(csrf())
                .with(httpBasic("admin", "test-admin-password"))
                .param("secretFingerprint", "fp1")
        )
            .andExpect(status().isOk)
            .andExpect(model().attribute("newRawKey", "key123.n3wS3cr3t"))
            .andExpect(model().attribute("apiKeysUnavailable", true))
            .andExpect(content().string(containsString("API key list unavailable")))
    }

    @Test
    fun regenerateSecretShouldAnswerBadRequestOnReplayedForm() {
        `when`(apiKeyService.regenerateSecret("id1", "stale"))
            .thenThrow(IllegalArgumentException("This secret was already regenerated: reload the API keys page"))

        mockMvc.perform(
            post("/admin/api-keys/id1/regenerate")
                .with(csrf())
                .with(httpBasic("admin", "test-admin-password"))
                .param("secretFingerprint", "stale")
                .accept(MediaType.TEXT_HTML)
        )
            .andExpect(status().isBadRequest)
            .andExpect(view().name("error"))
            .andExpect(model().attribute("errorMessage", "This secret was already regenerated: reload the API keys page"))
    }

    @Test
    fun regenerateSecretShouldRequireAuthentication() {
        mockMvc.perform(post("/admin/api-keys/id1/regenerate").with(csrf()))
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun getApiKeysShouldOfferRegenerateActionPerKey() {
        `when`(apiKeyService.listApiKeys()).thenReturn(listOf(givenApiKey()))

        mockMvc.perform(get("/admin/api-keys").with(httpBasic("admin", "test-admin-password")))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("/admin/api-keys/id1/regenerate")))
            .andExpect(content().string(containsString("value=\"${givenApiKey().secretFingerprint}\"")))
    }
}
