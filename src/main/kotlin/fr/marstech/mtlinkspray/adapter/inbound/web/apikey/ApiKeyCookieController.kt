package fr.marstech.mtlinkspray.adapter.inbound.web.apikey
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ApiKeyRequiredException
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.API_KEY
import fr.marstech.mtlinkspray.domain.shared.ApiKeyResolver
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseCookie
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.ModelAndView
import java.time.Duration

/**
 * Lets a browser user enter their API key once (MLS-292): checked, then kept in an HttpOnly cookie that
 * every page form sends, since creating links and pastes needs a key ([ApiKeyGate]).
 */
@Controller
@RequestMapping("/api-key")
class ApiKeyCookieController(private val resolver: ApiKeyResolver) : ThymeleafViewControllerInterface {

    override fun getModelAndView() = getModelAndView(API_KEY)

    @GetMapping
    fun getPage(request: HttpServletRequest): ModelAndView =
        getModelAndView().addObject("keySet", request.cookies?.any { it.name == API_KEY_COOKIE } == true)

    /** Throws [ApiKeyRequiredException] (401) on an invalid key, so a typo is never stored. */
    @PostMapping
    fun saveKey(@RequestParam apiKey: String, response: HttpServletResponse): ModelAndView {
        resolver.requireKey(apiKey.trim())
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(apiKey.trim(), Duration.ofDays(365)))
        return getModelAndView().addObject("keySet", true).addObject("saved", true)
    }

    @PostMapping("/clear")
    fun clearKey(response: HttpServletResponse): ModelAndView {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO))
        return getModelAndView().addObject("keySet", false)
    }

    // Strict: sent by the site's own forms only, never on a request or navigation started by another site
    private fun cookie(value: String, maxAge: Duration) = ResponseCookie.from(API_KEY_COOKIE, value)
        .path("/").httpOnly(true).secure(true).sameSite("Strict").maxAge(maxAge).build().toString()
}
