package com.jss.bitchat.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.jss.bitchat.core.database.entity.SharedNoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SharedNoteDao {
    @Query("SELECT * FROM shared_notes ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<SharedNoteEntity>>

    @Upsert
    suspend fun upsert(note: SharedNoteEntity)

    @Upsert
    suspend fun upsertAll(notes: List<SharedNoteEntity>)
}
