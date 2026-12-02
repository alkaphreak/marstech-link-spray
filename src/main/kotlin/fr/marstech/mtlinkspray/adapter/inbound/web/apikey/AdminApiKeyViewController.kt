package fr.marstech.mtlinkspray.adapter.inbound.web.apikey
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.ADMIN_API_KEYS
import fr.marstech.mtlinkspray.domain.apikey.ApiKeyCreationResult
import fr.marstech.mtlinkspray.domain.apikey.ApiKeyService
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.constraints.NotBlank
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.*
import org.springframework.web.servlet.ModelAndView

private const val BASE_PATH = "/admin/api-keys"

/**
 * Admin page to manage API keys for client apps (MLS-203). Protected by HTTP Basic auth
 * (see `SecurityConfig`, restricted to the "/admin" path tree). Key creation is admin-only, never
 * self-service, per MLS-203 decision.
 *
 * A new raw key is rendered in the POST response itself, never carried through the HTTP session
 * to a redirect: a second instance behind the load balancer would not have it (MLS-285).
 */
@Controller
@RequestMapping(BASE_PATH)
class AdminApiKeyViewController(
    private val apiKeyService: ApiKeyService
) : ThymeleafViewControllerInterface {

    @GetMapping
    fun getView(httpServletRequest: HttpServletRequest): ModelAndView =
        getModelAndView(httpServletRequest).addObject("apiKeys", apiKeyService.listApiKeys())

    @PostMapping
    fun createApiKey(
        @RequestParam @NotBlank name: String,
        @RequestParam @NotBlank namespace: String,
        httpServletRequest: HttpServletRequest,
    ): ModelAndView = getViewWithNewKey(httpServletRequest, apiKeyService.createApiKey(name, namespace))

    @PostMapping("/{id}/toggle")
    fun toggleApiKey(
        @PathVariable @NotBlank id: String,
        @RequestParam isEnabled: Boolean,
    ): String {
        apiKeyService.setEnabled(id, isEnabled)
        return getRedirectUrl(BASE_PATH)
    }

    @PostMapping("/{id}/regenerate")
    fun regenerateSecret(
        @PathVariable @NotBlank id: String,
        @RequestParam @NotBlank secretFingerprint: String,
        httpServletRequest: HttpServletRequest,
    ): ModelAndView = getViewWithNewKey(httpServletRequest, apiKeyService.regenerateSecret(id, secretFingerprint))

    private fun getViewWithNewKey(httpServletRequest: HttpServletRequest, result: ApiKeyCreationResult): ModelAndView =
        getView(httpServletRequest)
            .addObject("newRawKey", result.rawKey)
            .addObject("newKeyName", result.apiKey.name)

    override fun getModelAndView(): ModelAndView = getModelAndView(ADMIN_API_KEYS)

    fun getModelAndView(httpServletRequest: HttpServletRequest): ModelAndView =
        getModelAndView(ADMIN_API_KEYS, httpServletRequest)
}
