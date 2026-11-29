package fr.marstech.mtlinkspray.config.module

import org.springframework.context.annotation.Condition
import org.springframework.context.annotation.ConditionContext
import org.springframework.context.annotation.Conditional
import org.springframework.core.type.AnnotatedTypeMetadata

/**
 * Creates the annotated bean only when [value] is enabled. For the module classes outside the
 * module's own packages (config classes, adapters in a shared package); classes under
 * `domain.<module>` and `adapter.**.<module>` are left out by [ModuleTypeExcludeFilter] instead,
 * since the domain carries no Spring annotation but `@Service` (ADR 0007).
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@Conditional(OnModuleCondition::class)
annotation class ConditionalOnModule(val value: Module)

internal class OnModuleCondition : Condition {
    override fun matches(context: ConditionContext, metadata: AnnotatedTypeMetadata): Boolean {
        val module = metadata.annotations.get(ConditionalOnModule::class.java).getEnum("value", Module::class.java)
        return module in Module.enabled(context.environment)
    }
}
