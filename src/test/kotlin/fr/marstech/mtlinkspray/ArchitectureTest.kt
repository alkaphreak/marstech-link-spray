package fr.marstech.mtlinkspray

import com.tngtech.archunit.base.DescribedPredicate.alwaysTrue
import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.core.domain.JavaClass.Predicates.equivalentTo
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage
import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.lang.ArchCondition
import com.tngtech.archunit.lang.ConditionEvents
import com.tngtech.archunit.lang.SimpleConditionEvent
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices
import fr.marstech.mtlinkspray.config.module.ConditionalOnModule
import fr.marstech.mtlinkspray.config.module.Module
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.core.task.SimpleAsyncTaskExecutor
import org.springframework.core.task.VirtualThreadTaskExecutor
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import java.io.File
import java.util.Properties
import java.util.concurrent.Executors

/** ADR 0007 rules, checked unfrozen since MLS-276 emptied the violation store. */
internal class ArchitectureTest {

    private val production: JavaClasses = ClassFileImporter()
        .withImportOption(ImportOption.DoNotIncludeTests())
        .importPackages("fr.marstech.mtlinkspray")

    private fun moduleOf(packageName: String) = Module.ofPackage(packageName)

    /** MLS-300: one carrier thread on the 1 vCPU prod instance, a pinned virtual thread can freeze every other one. */
    @Test
    fun productionCodeShouldNotUseVirtualThreads() {
        noClasses().should().callMethod(Thread::class.java, "ofVirtual")
            .orShould().callMethod(Thread::class.java, "startVirtualThread", Runnable::class.java)
            .orShould().callMethod(Executors::class.java, "newVirtualThreadPerTaskExecutor")
            .orShould().callMethod(SimpleAsyncTaskExecutor::class.java, "setVirtualThreads", Boolean::class.java)
            .orShould().dependOnClassesThat().areAssignableTo(VirtualThreadTaskExecutor::class.java)
            .check(production)
        val properties = Properties().apply { File("src/main/resources/application.properties").inputStream().use(::load) }
        assertEquals("false", properties["spring.threads.virtual.enabled"])
    }

    /** ADR 0008: a module's MongoDB adapter (`adapter.outbound.mongo.<m>`) is used by no other module. */
    @Test
    fun mongoAdaptersShouldOnlyBeUsedByTheirModule() {
        classes().should(object : ArchCondition<JavaClass>("use only their own module's MongoDB adapters") {
            override fun check(item: JavaClass, events: ConditionEvents) {
                val own = moduleOf(item.packageName) ?: return // shared config (MongoConfig type aliases) is always on
                item.directDependenciesFromSelf
                    .map { it.targetClass }
                    .filter { it.packageName.startsWith("fr.marstech.mtlinkspray.adapter.outbound.mongo.") }
                    .mapNotNull { target -> moduleOf(target.packageName)?.let { target to it } }
                    .filter { (_, owner) -> owner != own }
                    .distinctBy { it.first }
                    .forEach { (target, owner) ->
                        events.add(SimpleConditionEvent.violated(item, "${item.name} uses ${target.name}, owned by module ${owner.id}"))
                    }
            }
        }).check(production)
    }

    /**
     * ADR 0008: a bean outside its module's packages (`domain.<m>`, `adapter.**.<m>`, which
     * [fr.marstech.mtlinkspray.config.module.ModuleTypeExcludeFilter] leaves out) that uses a
     * module's domain must be switched off with it through `@ConditionalOnModule`.
     */
    @Test
    fun beansUsingAModuleOutsideItsPackagesShouldBeConditionalOnIt() {
        fun closure(module: Module): Set<Module> = setOf(module) + module.dependsOn.flatMap(::closure)
        classes().that().areMetaAnnotatedWith(Component::class.java)
            .should(object : ArchCondition<JavaClass>("be @ConditionalOnModule on every module they use") {
                override fun check(item: JavaClass, events: ConditionEvents) {
                    if (moduleOf(item.packageName) != null) return
                    val allowed = item.tryGetAnnotationOfType(ConditionalOnModule::class.java)
                        .map { closure(it.value) }.orElse(emptySet())
                    val used = item.directDependenciesFromSelf
                        .filter { it.targetClass.packageName.startsWith("fr.marstech.mtlinkspray.domain.") }
                        .mapNotNull { moduleOf(it.targetClass.packageName) }.toSet()
                    (used - allowed).forEach {
                        events.add(SimpleConditionEvent.violated(item, "${item.name} uses module ${it.id} without @ConditionalOnModule"))
                    }
                }
            })
            .check(production)
    }

    @Test
    fun domainShouldNotDependOnAdaptersOrInfrastructure() {
        noClasses().that().resideInAPackage("..domain..")
            .should().dependOnClassesThat(
                resideInAnyPackage("..adapter..", "com.mongodb..", "jakarta.servlet..", "java.net.http..", "javax.naming.."),
            )
            .check(production)
    }

    @Test
    fun domainShouldOnlyUseSpringServiceAnnotation() {
        noClasses().that().resideInAPackage("..domain..")
            .should().dependOnClassesThat(resideInAPackage("org.springframework..").and(equivalentTo(Service::class.java).negate()))
            .check(production)
    }

    @Test
    fun inboundAdaptersShouldNotDependOnOutboundAdapters() {
        noClasses().that().resideInAPackage("..adapter.inbound..")
            .should().dependOnClassesThat().resideInAPackage("..adapter.outbound..")
            .check(production)
    }

    @Test
    fun domainsShouldOnlyShareDomainShared() {
        slices().matching("..domain.(*)..")
            .should().notDependOnEachOther()
            .ignoreDependency(alwaysTrue(), resideInAPackage("..domain.shared.."))
            .check(production)
    }

    @Test
    fun domainSharedShouldOnlyHoldContractsAndValues() {
        classes().that().resideInAPackage("..domain.shared..")
            .and().areTopLevelClasses()
            .should(beContractOrValue)
            .check(production)
    }

    private val beContractOrValue = object : ArchCondition<JavaClass>("be an interface, a value type, an enum or an exception") {
        override fun check(item: JavaClass, events: ConditionEvents) {
            // Kotlin data classes generate copy(), value classes box-impl()
            val ok = item.isInterface || item.isEnum || item.isAssignableTo(Throwable::class.java) ||
                item.methods.any { it.name == "copy" || it.name == "box-impl" }
            events.add(SimpleConditionEvent(item, ok, "${item.name} is not an interface, a value type, an enum or an exception"))
        }
    }
}
