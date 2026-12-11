package com.jss.bitchat.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.jss.bitchat.core.database.entity.PeerEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PeerDao {
    @Query("SELECT * FROM peers ORDER BY isOnline DESC, lastSeenEpochMs DESC")
    fun observeAll(): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers WHERE peerId = :peerId")
    suspend fun findById(peerId: String): PeerEntity?

    @Upsert
    suspend fun upsert(peer: PeerEntity)

    @Upsert
    suspend fun upsertAll(peers: List<PeerEntity>)

    @Query("UPDATE peers SET isOnline = :online, lastSeenEpochMs = :seenAtMs WHERE peerId = :peerId")
    suspend fun updateOnlineStatus(peerId: String, online: Boolean, seenAtMs: Long)

    @Query("UPDATE peers SET isOnline = 0")
    suspend fun markAllOffline()
}
