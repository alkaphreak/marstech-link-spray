package fr.marstech.mtlinkspray.adapter.outbound.mongo.apikey
import org.springframework.data.mongodb.repository.MongoRepository
import org.springframework.data.mongodb.repository.Query
import org.springframework.data.mongodb.repository.Update
import java.util.*

interface ApiKeyRepository : MongoRepository<ApiKeyEntity, String> {
    fun findByKeyId(keyId: String): Optional<ApiKeyEntity>
    fun findByNamespace(namespace: String): Optional<ApiKeyEntity>

    // Single-field updates: a full save() of a stale document would revert a concurrent change
    // (e.g. a toggle restoring a just-rotated secret). Both return the matched count.
    // Compare-and-set: matches only while the secret is still [expectedSecretHash], so two
    // concurrent regenerations cannot both rotate it (MLS-285)
    @Query("{ '_id': ?0, 'secretHash': ?1 }")
    @Update("{ '\$set': { 'secretHash': ?2 } }")
    fun findAndSetSecretHashByIdAndSecretHash(id: String, expectedSecretHash: String, secretHash: String): Long

    @Update("{ '\$set': { 'isEnabled': ?1 } }")
    fun findAndSetIsEnabledById(id: String, isEnabled: Boolean): Long
}
