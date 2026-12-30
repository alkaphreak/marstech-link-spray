package fr.marstech.mtlinkspray.adapter.outbound.mongo.shortener

import org.springframework.data.annotation.TypeAlias
import fr.marstech.mtlinkspray.adapter.outbound.mongo.shared.HistoryItem
import fr.marstech.mtlinkspray.adapter.outbound.mongo.shared.StandardEntity
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.time.LocalDateTime
import java.util.*

@Document(collection = "mt-link-spray-items")
@TypeAlias("fr.marstech.mtlinkspray.entity.LinkItem")
data class LinkItem(
    @Id override val id: String = UUID.randomUUID().toString(),
    override val creationDate: LocalDateTime = LocalDateTime.now(),
    override val expiresAt: LocalDateTime? = null,
    override var isEnabled: Boolean = true,
    override var description: String? = null,
    override var metadata: MutableMap<String, String> = mutableMapOf(),
    override var author: HistoryItem = HistoryItem(dateTime = creationDate),
    override var historyItems: MutableList<HistoryItem> = mutableListOf(),
    val target: LinkItemTarget,
    val clickCount: Long = 0,
    val lastClickedAt: LocalDateTime? = null,
    /** Redirects requested by robots, kept out of [clickCount] (MLS-273). */
    val botClickCount: Long = 0,
    /** The API key that created the link (MLS-295); null for older links. */
    val apiKeyId: String? = null,
    /** Set when the link was disabled with all the content of its key, see `MongoApiKeyContent` (MLS-295). */
    val disabledWithKeyAt: LocalDateTime? = null,
) : StandardEntity {
    companion object
}
