package fr.marstech.mtlinkspray.adapter.inbound.web.devtools

import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.HASH
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.ModelAndView

@Controller
@RequestMapping("/hash")
class ViewHashController : ThymeleafViewControllerInterface {

    override fun getModelAndView(): ModelAndView = getModelAndView(HASH)

    @GetMapping
    fun home(): ModelAndView = getModelAndView()

    /**
     * Browsers submit textarea line breaks as CRLF: normalised to LF, so a pasted text hashes like
     * the same file on Unix (`sha256sum`). Errors re-render the page instead of the JSON error body.
     */
    @PostMapping
    fun hash(
        @RequestParam(defaultValue = "") text: String,
        @RequestParam(required = false) expected: String?,
    ): ModelAndView {
        val normalized = text.replace("\r\n", "\n")
        // HTML drops the first LF right after <textarea>: a sacrificial one keeps a leading newline on resubmit
        val view = getModelAndView().addObject("text", "\n$normalized")
        if (normalized.length > HashRequest.MAX_TEXT_LENGTH) {
            return view.addObject("error", "Text must not exceed ${HashRequest.MAX_TEXT_LENGTH} characters")
        }
        val hashes = HashResponse.of(normalized)
        view.addObject("hashes", hashes)
        if (!expected.isNullOrBlank()) view.addObject("expected", expected).addObject("matches", hashes.matching(expected))
        return view
    }
}
