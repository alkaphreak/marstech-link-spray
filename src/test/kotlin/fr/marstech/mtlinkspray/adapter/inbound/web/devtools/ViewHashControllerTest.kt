package fr.marstech.mtlinkspray.adapter.inbound.web.devtools

import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ViewHashControllerTest {

    private val controller = ViewHashController()

    @Test
    fun shouldRenderEmptyForm() {
        val result = controller.home()
        assertEquals(ViewNameEnum.HASH.viewName, result.viewName)
        assertFalse(result.model.containsKey("hashes"))
    }

    @Test
    fun shouldRenderDigestsWithoutComparison() {
        val result = controller.hash("abc", " ")
        assertEquals(HashResponse.of("abc"), result.model["hashes"])
        assertFalse(result.model.containsKey("matches"))
    }

    @Test
    fun shouldRenderComparison() {
        val result = controller.hash("abc", HashApiControllerTest.ABC_MD5)
        assertEquals(listOf("MD5"), result.model["matches"])
    }

    @Test
    fun shouldHashTextareaCrlfAsLf() {
        val result = controller.hash("a\r\nb", null)
        assertEquals(HashResponse.of("a\nb"), result.model["hashes"])
    }

    @Test
    fun shouldKeepLeadingNewlineThroughTextareaRendering() {
        val result = controller.hash("\nabc", null)
        assertEquals("\n\nabc", result.model["text"])
        assertEquals(HashResponse.of("\nabc"), result.model["hashes"])
    }

    @Test
    fun shouldShowErrorWhenTextTooLong() {
        val result = controller.hash("a".repeat(HashRequest.MAX_TEXT_LENGTH + 1), null)
        assertTrue(result.model.containsKey("error"))
        assertFalse(result.model.containsKey("hashes"))
    }
}
