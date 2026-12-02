package fr.marstech.mtlinkspray.adapter.inbound.web.devtools
import fr.marstech.mtlinkspray.adapter.inbound.web.common.NetworkUtils
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.IP
import fr.marstech.mtlinkspray.domain.devtools.IpService
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.Validator
import org.springframework.http.HttpHeaders.CACHE_CONTROL
import org.springframework.http.HttpStatus.BAD_REQUEST
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.ModelAndView

/** Nothing is stored or logged: the address is looked up and rendered. */
@Controller
@RequestMapping("/ip")
class ViewIpController(
    private val ipService: IpService,
    private val validator: Validator,
) : ThymeleafViewControllerInterface {

    override fun getModelAndView(): ModelAndView = getModelAndView(IP)

    /**
     * The caller's own address is rendered with the page; the WebRTC check compares against it.
     * no-store: the page carries the caller's IP, so no shared cache may keep it.
     */
    @GetMapping
    fun home(request: HttpServletRequest, response: HttpServletResponse): ModelAndView {
        response.setHeader(CACHE_CONTROL, NO_STORE)
        return getModelAndView().addAllObjects(lookup(null, request))
    }

    /** htmx fragment (MLS-289): no ip means the caller's own address, as GET /api/ip. */
    @GetMapping("/results")
    fun results(
        @RequestParam(required = false) ip: String?,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): ModelAndView {
        response.setHeader(CACHE_CONTROL, NO_STORE)
        val model = lookup(ip?.trim(), request)
        // own: "My IP" also refreshes the WebRTC button (address and state) out of band
        return ModelAndView("${IP.viewName} :: info", model + ("own" to (ip == null)))
            .apply { if ("error" in model) status = BAD_REQUEST }
    }

    private fun lookup(ip: String?, request: HttpServletRequest): Map<String, Any> {
        validator.validate(IpLookupRequest(ip)).firstOrNull()?.let { return mapOf("error" to it.message) }
        return try {
            mapOf("info" to ipService.lookup(ip ?: NetworkUtils.getIpAddress(request).orEmpty()))
        } catch (e: IllegalArgumentException) {
            mapOf("error" to (e.message ?: "Invalid IP address"))
        }
    }

    private companion object {
        const val NO_STORE = "no-store"
    }
}
