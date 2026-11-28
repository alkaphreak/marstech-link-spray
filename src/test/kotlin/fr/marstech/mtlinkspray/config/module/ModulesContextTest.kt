package fr.marstech.mtlinkspray.config.module

import fr.marstech.mtlinkspray.domain.devtools.DnsService
import fr.marstech.mtlinkspray.domain.shortener.ShortenerService
import org.assertj.core.api.Assertions.assertThat
import fr.marstech.mtlinkspray.MtLinkSprayApplication
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.ApplicationContext

/** An instance running a subset of the modules starts, without the other modules' beans. */
@SpringBootTest(properties = ["${Modules.PROPERTY}=apikey,signature,devtools"])
internal class ModulesContextTest(@Autowired private val context: ApplicationContext) {

    @Test
    fun `only the listed modules have beans`() {
        assertThat(context.getBeanNamesForType(DnsService::class.java)).isNotEmpty()
        assertThat(context.getBeanNamesForType(ShortenerService::class.java)).isEmpty()
    }

    /**
     * Each module starts with only its declared dependencies: a missing `dependsOn` edge fails
     * here with a wiring error, which [Module.enabled] exists to replace.
     */
    @ParameterizedTest
    @EnumSource(Module::class)
    fun `each module starts with only its dependencies`(module: Module) {
        fun closure(m: Module): Set<Module> = setOf(m) + m.dependsOn.flatMap(::closure)
        SpringApplicationBuilder(MtLinkSprayApplication::class.java)
            .run("--server.port=0", "--${Modules.PROPERTY}=${closure(module).joinToString(",") { it.id }}")
            .close()
    }
}
