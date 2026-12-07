package fr.marstech.mtlinkspray.config.module

import org.springframework.core.env.Environment

/**
 * The modules an instance can enable (ADR 0008), one per `domain` package. [dependsOn] is the
 * declared dependency graph: a module whose beans inject another module's port names it here.
 */
enum class Module(vararg deps: Module) {
    APIKEY,
    SIGNATURE,
    ABUSE,
    DEVTOOLS,
    CHECKLIST(APIKEY),
    CRON(APIKEY),
    DASHBOARD(APIKEY),
    DOCUMENT(APIKEY),
    IMAGE(APIKEY),
    NATIVETOOLS(APIKEY),
    // Creating a link or a paste needs an API key (MLS-292)
    PASTE(SIGNATURE, APIKEY),
    SHORTENER(SIGNATURE, APIKEY),
    ;

    val dependsOn: Set<Module> = deps.toSet()

    /** The package segment holding the module's classes, also its name in [Modules.PROPERTY]. */
    val id: String = name.lowercase()

    companion object {
        /** The module owning a package: `domain.<module>` or `adapter.**.<module>`, else none. */
        fun ofPackage(packageName: String): Module? {
            val segments = packageName.removePrefix("fr.marstech.mtlinkspray.").split('.')
            val id = when (segments.first()) {
                "domain" -> segments.getOrNull(1)
                "adapter" -> segments.last()
                else -> null
            }
            return entries.find { it.id == id }
        }

        /**
         * The modules [Modules.PROPERTY] enables: every module when blank. Fails on an unknown
         * name, or on an enabled module whose dependency is not enabled, naming that module.
         */
        fun enabled(environment: Environment): Set<Module> {
            val names = environment.getProperty(Modules.PROPERTY).orEmpty()
                .split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (names.isEmpty()) return entries.toSet()
            val enabled = names.map { name ->
                entries.find { it.id == name }
                    ?: throw IllegalStateException(
                        "Unknown module '$name' in ${Modules.PROPERTY}, known modules: ${entries.joinToString(",") { it.id }}",
                    )
            }.toSet()
            for (module in enabled) {
                val missing = module.dependsOn - enabled
                if (missing.isNotEmpty()) {
                    throw IllegalStateException(
                        "Module '${module.id}' needs module(s) ${missing.joinToString(",") { "'${it.id}'" }}: add them to ${Modules.PROPERTY}",
                    )
                }
            }
            return enabled
        }
    }
}

object Modules {
    const val PROPERTY = "mt.link-spray.modules"
}
