package fr.marstech.mtlinkspray.adapter.outbound.mongo.apikey

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

internal class MongoApiKeyStoreTest {
    private val repository = mock<ApiKeyRepository>()
    private val store = MongoApiKeyStore(repository)

    @Test
    fun updateEnabledShouldSucceedWhenTheFlagChanged() {
        // Given
        whenever(repository.findAndSetIsEnabledById("id1", false)).thenReturn(1)

        // When / Then
        assertTrue(store.updateEnabled("id1", false))
        verify(repository, never()).existsById("id1")
    }

    @Test
    fun updateEnabledToTheCurrentStateShouldSucceed() {
        // Given a key already disabled: the update modifies nothing but the key exists (stale form, double submit)
        whenever(repository.findAndSetIsEnabledById("id1", false)).thenReturn(0)
        whenever(repository.existsById("id1")).thenReturn(true)

        // When / Then
        assertTrue(store.updateEnabled("id1", false))
    }

    @Test
    fun updateEnabledOfUnknownKeyShouldFail() {
        // Given
        whenever(repository.findAndSetIsEnabledById("nope", false)).thenReturn(0)
        whenever(repository.existsById("nope")).thenReturn(false)

        // When / Then
        assertFalse(store.updateEnabled("nope", false))
    }
}
