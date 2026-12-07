package fr.marstech.mtlinkspray.config.module

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.mock.env.MockEnvironment

internal class ModuleTest {

    private fun enabled(value: String?) =
        Module.enabled(MockEnvironment().apply { value?.let { setProperty(Modules.PROPERTY, it) } })

    @Test
    fun `blank or missing list enables every module`() {
        assertThat(enabled(null)).isEqualTo(Module.entries.toSet())
        assertThat(enabled(" ")).isEqualTo(Module.entries.toSet())
    }

    @Test
    fun `list enables only the named modules`() {
        assertThat(enabled("signature, apikey, paste")).containsExactlyInAnyOrder(Module.SIGNATURE, Module.APIKEY, Module.PASTE)
    }

    @Test
    fun `module without its dependency fails naming the dependency`() {
        assertThatThrownBy { enabled("paste") }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("'paste' needs module(s) 'signature'")
    }

    @Test
    fun `unknown module fails listing the known ones`() {
        assertThatThrownBy { enabled("apikey,nope") }
            .hasMessageContaining("Unknown module 'nope'")
            .hasMessageContaining("shortener")
    }

    @Test
    fun `exclude filter matches only disabled module packages under domain and adapter`() {
        val filter = ModuleTypeExcludeFilter(setOf(Module.SHORTENER))
        val factory = org.springframework.core.type.classreading.SimpleMetadataReaderFactory()
        fun excluded(type: Class<*>) = filter.match(factory.getMetadataReader(type.name), factory)
        assertThat(excluded(fr.marstech.mtlinkspray.domain.shortener.ShortenerService::class.java)).isTrue()
        assertThat(excluded(fr.marstech.mtlinkspray.domain.apikey.ApiKeyService::class.java)).isFalse()
        assertThat(excluded(fr.marstech.mtlinkspray.config.ShortenerConfig::class.java)).isFalse()
        assertThat(Module.ofPackage("fr.marstech.mtlinkspray.adapter.outbound.image.util")).isNull()
        assertThat(Module.ofPackage("fr.marstech.mtlinkspray.adapter.inbound.web.paste")).isEqualTo(Module.PASTE)
    }
}
