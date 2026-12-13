package app.riviamigo.core.data.cache

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity(tableName = "offline_snapshots", primaryKeys = ["userId", "cacheKey"])
data class OfflineSnapshotEntity(
    val userId: String,
    val cacheKey: String,
    val payloadJson: String,
    val cachedAtEpochMs: Long,
)

@Dao
interface OfflineSnapshotDao {
    @Query("SELECT * FROM offline_snapshots WHERE userId = :userId AND cacheKey = :cacheKey LIMIT 1")
    suspend fun get(userId: String, cacheKey: String): OfflineSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: OfflineSnapshotEntity)

    @Query("DELETE FROM offline_snapshots WHERE userId = :userId")
    suspend fun clearForUser(userId: String)

    @Query("DELETE FROM offline_snapshots WHERE cachedAtEpochMs < :cutoffEpochMs")
    suspend fun pruneExpired(cutoffEpochMs: Long)
}

@Database(
    entities = [OfflineSnapshotEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class RiviamigoOfflineDatabase : RoomDatabase() {
    abstract fun snapshotDao(): OfflineSnapshotDao

    companion object {
        const val OFFLINE_TTL_MS: Long = 24L * 60L * 60L * 1000L
    }
}
