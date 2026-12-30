package fr.marstech.mtlinkspray.adapter.outbound.mongo.shared

import fr.marstech.mtlinkspray.domain.shared.ApiKeyContent
import fr.marstech.mtlinkspray.domain.shared.ApiKeyContentCount
import fr.marstech.mtlinkspray.domain.shared.ApiKeyContentItem
import org.bson.Document
import org.springframework.data.domain.Sort
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * [ApiKeyContent] over one collection of [StandardEntity] documents holding `apiKeyId` and
 * `disabledWithKeyAt`. No index on `apiKeyId`: only an admin page reads it, a scan is enough.
 *
 * @param labelPath path of the text that tells an item apart, e.g. `target.targetUrl`
 */
abstract class MongoApiKeyContent(
    private val mongoTemplate: MongoTemplate,
    private val collection: String,
    final override val kind: String,
    private val labelPath: String,
) : ApiKeyContent {

    // Only the listed fields are read: a paste's content can weigh 500 KB
    override fun findLatest(apiKeyId: String, since: LocalDateTime?, limit: Int): List<ApiKeyContentItem> {
        val query = Query(createdWith(apiKeyId, since)).with(Sort.by(Sort.Direction.DESC, CREATION_DATE)).limit(limit)
        query.fields().include(CREATION_DATE, IS_ENABLED, labelPath)
        return mongoTemplate.find(query, Document::class.java, collection).map {
            ApiKeyContentItem(
                id = it["_id"].toString(),
                label = it.getEmbedded(labelPath.split('.'), String::class.java),
                creationDate = LocalDateTime.ofInstant(it.getDate(CREATION_DATE).toInstant(), ZoneId.systemDefault()),
                isEnabled = it.getBoolean(IS_ENABLED, true),
            )
        }
    }

    override fun count(apiKeyId: String, since: LocalDateTime?) = ApiKeyContentCount(
        total = count(createdWith(apiKeyId, since)),
        enabled = count(enabledCreatedWith(apiKeyId, since)),
        restorable = count(disabledWith(apiKeyId)),
    )

    override fun disable(apiKeyId: String, since: LocalDateTime?): Long =
        update(enabledCreatedWith(apiKeyId, since), Update().set(IS_ENABLED, false).set(DISABLED_WITH_KEY_AT, LocalDateTime.now()))

    override fun restore(apiKeyId: String): Long =
        update(disabledWith(apiKeyId), Update().set(IS_ENABLED, true).unset(DISABLED_WITH_KEY_AT))

    private fun createdWith(apiKeyId: String, since: LocalDateTime?): Criteria =
        Criteria.where(API_KEY_ID).`is`(apiKeyId).apply { since?.let { and(CREATION_DATE).gte(it) } }

    private fun enabledCreatedWith(apiKeyId: String, since: LocalDateTime?) = createdWith(apiKeyId, since).and(IS_ENABLED).ne(false)

    private fun disabledWith(apiKeyId: String) = createdWith(apiKeyId, null).and(DISABLED_WITH_KEY_AT).ne(null)

    private fun count(criteria: Criteria) = mongoTemplate.count(Query(criteria), collection)

    private fun update(criteria: Criteria, update: Update) =
        mongoTemplate.updateMulti(Query(criteria), update, collection).modifiedCount

    private companion object {
        const val API_KEY_ID = "apiKeyId"
        const val CREATION_DATE = "creationDate"
        const val IS_ENABLED = "isEnabled"
        const val DISABLED_WITH_KEY_AT = "disabledWithKeyAt"
    }
}
