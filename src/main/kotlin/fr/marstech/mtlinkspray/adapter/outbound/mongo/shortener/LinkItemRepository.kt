package fr.marstech.mtlinkspray.adapter.outbound.mongo.shortener
import org.springframework.data.mongodb.repository.MongoRepository
import org.springframework.data.mongodb.repository.Query
import org.springframework.data.mongodb.repository.Update
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface LinkItemRepository : MongoRepository<LinkItem, String> {

    @Query(value = "{}", fields = "{ '_id' : 1 }")
    fun findAllIds(): List<String>

    // Atomic $inc: a read-modify-write save() would lose concurrent clicks (MLS-261). Returns the modified count ($inc always modifies).
    @Update("{ '\$inc': { 'clickCount': 1 }, '\$set': { 'lastClickedAt': ?1 } }")
    fun findAndIncrementClickCountById(id: String, clickedAt: LocalDateTime): Long

    // Robots only bump their own counter, never the last-click date shown to the link's author (MLS-273)
    @Update("{ '\$inc': { 'botClickCount': 1 } }")
    fun findAndIncrementBotClickCountById(id: String): Long

    // Atomic $set of the flag alone: author, history and counters stay as stored (MLS-17). Returns the modified count: 0 when nothing changed.
    // Drops the mark of a disabling by key: a link decided on its own is no longer restored with the key (MLS-295)
    @Update("{ '\$set': { 'isEnabled': ?1 }, '\$unset': { 'disabledWithKeyAt': '' } }")
    fun findAndSetIsEnabledById(id: String, isEnabled: Boolean): Long
}
