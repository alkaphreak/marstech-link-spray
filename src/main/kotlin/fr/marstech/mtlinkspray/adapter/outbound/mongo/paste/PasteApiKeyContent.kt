package fr.marstech.mtlinkspray.adapter.outbound.mongo.paste

import fr.marstech.mtlinkspray.adapter.outbound.mongo.shared.MongoApiKeyContent
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.stereotype.Component

/** The pastes an API key created (MLS-295). */
@Component
class PasteApiKeyContent(mongoTemplate: MongoTemplate) :
    MongoApiKeyContent(mongoTemplate, collection = "pastes", kind = "pastes", labelPath = "title")
