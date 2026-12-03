package fr.marstech.mtlinkspray.adapter.inbound.web.devtools
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.RANDOM
import fr.marstech.mtlinkspray.domain.devtools.RandomNumberService
import io.github.wimdeblauwe.htmx.spring.boot.mvc.HtmxResponse
import org.springframework.http.HttpStatus.BAD_REQUEST
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.ModelAndView

@Controller
@RequestMapping("/random")
class RandomViewController(
    private val randomNumberService: RandomNumberService
) : ThymeleafViewControllerInterface {

    override fun getModelAndView(): ModelAndView = getModelAndView(RANDOM)

    @GetMapping
    fun viewRandom(): ModelAndView = getModelAndView()
        .addObject("defaultMin", DEFAULT_MIN)
        .addObject("defaultMax", DEFAULT_MAX)
        .addObject(
            "randomNumber",
            randomNumberService.generate(DEFAULT_MIN, DEFAULT_MAX).value
        )

    /**
     * htmx fragment (MLS-289), same rules as GET /api/random: a refused range only replaces the alert,
     * so the last value stays in place.
     */
    @GetMapping("/results")
    fun results(
        @RequestParam(required = false) min: String?,
        @RequestParam(required = false) max: String?,
        htmxResponse: HtmxResponse,
    ): ModelAndView = try {
        ModelAndView("${RANDOM.viewName} :: output")
            .addObject("randomNumber", randomNumberService.generate(min, max).value)
            .addObject("message", "Random value generated")
    } catch (e: IllegalArgumentException) {
        htmxResponse.setRetarget("#randomAlert")
        ModelAndView("${RANDOM.viewName} :: error").addObject("error", e.message).apply { status = BAD_REQUEST }
    }

    companion object {
        const val DEFAULT_MIN = "0"
        const val DEFAULT_MAX = "100"
    }
}
