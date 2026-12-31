package fr.marstech.mtlinkspray.domain.apikey

import fr.marstech.mtlinkspray.domain.shared.ApiKeyContent
import fr.marstech.mtlinkspray.domain.shared.ApiKeyContentCount
import fr.marstech.mtlinkspray.domain.shared.ConflictException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

class ApiKeyContentServiceTest {
    private val apiKeyStore = mock<ApiKeyStore>()
    private val links = content("short links", enabled = 12)
    private val pastes = content("pastes", enabled = 3)
    private val service = ApiKeyContentService(apiKeyStore, listOf(links, pastes))
    private val since = LocalDateTime.of(2026, 12, 1, 0, 0)

    private fun content(name: String, enabled: Long) = mock<ApiKeyContent>().also {
        whenever(it.kind).thenReturn(name)
        whenever(it.count(any(), anyOrNull())).thenReturn(ApiKeyContentCount(total = 20, enabled = enabled, restorable = 2))
        whenever(it.disable(any(), anyOrNull())).thenReturn(enabled)
        whenever(it.restore(any())).thenReturn(2)
    }

    private fun givenKey(isEnabled: Boolean) {
        whenever(apiKeyStore.findById("id1"))
            .thenReturn(ApiKey(id = "id1", name = "app", keyId = "key", secretHash = "hash", namespace = "app", isEnabled = isEnabled))
    }

    @Test
    fun shouldReportEveryKindOfContent() {
        givenKey(isEnabled = true)

        val report = service.getContent("id1", since)

        assertEquals(listOf("pastes", "short links"), report.sections.map { it.kind })
        assertEquals("3 pastes, 12 short links", report.enabledSummary)
        assertEquals(15, report.enabled)
        assertEquals(4, report.restorable)
    }

    @Test
    fun shouldDisableEveryKindOfContentOfADisabledKey() {
        givenKey(isEnabled = false)

        assertEquals(15, service.disable("id1", since))
        verify(links).disable("id1", since)
        verify(pastes).disable("id1", since)
        assertEquals(4, service.restore("id1"))
    }

    @Test
    fun shouldRefuseToDisableTheContentOfAnEnabledKey() {
        givenKey(isEnabled = true)

        assertThrows<ConflictException> { service.disable("id1", null) }
        verify(links, never()).disable(any(), anyOrNull())
    }

    @Test
    fun shouldFailForAnUnknownKey() {
        assertThrows<NoSuchElementException> { service.getContent("nope", null) }
        assertThrows<NoSuchElementException> { service.disable("nope", null) }
        assertThrows<NoSuchElementException> { service.restore("nope") }
        verify(links, never()).restore(any())
    }

    @Test
    fun shouldAcceptThatNoModuleRecordsItsKey() {
        givenKey(isEnabled = false)

        val service = ApiKeyContentService(apiKeyStore, null)

        assertEquals(emptyList<ApiKeyContentSection>(), service.getContent("id1", null).sections)
        assertEquals(0, service.disable("id1", null))
    }
}
