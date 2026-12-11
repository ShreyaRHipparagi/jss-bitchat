package com.jss.bitchat.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.jss.bitchat.core.database.entity.MessageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY sentAtEpochMs ASC")
    fun observeByConversation(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT COUNT(*) FROM messages")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT * FROM messages ORDER BY sentAtEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<MessageEntity>>

    @Upsert
    suspend fun upsert(message: MessageEntity)

    @Upsert
    suspend fun upsertAll(messages: List<MessageEntity>)

    @Query("UPDATE messages SET deliveryStatus = :status WHERE meshMessageId = :meshMessageId")
    suspend fun updateDeliveryStatusByMeshId(meshMessageId: String, status: String)

    @Query(
        "UPDATE messages SET deliveryStatus = 'RELAYED' " +
            "WHERE meshMessageId = :meshMessageId AND deliveryStatus = 'QUEUED'"
    )
    suspend fun markRelayedIfQueued(meshMessageId: String)

    @Query(
        "UPDATE messages SET deliveryStatus = 'FAILED' " +
            "WHERE meshMessageId = :meshMessageId AND deliveryStatus != 'DELIVERED'"
    )
    suspend fun markFailedIfNotDelivered(meshMessageId: String)
}
