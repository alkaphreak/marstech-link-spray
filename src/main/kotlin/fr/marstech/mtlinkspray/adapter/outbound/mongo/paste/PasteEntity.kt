package fr.marstech.mtlinkspray.adapter.outbound.mongo.paste

import org.springframework.data.annotation.TypeAlias
import fr.marstech.mtlinkspray.adapter.outbound.mongo.shared.HistoryItem
import fr.marstech.mtlinkspray.adapter.outbound.mongo.shared.StandardEntity
import fr.marstech.mtlinkspray.domain.paste.Paste
import fr.marstech.mtlinkspray.domain.paste.PastebinTextLanguageEnum
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.time.LocalDateTime
import java.util.*

@Document(collection = "pastes")
@TypeAlias("fr.marstech.mtlinkspray.entity.PasteEntity")
data class PasteEntity(
    @Id override val id: String = UUID.randomUUID().toString(),
    override val creationDate: LocalDateTime = LocalDateTime.now(),
    override val expiresAt: LocalDateTime? = null,
    override var isEnabled: Boolean = true,
    override var description: String? = null,
    override var metadata: MutableMap<String, String> = mutableMapOf(),
    override var author: HistoryItem = HistoryItem(dateTime = creationDate),
    override var historyItems: MutableList<HistoryItem> = mutableListOf(),

    val title: String? = null,
    val content: String,
    val language: PastebinTextLanguageEnum = PastebinTextLanguageEnum.TEXT,
    val passwordHash: String? = null,
    val isPrivate: Boolean = false,
    val isPasswordProtected: Boolean = false,
    val viewHistory: MutableList<HistoryItem> = mutableListOf(),
    /** The API key that created the paste (MLS-295); null for older pastes. */
    val apiKeyId: String? = null,
    /** Set when the paste was disabled with all the content of its key, see `MongoApiKeyContent` (MLS-295). */
    val disabledWithKeyAt: LocalDateTime? = null,
) : StandardEntity {
    fun toDomain() = Paste(
        id = id,
        title = title,
        content = content,
        language = language,
        passwordHash = passwordHash,
        isPrivate = isPrivate,
        isPasswordProtected = isPasswordProtected,
        creationDate = creationDate,
        expiresAt = expiresAt,
        authorIpAddress = author.ipAddress,
        apiKeyId = apiKeyId,
        isEnabled = isEnabled,
    )

    companion object {
        /** A new paste: the domain creates and deletes pastes, never updates one. */
        fun of(paste: Paste) = with(paste) {
            PasteEntity(
                id = id,
                creationDate = creationDate,
                expiresAt = expiresAt,
                author = HistoryItem(ipAddress = authorIpAddress, action = "CREATE_PASTE"),
                title = title,
                content = content,
                language = language,
                passwordHash = passwordHash,
                isPrivate = isPrivate,
                isPasswordProtected = isPasswordProtected,
                apiKeyId = apiKeyId,
                isEnabled = isEnabled,
            )
        }
    }
}
