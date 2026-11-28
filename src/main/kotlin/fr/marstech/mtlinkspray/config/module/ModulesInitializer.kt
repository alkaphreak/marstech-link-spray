package fr.marstech.mtlinkspray.config.module

import org.springframework.boot.context.TypeExcludeFilter
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.core.type.classreading.MetadataReader
import org.springframework.core.type.classreading.MetadataReaderFactory

/**
 * Checks the module list before the context refreshes, so a missing dependency fails with the
 * module's name instead of a Spring wiring error, then keeps the disabled modules' packages out
 * of the component scan. Registered in `META-INF/spring.factories`.
 */
class ModulesInitializer : ApplicationContextInitializer<ConfigurableApplicationContext> {
    override fun initialize(context: ConfigurableApplicationContext) {
        val disabled = Module.entries.toSet() - Module.enabled(context.environment)
        if (disabled.isNotEmpty()) {
            context.beanFactory.registerSingleton("moduleTypeExcludeFilter", ModuleTypeExcludeFilter(disabled))
        }
    }
}

/** Leaves out the classes under `domain.<module>` and `adapter.**.<module>` of a disabled module. */
internal class ModuleTypeExcludeFilter(private val disabled: Set<Module>) : TypeExcludeFilter() {
    override fun match(metadataReader: MetadataReader, metadataReaderFactory: MetadataReaderFactory) =
        Module.ofPackage(metadataReader.classMetadata.className.substringBeforeLast('.')) in disabled

    override fun equals(other: Any?) = other is ModuleTypeExcludeFilter && other.disabled == disabled

    override fun hashCode() = disabled.hashCode()
}
