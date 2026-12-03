package fr.marstech.mtlinkspray.adapter.inbound.web.nativetools
import fr.marstech.mtlinkspray.MtLinkSprayApplication
import fr.marstech.mtlinkspray.adapter.inbound.web.common.GlobalRestExceptionHandler
import fr.marstech.mtlinkspray.adapter.inbound.web.common.RootApiController
import fr.marstech.mtlinkspray.config.SecurityConfig
import fr.marstech.mtlinkspray.domain.nativetools.OcrResult
import fr.marstech.mtlinkspray.domain.nativetools.OcrService
import fr.marstech.mtlinkspray.domain.shared.BusyException
import fr.marstech.mtlinkspray.domain.shared.PayloadTooLargeException
import fr.marstech.mtlinkspray.domain.shared.QuotaExceededException
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.MultipartException
import java.io.IOException

// MLS-289: the htmx fragment route of the OCR page
// RootApiController: the full page layout reads @rootApiController.version
@WebMvcTest(controllers = [ViewOcrController::class, RootApiController::class])
@ContextConfiguration(classes = [MtLinkSprayApplication::class])
@Import(GlobalRestExceptionHandler::class, SecurityConfig::class)
class OcrViewFragmentMvcTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @MockitoBean
    lateinit var ocrService: OcrService

    private val png = MockMultipartFile("file", "scan.png", "image/png", byteArrayOf(1, 2, 3))

    private fun givenOcrFails(error: RuntimeException) {
        whenever(ocrService.recognize(anyOrNull(), anyOrNull(), any(), eq("fra"))).thenThrow(error)
    }

    @Test
    fun shouldRenderRecognizedTextFragment() {
        // Given
        whenever(ocrService.recognize(anyOrNull(), anyOrNull(), any(), eq("eng"))).thenReturn(OcrResult("Hello OCR", "eng", 420))

        // When / Then
        mockMvc.perform(multipart("/ocr/results").file(png).param("lang", "eng"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("Hello OCR")))
            .andExpect(content().string(containsString("Done in 420 ms.")))
            .andExpect(content().string(not(containsString("<html"))))
    }

    @Test
    fun shouldSayWhenNoTextIsFound() {
        // Given
        whenever(ocrService.recognize(anyOrNull(), anyOrNull(), any(), eq("fra"))).thenReturn(OcrResult("", "fra", 10))

        // When / Then
        mockMvc.perform(multipart("/ocr/results").file(png))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("No text found in this image.")))
    }

    @Test
    fun shouldRejectMissingFileWith400() {
        mockMvc.perform(multipart("/ocr/results").param("lang", "fra"))
            .andExpect(status().isBadRequest)
            .andExpect(content().string(containsString("Choose a PNG or JPEG image, or a one-page PDF")))
        verify(ocrService, never()).recognize(anyOrNull(), anyOrNull(), any(), any())
    }

    @Test
    fun shouldRenderQuotaErrorWith429AndRetryAfter() {
        // Given
        givenOcrFails(QuotaExceededException("Hourly OCR quota reached", 120))

        // When / Then
        mockMvc.perform(multipart("/ocr/results").file(png))
            .andExpect(status().isTooManyRequests)
            .andExpect(header().string("Retry-After", "120"))
            .andExpect(content().string(containsString("Hourly OCR quota reached")))
    }

    @Test
    fun shouldRenderBusyErrorWith503() {
        // Given
        givenOcrFails(BusyException("Another OCR or image job is running, retry in a few seconds"))

        // When / Then
        mockMvc.perform(multipart("/ocr/results").file(png))
            .andExpect(status().isServiceUnavailable)
            .andExpect(content().string(containsString("Another OCR or image job is running")))
    }

    @Test
    fun shouldRenderTooLargeErrorWith413() {
        // Given
        givenOcrFails(PayloadTooLargeException("Image has 99 pixels, OCR accepts 8: downscale it"))

        // When / Then
        mockMvc.perform(multipart("/ocr/results").file(png))
            .andExpect(status().isContentTooLarge)
            .andExpect(content().string(containsString("downscale it")))
    }

    // Errors outside the try block are fragments too, never the global handler's JSON (htmx swaps them)
    @Test
    fun shouldRenderOversizedUploadAsFragmentWith413() {
        // Given
        givenOcrFails(MaxUploadSizeExceededException(25L * 1024 * 1024))

        // When / Then
        mockMvc.perform(multipart("/ocr/results").file(png))
            .andExpect(status().isContentTooLarge)
            .andExpect(content().string(containsString("The file exceeds the maximum upload size")))
            .andExpect(content().string(not(containsString("\"status\""))))
    }

    @Test
    fun shouldRenderBrokenUploadAsFragmentWith400() {
        // Given
        givenOcrFails(MultipartException("Stream ended unexpectedly"))

        // When / Then
        mockMvc.perform(multipart("/ocr/results").file(png))
            .andExpect(status().isBadRequest)
            .andExpect(content().string(containsString("The upload could not be read")))
            .andExpect(content().string(not(containsString("\"status\""))))
    }

    @Test
    fun shouldRenderUnexpectedFailureAsFragmentWith500() {
        // Given
        givenOcrFails(IllegalStateException("boom"))

        // When / Then
        mockMvc.perform(multipart("/ocr/results").file(png))
            .andExpect(status().isInternalServerError)
            .andExpect(content().string(containsString("OCR failed, try again later")))
            .andExpect(content().string(not(containsString("boom"))))
    }

    @Test
    fun shouldRenderCheckedExceptionAsFragmentWith500() {
        // Given: the OCR engine's temp files throw a checked IOException (thenThrow refuses it on a Kotlin method)
        whenever(ocrService.recognize(anyOrNull(), anyOrNull(), any(), eq("fra"))).thenAnswer { throw IOException("disk full") }

        // When / Then
        mockMvc.perform(multipart("/ocr/results").file(png))
            .andExpect(status().isInternalServerError)
            .andExpect(content().string(containsString("OCR failed, try again later")))
            .andExpect(content().string(not(containsString("\"status\""))))
    }

    @Test
    fun shouldRenderUnreadableFileErrorWith400() {
        // Given
        givenOcrFails(IllegalArgumentException("Body is not a readable PDF"))

        // When / Then
        mockMvc.perform(multipart("/ocr/results").file(png))
            .andExpect(status().isBadRequest)
            .andExpect(content().string(containsString("Body is not a readable PDF")))
    }
}
