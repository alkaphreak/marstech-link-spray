package fr.marstech.mtlinkspray.adapter.inbound.web.devtools
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.SLEEP
import io.github.wimdeblauwe.htmx.spring.boot.mvc.HtmxResponse
import org.springframework.http.HttpStatus.BAD_REQUEST
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.ModelAndView
import org.springframework.web.util.UriComponentsBuilder

@Controller
@RequestMapping("/sleep")
class ViewSleepController : ThymeleafViewControllerInterface {

    override fun getModelAndView(): ModelAndView = getModelAndView(SLEEP)

    /** A shared link (/sleep?wakeAt=07:00 or ?sleepAt=23:00) renders with its results. */
    @GetMapping
    fun viewSleep(
        @RequestParam(required = false) wakeAt: String?,
        @RequestParam(required = false) sleepAt: String?,
    ): ModelAndView {
        val mav = getModelAndView()
        if (wakeAt == null && sleepAt == null) return mav
        return mav.addAllObjects(calculate(wakeAt, sleepAt))
            .addObject("mode", if (wakeAt == null) SLEEP_AT else WAKE_AT)
            .addObject("time", wakeAt ?: sleepAt)
    }

    /** htmx fragment (MLS-289); the address bar becomes the shareable /sleep link. */
    @GetMapping("/results")
    fun results(
        @RequestParam(required = false) sleepMode: String?,
        @RequestParam(required = false) time: String?,
        htmxResponse: HtmxResponse,
    ): ModelAndView {
        val mode = if (sleepMode == SLEEP_AT) SLEEP_AT else WAKE_AT
        val model = if (mode == SLEEP_AT) calculate(null, time) else calculate(time, null)
        val fragment = ModelAndView("${SLEEP.viewName} :: results", model)
        if ("error" in model) {
            fragment.status = BAD_REQUEST
        } else {
            htmxResponse.setReplaceUrl(
                UriComponentsBuilder.fromPath("/sleep").queryParam(mode, time).encode().build().toUriString()
            )
        }
        return fragment
    }

    private fun calculate(wakeAt: String?, sleepAt: String?): Map<String, Any> = try {
        mapOf("sleep" to sleepCycles(wakeAt, sleepAt), "title" to if (wakeAt != null) "Go to bed at" else "Wake up at")
    } catch (e: IllegalArgumentException) {
        mapOf("error" to (e.message ?: "Invalid time"))
    }

    private companion object {
        const val WAKE_AT = "wakeAt"
        const val SLEEP_AT = "sleepAt"
    }
}
