package fr.marstech.mtlinkspray.adapter.inbound.web.apikey

import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.ADMIN_API_KEY_CONTENT
import fr.marstech.mtlinkspray.domain.apikey.ApiKeyContentService
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.constraints.NotBlank
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.format.annotation.DateTimeFormat.ISO.DATE_TIME
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.ModelAndView
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit.MINUTES

private const val BASE_PATH = "/admin/api-keys/{id}/content"

/**
 * Admin page listing the short links and pastes an API key created, to disable them together when the
 * key leaks, or to undo it (MLS-295). HTTP Basic auth and CSRF, like the whole "/admin" path tree.
 */
@Controller
@RequestMapping(BASE_PATH)
class AdminApiKeyContentViewController(
    private val apiKeyContentService: ApiKeyContentService,
) : ThymeleafViewControllerInterface {

    @GetMapping
    fun getView(
        @PathVariable @NotBlank id: String,
        @RequestParam(required = false) @DateTimeFormat(iso = DATE_TIME) since: LocalDateTime?,
        httpServletRequest: HttpServletRequest,
    ): ModelAndView = getModelAndView(ADMIN_API_KEY_CONTENT, httpServletRequest)
        .addObject("report", apiKeyContentService.getContent(id, since))
        .addObject("since", since)
        .addObject("serverTime", LocalDateTime.now().truncatedTo(MINUTES))

    @PostMapping("/disable")
    fun disable(
        @PathVariable @NotBlank id: String,
        @RequestParam(required = false) @DateTimeFormat(iso = DATE_TIME) since: LocalDateTime?,
        redirectAttributes: RedirectAttributes,
    ): String {
        apiKeyContentService.disable(id, since)
        return redirectToView(id, since, redirectAttributes)
    }

    @PostMapping("/restore")
    fun restore(
        @PathVariable @NotBlank id: String,
        @RequestParam(required = false) @DateTimeFormat(iso = DATE_TIME) since: LocalDateTime?,
        redirectAttributes: RedirectAttributes,
    ): String {
        apiKeyContentService.restore(id)
        return redirectToView(id, since, redirectAttributes)
    }

    override fun getModelAndView(): ModelAndView = getModelAndView(ADMIN_API_KEY_CONTENT)

    private fun redirectToView(id: String, since: LocalDateTime?, redirectAttributes: RedirectAttributes): String {
        redirectAttributes.addAttribute("id", id)
        since?.let { redirectAttributes.addAttribute("since", it.toString()) }
        return getRedirectUrl(BASE_PATH)
    }
}
