package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UmboniDao {
    @Query("SELECT * FROM advances ORDER BY eventTimeMillis DESC")
    fun observeAdvances(): Flow<List<AdvanceEntity>>

    @Query("SELECT * FROM advances WHERE recordId = :recordId LIMIT 1")
    suspend fun getAdvanceById(recordId: String): AdvanceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAdvance(entity: AdvanceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAdvances(entities: List<AdvanceEntity>)

    @Query("DELETE FROM advances WHERE recordId = :recordId")
    suspend fun deleteAdvance(recordId: String)

    @Query("SELECT * FROM advances")
    suspend fun getAllAdvancesOnce(): List<AdvanceEntity>

    @Query("SELECT * FROM daily_activities")
    suspend fun getAllDailyActivitiesOnce(): List<DailyActivityEntity>

    @Query("SELECT * FROM daily_activities ORDER BY dateIso DESC, updatedAtMillis DESC")
    fun observeDailyActivities(): Flow<List<DailyActivityEntity>>

    @Query("SELECT * FROM daily_activities WHERE recordId = :recordId LIMIT 1")
    suspend fun getDailyActivityById(recordId: String): DailyActivityEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyActivity(entity: DailyActivityEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyActivities(entities: List<DailyActivityEntity>)

    @Query("DELETE FROM daily_activities WHERE recordId = :recordId")
    suspend fun deleteDailyActivity(recordId: String)

    @Query("SELECT * FROM offline_sync_queue ORDER BY createdAtMillis ASC")
    fun observeQueue(): Flow<List<OfflineSyncQueueEntity>>

    @Query("SELECT * FROM offline_sync_queue ORDER BY createdAtMillis ASC")
    suspend fun getPendingQueue(): List<OfflineSyncQueueEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(item: OfflineSyncQueueEntity)

    @Query("DELETE FROM offline_sync_queue WHERE queueId = :queueId")
    suspend fun removeFromQueue(queueId: String)

    @Query("UPDATE offline_sync_queue SET retryCount = retryCount + 1 WHERE queueId = :queueId")
    suspend fun incrementRetry(queueId: String)

    @Query("SELECT * FROM pair_connections ORDER BY updatedAtMillis DESC")
    fun observePairs(): Flow<List<PairEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPair(entity: PairEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPairs(entities: List<PairEntity>)

    @Query("DELETE FROM pair_connections")
    suspend fun clearPairs()

    @Query("DELETE FROM advances")
    suspend fun clearAdvances()

    @Query("DELETE FROM daily_activities")
    suspend fun clearDailyActivities()

    @Query("SELECT * FROM chat_messages WHERE pairId = :pairId ORDER BY sentAtMillis ASC")
    fun observeChatMessages(pairId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY sentAtMillis ASC")
    fun observeAllChatMessages(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChatMessage(entity: ChatMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChatMessages(entities: List<ChatMessageEntity>)

    @Query("SELECT * FROM chat_messages WHERE syncStatus = 'PENDING_UPLOAD' ORDER BY sentAtMillis ASC")
    suspend fun getPendingChatMessages(): List<ChatMessageEntity>

    @Query("UPDATE chat_messages SET deliveryStatus = :deliveryStatus, syncStatus = :syncStatus WHERE messageId = :messageId")
    suspend fun updateChatDeliveryStatus(messageId: String, deliveryStatus: String, syncStatus: String)
}

