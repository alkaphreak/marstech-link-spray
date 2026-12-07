package fr.marstech.mtlinkspray.adapter.inbound.web.shortener
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.NetworkUtils.clientContext
import fr.marstech.mtlinkspray.domain.signature.ResourceType
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.SPRAY
import fr.marstech.mtlinkspray.domain.shortener.SprayService
import fr.marstech.mtlinkspray.domain.signature.WriteSignatureService
import fr.marstech.mtlinkspray.domain.shortener.SprayService.Companion.getLinkList
import fr.marstech.mtlinkspray.domain.shortener.SprayService.Companion.getLinkListText
import fr.marstech.mtlinkspray.adapter.inbound.web.common.NetworkUtils
import fr.marstech.mtlinkspray.adapter.inbound.web.common.NetworkUtils.getHeadersAsMap
import java.net.URI
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.ModelAndView

@Controller
@RequestMapping("/spray")
class ViewSprayController(
    private val sprayService: SprayService,
    private val writeSignatureService: WriteSignatureService,
) : ThymeleafViewControllerInterface {

    @GetMapping
    fun getSprayPage(httpServletRequest: HttpServletRequest): ModelAndView =
        getModelAndView().addObject("headers", getHeadersAsMap(httpServletRequest))

    /** A spray is always shortened, so it needs an API key like any link (MLS-293): `/spray/open` lists sol4 short links only. */
    @PostMapping
    fun getLink(
        @RequestParam inputLinkList: String,
        @RequestParam(required = false) fp: String?,
        httpServletRequest: HttpServletRequest
    ): ModelAndView = getShortenedSpray(inputLinkList, fp, httpServletRequest)

    @PostMapping("/shorten")
    fun getShortenedSpray(
        @RequestParam inputLinkList: String,
        @RequestParam(required = false) fp: String?,
        httpServletRequest: HttpServletRequest
    ): ModelAndView {
        val linkList = getLinkList(inputLinkList)
        val client = clientContext(httpServletRequest)
        val shortenedSprayUrl = sprayService.shortenAndSpray(linkList, client, RequestLinkUrls(httpServletRequest)) { child ->
            writeSignatureService.record(ResourceType.SHORT_LINK, child, fp, client)
        }
        writeSignatureService.record(ResourceType.SPRAY, shortenedSprayUrl, fp, client)
        return getModelAndView()
            .addObject("linkList", linkList)
            .addObject("linkListText", getLinkListText(linkList))
            .addObject("linkSpray", shortenedSprayUrl)
            .addObject("linkSprayShortened", true)
    }

    /**
     * The spray page (MLS-293): lists only this host's short links, which only an API key creates, so nobody can make
     * sol4 show an arbitrary URL; kept out of search engines, and opened by the visitor's click, never on load.
     */
    @GetMapping("/open")
    fun getSpray(
        @RequestParam(name = "spray") sprayStringList: List<String>,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): ModelAndView {
        response.setHeader("X-Robots-Tag", "noindex, nofollow")
        val host = NetworkUtils.getHost(request)
        val links = sprayStringList.filter { isShortLinkOf(host, it) }
        return getModelAndView()
            .addObject("linkListText", getLinkListText(links))
            .addObject("spray", links)
            .addObject("sprayIgnored", sprayStringList.size - links.size)
    }

    override fun getModelAndView(): ModelAndView = getModelAndView(SPRAY)

    companion object {
        private val SHORT_ID = Regex("/[^/]+") // one path segment: ids may carry a configured prefix or charset

        /** True for `http(s)://<host>/<short id>` only: the links a spray made by [SprayService] holds. */
        @JvmStatic
        fun isShortLinkOf(host: String, link: String): Boolean = runCatching {
            val uri = URI(link)
            uri.scheme?.lowercase() in setOf("http", "https") && uri.host.equals(host, ignoreCase = true) && uri.rawUserInfo == null &&
                uri.rawPath.matches(SHORT_ID) && uri.rawQuery == null && uri.rawFragment == null
        }.getOrDefault(false)
    }
}
