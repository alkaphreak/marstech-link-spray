package fr.marstech.mtlinkspray.adapter.inbound.web.devtools
import fr.marstech.mtlinkspray.domain.shared.BusyException
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.DNS
import fr.marstech.mtlinkspray.domain.devtools.DnsService
import jakarta.validation.Validator
import org.springframework.http.HttpStatus.BAD_REQUEST
import org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.ModelAndView

@Controller
@RequestMapping("/dns")
class ViewDnsController(
    private val dnsService: DnsService,
    private val validator: Validator,
) : ThymeleafViewControllerInterface {

    override fun getModelAndView(): ModelAndView = getModelAndView(DNS)

    @GetMapping
    fun home(): ModelAndView = getModelAndView()

    /** htmx fragment (MLS-289): an IP is looked up in reverse, whatever the button; same validation as /api/dns. */
    @GetMapping("/results")
    fun results(
        @RequestParam(required = false) name: String?,
        @RequestParam(required = false) type: String?,
        @RequestParam(required = false) mode: String?,
    ): ModelAndView {
        val query = name.orEmpty().trim()
        val recordType = type ?: "A"
        val reverse = isIp(query)
        val fragment = ModelAndView("${DNS.viewName} :: results")
        val violations = if (reverse) validator.validate(DnsReverseRequest(query))
        else validator.validate(DnsLookupRequest(query, recordType))
        violations.firstOrNull()?.let {
            return fragment.addObject("error", it.message).apply { status = BAD_REQUEST }
        }
        // An input the pattern lets through but the service cannot parse (e.g. ":") is a 400 fragment, not JSON
        return try {
            when {
                reverse -> fragment.addObject("results", listOf(dnsService.reverse(query)))
                mode == "propagation" -> dnsService.propagation(query, recordType).let {
                    fragment.addObject("results", it.results).addObject("note", propagationNote(it.complete, it.consistent))
                }
                else -> fragment.addObject("results", listOf(dnsService.lookup(query, recordType)))
            }
        } catch (e: IllegalArgumentException) {
            fragment.addObject("error", e.message ?: "Invalid name or IP").apply { status = BAD_REQUEST }
        } catch (e: BusyException) {
            fragment.addObject("error", e.message).apply { status = SERVICE_UNAVAILABLE }
        }
    }

    private fun isIp(query: String) = query.matches(DIGITS_AND_DOTS) || ':' in query

    private fun propagationNote(complete: Boolean, consistent: Boolean) = when {
        !complete -> "Some resolvers did not answer: the check is incomplete."
        consistent -> "All resolvers agree."
        else -> "Resolvers disagree: the change may still be propagating."
    }

    private companion object {
        val DIGITS_AND_DOTS = Regex("[0-9.]+")
    }
}
