package fr.marstech.mtlinkspray.adapter.inbound.web.nativetools
import fr.marstech.mtlinkspray.adapter.inbound.web.common.NetworkUtils
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ThymeleafViewControllerInterface
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.OCR
import fr.marstech.mtlinkspray.domain.nativetools.OcrService
import fr.marstech.mtlinkspray.domain.shared.BusyException
import fr.marstech.mtlinkspray.domain.shared.PayloadTooLargeException
import fr.marstech.mtlinkspray.domain.shared.QuotaExceededException
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpHeaders.RETRY_AFTER
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatus.BAD_REQUEST
import org.springframework.http.HttpStatus.CONTENT_TOO_LARGE
import org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR
import org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE
import org.springframework.http.HttpStatus.TOO_MANY_REQUESTS
import org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.MultipartException
import org.springframework.web.multipart.MultipartFile
import org.springframework.util.unit.DataSize
import org.springframework.web.servlet.ModelAndView

@Controller
@RequestMapping("/ocr")
class ViewOcrController(
    private val ocrService: OcrService,
    @Value("\${spring.servlet.multipart.max-file-size:25MB}") private val maxFileSize: DataSize = DataSize.ofMegabytes(25),
) : ThymeleafViewControllerInterface {

    override fun getModelAndView(): ModelAndView = getModelAndView(OCR)

    /** maxUploadBytes: ocr.js refuses a bigger file before sending it (past it, Tomcat may reset the connection). */
    @GetMapping
    fun home(): ModelAndView = getModelAndView().addObject("maxUploadBytes", maxFileSize.toBytes())

    /**
     * htmx fragment (MLS-289): the page posts the file as multipart; same service, so the same anonymous
     * per-IP quota and NativeWorkPermit as POST /api/ocr. Errors render the fragment with their status.
     */
    @PostMapping("/results", consumes = [MULTIPART_FORM_DATA_VALUE])
    fun results(
        @RequestParam(required = false) file: MultipartFile?,
        @RequestParam(defaultValue = "fra") lang: String,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): ModelAndView {
        val fragment = ModelAndView("${OCR.viewName} :: result")
        if (file == null || file.isEmpty) return fragment.error(BAD_REQUEST, "Choose a PNG or JPEG image, or a one-page PDF")
        return try {
            val ip = NetworkUtils.getIpAddress(request)
            fragment.addObject("result", file.inputStream.use { ocrService.recognize(null, ip, it, lang) })
        } catch (e: QuotaExceededException) {
            response.setHeader(RETRY_AFTER, e.retryAfterSeconds.toString())
            fragment.error(TOO_MANY_REQUESTS, e.message)
        } catch (e: BusyException) {
            fragment.error(SERVICE_UNAVAILABLE, e.message)
        } catch (e: PayloadTooLargeException) {
            fragment.error(CONTENT_TOO_LARGE, e.message)
        } catch (e: IllegalArgumentException) {
            fragment.error(BAD_REQUEST, e.message)
        }
    }

    // htmx 4 swaps every status but 204/304: errors raised outside results() (upload parsing, resolved lazily,
    // or an unexpected failure) render the fragment too, never the global handler's JSON
    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun handleUploadTooLarge(): ModelAndView =
        ModelAndView("${OCR.viewName} :: result").error(CONTENT_TOO_LARGE, "The file exceeds the maximum upload size")

    @ExceptionHandler(MultipartException::class)
    fun handleBrokenUpload(): ModelAndView =
        ModelAndView("${OCR.viewName} :: result").error(BAD_REQUEST, "The upload could not be read: send the file again")

    // Exception, not RuntimeException: the OCR engine and the upload stream also throw IOException and
    // InterruptedException, which would otherwise reach the global JSON handler
    @ExceptionHandler(Exception::class)
    fun handleUnexpected(e: Exception): ModelAndView {
        if (e is InterruptedException) Thread.currentThread().interrupt()
        log.error("OCR page request failed", e)
        return ModelAndView("${OCR.viewName} :: result").error(INTERNAL_SERVER_ERROR, "OCR failed, try again later")
    }

    private fun ModelAndView.error(status: HttpStatus, message: String?): ModelAndView =
        addObject("error", message ?: status.reasonPhrase).also { it.status = status }

    private companion object {
        val log: Logger = LoggerFactory.getLogger(ViewOcrController::class.java)
    }
}
