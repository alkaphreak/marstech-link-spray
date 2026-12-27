package fr.marstech.mtlinkspray.config

import fr.marstech.mtlinkspray.adapter.outbound.mongo.dashboard.DashboardLinkEntity
import org.springframework.boot.mongodb.autoconfigure.MongoClientSettingsBuilderCustomizer
import org.springframework.boot.persistence.autoconfigure.EntityScanner
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.mongodb.MongoManagedTypes
import org.springframework.data.mongodb.core.mapping.Document
import java.util.concurrent.TimeUnit.SECONDS

/**
 * Boot's entity scan (every `@Document`), plus the concrete types stored under a polymorphic field,
 * so their `@TypeAlias` resolves on a cold start (ADR 0007): `DashboardEntity.items` holds
 * [DashboardLinkEntity] values, which are not documents, and documents stored before the package move
 * carry the old class name in `_class`.
 */
@Configuration(proxyBeanMethods = false)
class MongoConfig {

    @Bean
    fun mongoManagedTypes(context: ApplicationContext): MongoManagedTypes =
        MongoManagedTypes.fromIterable(EntityScanner(context).scan(Document::class.java) + DashboardLinkEntity::class.java)

    /**
     * MLS-300: with MongoDB down, each request waits this long (driver default 30 s) on one of the 50 request
     * threads the liveness check shares: beyond about 3 such requests per second, that check times out too.
     * 15 s because a replica set election can take about 12 s.
     */
    @Bean
    fun mongoServerSelectionTimeout() = MongoClientSettingsBuilderCustomizer { settings ->
        settings.applyToClusterSettings { it.serverSelectionTimeout(15, SECONDS) }
    }
}
