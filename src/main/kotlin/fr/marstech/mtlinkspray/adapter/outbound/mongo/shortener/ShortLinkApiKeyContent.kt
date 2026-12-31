package fr.marstech.mtlinkspray.adapter.outbound.mongo.shortener

import fr.marstech.mtlinkspray.adapter.outbound.mongo.shared.MongoApiKeyContent
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.stereotype.Component

/** The short links an API key created (MLS-295). */
@Component
class ShortLinkApiKeyContent(mongoTemplate: MongoTemplate) :
    MongoApiKeyContent(mongoTemplate, collection = "mt-link-spray-items", kind = "short links", labelPath = "target.targetUrl")
