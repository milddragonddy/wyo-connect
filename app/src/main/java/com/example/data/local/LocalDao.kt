package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalDao {
    @Query("SELECT * FROM local_p2p_messages ORDER BY timestampMs DESC LIMIT 200")
    fun observeP2pMessages(): Flow<List<LocalP2pMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertP2pMessage(message: LocalP2pMessageEntity)

    @Query("DELETE FROM local_p2p_messages")
    suspend fun clearP2pMessages()

    @Query("SELECT * FROM queued_cloud_messages ORDER BY createdAtMs ASC")
    fun observeQueuedMessages(): Flow<List<QueuedCloudMessageEntity>>

    @Query("SELECT * FROM queued_cloud_messages WHERE senderUid = :uid ORDER BY createdAtMs ASC")
    suspend fun getQueuedMessagesForUser(uid: String): List<QueuedCloudMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueCloudMessage(message: QueuedCloudMessageEntity)

    @Query("DELETE FROM queued_cloud_messages WHERE id = :id")
    suspend fun deleteQueuedMessage(id: String)

    @Query("SELECT * FROM cached_bulletins ORDER BY timestampMs DESC LIMIT 100")
    fun observeCachedBulletins(): Flow<List<CachedBulletinEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBulletins(bulletins: List<CachedBulletinEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBulletin(bulletin: CachedBulletinEntity)
}
