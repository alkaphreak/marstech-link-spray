package fr.marstech.mtlinkspray.adapter.inbound.web.dashboard
import fr.marstech.mtlinkspray.adapter.inbound.web.apikey.apiKey
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.DASHBOARD
import fr.marstech.mtlinkspray.domain.dashboard.DashboardService
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.constraints.NotBlank
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.*
import org.springframework.web.servlet.ModelAndView

@Controller
@RequestMapping("/dashboard")
class DashboardViewController(val dashboardService: DashboardService) : ThymeleafViewControllerInterface {

    @GetMapping
    fun getView(httpServletRequest: HttpServletRequest): ModelAndView = getModelAndView(httpServletRequest)

    @PostMapping
    fun postView(
        @RequestParam(name = "input-dashboard-name") @NotBlank inputDashboardName: String,
        httpServletRequest: HttpServletRequest,
    ): String =
        // The key that passed the gate, header or cookie, owns the dashboard (MLS-295)
        getRedirectUrl("/dashboard/${dashboardService.createDashboard(inputDashboardName, httpServletRequest.apiKey()).id}")

    @GetMapping("/{id}")
    fun getDashboardById(
        @PathVariable @NotBlank id: String, httpServletRequest: HttpServletRequest
    ): ModelAndView = getModelAndView(httpServletRequest).addObject("dashboard", DashboardDto.from(dashboardService.getDashboard(id)))

    override fun getModelAndView(): ModelAndView = getModelAndView(DASHBOARD)

    fun getModelAndView(httpServletRequest: HttpServletRequest): ModelAndView =
        getModelAndView(DASHBOARD, httpServletRequest)
}
