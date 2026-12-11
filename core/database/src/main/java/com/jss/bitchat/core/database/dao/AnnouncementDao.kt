package com.jss.bitchat.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.jss.bitchat.core.database.entity.AnnouncementEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AnnouncementDao {
    @Query("SELECT * FROM announcements ORDER BY featured DESC, createdAtEpochMs DESC")
    fun observeAll(): Flow<List<AnnouncementEntity>>

    @Upsert
    suspend fun upsert(announcement: AnnouncementEntity)

    @Upsert
    suspend fun upsertAll(announcements: List<AnnouncementEntity>)
}
