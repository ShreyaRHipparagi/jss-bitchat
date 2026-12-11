package com.jss.bitchat.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.jss.bitchat.core.database.entity.FileTransferEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FileTransferDao {
    @Query("SELECT * FROM file_transfers ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<FileTransferEntity>>

    @Query("SELECT * FROM file_transfers WHERE id = :id")
    suspend fun findById(id: String): FileTransferEntity?

    @Upsert
    suspend fun upsert(transfer: FileTransferEntity)

    @Upsert
    suspend fun upsertAll(transfers: List<FileTransferEntity>)

    @Query("DELETE FROM file_transfers WHERE status IN ('COMPLETED', 'DECLINED', 'FAILED')")
    suspend fun clearFinished()

    @Query("UPDATE file_transfers SET status = 'FAILED', updatedAtEpochMs = :updatedAtMs WHERE status = 'TRANSFERRING'")
    suspend fun failStaleTransfers(updatedAtMs: Long)
}
