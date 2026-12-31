package fr.marstech.mtlinkspray.domain.paste
import fr.marstech.mtlinkspray.adapter.outbound.security.BCryptPasswordHasher
import fr.marstech.mtlinkspray.domain.shared.ClientContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

class PasteServiceTest {

    private val pasteStore = mock<PasteStore>()
    private val passwordHasher = BCryptPasswordHasher()
    private val pasteService = PasteService(pasteStore, passwordHasher)

    @Test
    fun createPaste() {
        val draft = PasteDraft(
            title = "Test",
            content = "Hello",
            language = PastebinTextLanguageEnum.TEXT.name,
            password = "secret",
            expiration = ExpirationEnum.ONE_HOUR.expiration,
            isPrivate = false,
        )
        val captor = argumentCaptor<Paste>()
        whenever(pasteStore.create(captor.capture())).thenAnswer { (it.arguments[0] as Paste).copy(id = "id123") }

        val id = pasteService.createPaste(draft, ClientContext(ipAddress = "203.0.113.7", apiKeyId = "key1"))

        assertEquals("id123", id)
        val saved = captor.firstValue
        assertEquals("Hello", saved.content)
        assertEquals("203.0.113.7", saved.authorIpAddress)
        assertEquals("key1", saved.apiKeyId)
        assertTrue(saved.isPasswordProtected)
        assertTrue(passwordHasher.matches("secret", saved.passwordHash!!))
    }

    @Test
    fun createPasteWithBadExpirationLeadShouldLeadToError() {
        val draft = PasteDraft(
            title = "Test",
            content = "Hello",
            language = PastebinTextLanguageEnum.TEXT.name,
            password = "secret",
            expiration = "10m", // invalid expiration
            isPrivate = false,
        )

        assertThrows<IllegalArgumentException> {
            pasteService.createPaste(draft, ClientContext(ipAddress = null))
        }
    }

    @Test
    fun getPasteShouldAnswerADisabledPasteAsAnUnknownOne() {
        whenever(pasteStore.findById("off")).thenReturn(Paste(id = "off", content = "Hello", isEnabled = false))

        assertThrows<NoSuchElementException> { pasteService.getPaste("off", null) }
        assertThrows<NoSuchElementException> { pasteService.isPasswordProtected("off") }
    }

    @Test
    fun getPasteShouldAnswerAnExpiredPasteAsAnUnknownOne() {
        val expired = Paste(
            id = "old",
            content = "Hello",
            passwordHash = passwordHasher.hash("secret"),
            isPasswordProtected = true,
            expiresAt = LocalDateTime.now().minusMinutes(1),
        )
        whenever(pasteStore.findById("old")).thenReturn(expired)

        assertThrows<NoSuchElementException> { pasteService.getPaste("old", "secret") }
        assertThrows<NoSuchElementException> { pasteService.getPaste("old", "wrong") }
        assertThrows<NoSuchElementException> { pasteService.isPasswordProtected("old") }
    }

    @Test
    fun getPasteShouldReturnAPasteThatHasNotExpired() {
        val expiring = Paste(id = "new", content = "Hello", expiresAt = LocalDateTime.now().plusDays(1))
        val withoutExpiration = Paste(id = "older", content = "Hello", expiresAt = null)
        whenever(pasteStore.findById("new")).thenReturn(expiring)
        whenever(pasteStore.findById("older")).thenReturn(withoutExpiration)

        assertEquals(expiring, pasteService.getPaste("new", null))
        assertEquals(withoutExpiration, pasteService.getPaste("older", null))
    }

    @Test
    fun aPasteShouldExpireAtItsExpirationDate() {
        val expiresAt = LocalDateTime.of(2026, 12, 31, 12, 0)
        val paste = Paste(content = "Hello", expiresAt = expiresAt)

        assertTrue(paste.isReadableAt(expiresAt.minusNanos(1)))
        assertFalse(paste.isReadableAt(expiresAt))
    }

    @Test
    fun getPaste_withCorrectPassword_returnsPaste() {
        val paste = Paste(
            id = "id123",
            title = "Test",
            content = "Hello",
            language = PastebinTextLanguageEnum.TEXT,
            passwordHash = pasteService.hashPassword("secret"),
            isPasswordProtected = true,
        )
        whenever(pasteStore.findById("id123")).thenReturn(paste)

        val result = pasteService.getPaste("id123", "secret")
        assertEquals(paste, result)
    }

    @Test
    fun getPaste_withWrongPassword_throwsException() {
        val paste = Paste(
            id = "id123",
            title = "Test",
            content = "Hello",
            language = PastebinTextLanguageEnum.TEXT,
            passwordHash = pasteService.hashPassword("secret"),
            isPasswordProtected = true,
        )
        whenever(pasteStore.findById("id123")).thenReturn(paste)

        assertThrows<IllegalAccessException> {
            pasteService.getPaste("id123", "wrong")
        }
    }

    @Test
    fun getPaste_notFound_throwsException() {
        whenever(pasteStore.findById("id123")).thenReturn(null)
        assertThrows<NoSuchElementException> {
            pasteService.getPaste("id123", null)
        }
    }

    @Test
    fun deletePaste() {
        pasteService.deletePaste("id123")
        verify(pasteStore).deleteById("id123")
    }
}
