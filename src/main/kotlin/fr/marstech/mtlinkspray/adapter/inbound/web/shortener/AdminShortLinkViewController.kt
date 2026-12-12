package fr.marstech.mtlinkspray.adapter.inbound.web.shortener

import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.ADMIN_LINKS
import fr.marstech.mtlinkspray.domain.shortener.ShortenerService
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.constraints.NotBlank
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.*
import org.springframework.web.servlet.ModelAndView
import org.springframework.web.servlet.mvc.support.RedirectAttributes

private const val BASE_PATH = "/admin/links"

/**
 * Admin page to look up a short link and disable or re-enable it, e.g. to take one down after an abuse
 * report (MLS-17). A disabled link answers 404 like an unknown one. Protected by HTTP Basic auth and CSRF
 * (see `SecurityConfig`, the "/admin" path tree).
 */
@Controller
@RequestMapping(BASE_PATH)
class AdminShortLinkViewController(
    private val shortenerService: ShortenerService,
) : ThymeleafViewControllerInterface {

    /** Shows the link whose id (or full short URL) is in [id], if any. */
    @GetMapping
    fun getView(
        @RequestParam(required = false) id: String?,
        httpServletRequest: HttpServletRequest,
    ): ModelAndView {
        val modelAndView = getModelAndView(httpServletRequest)
        val linkId = id?.let(::toLinkId)?.takeIf { it.isNotEmpty() } ?: return modelAndView
        return modelAndView
            .addObject("searchedId", linkId)
            .addObject("link", findLink(linkId))
    }

    /** Null only for an unknown id: any other failure (e.g. MongoDB down) reaches the error handler. */
    private fun findLink(id: String) = try {
        shortenerService.getLink(id)
    } catch (_: NoSuchElementException) {
        null
    }

    @PostMapping("/{id}/toggle")
    fun toggleLink(
        @PathVariable @NotBlank id: String,
        @RequestParam isEnabled: Boolean,
        redirectAttributes: RedirectAttributes,
    ): String {
        val link = shortenerService.setEnabled(id, isEnabled)
        redirectAttributes.addAttribute("id", link.id)
        return getRedirectUrl(BASE_PATH)
    }

    override fun getModelAndView(): ModelAndView = getModelAndView(ADMIN_LINKS)

    fun getModelAndView(httpServletRequest: HttpServletRequest): ModelAndView =
        getModelAndView(ADMIN_LINKS, httpServletRequest)

    companion object {
        /** Accepts a bare id or a full short URL (`https://host/{id}`, query or fragment ignored). */
        fun toLinkId(input: String): String =
            input.trim().substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
    }
}
