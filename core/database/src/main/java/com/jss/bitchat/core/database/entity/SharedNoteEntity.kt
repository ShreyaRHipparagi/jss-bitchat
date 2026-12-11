package com.jss.bitchat.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "shared_notes")
data class SharedNoteEntity(
    @PrimaryKey val id: String,
    val category: String,
    val title: String,
    val description: String,
    val content: String,
    val authorName: String,
    val authorPeerId: String,
    val sizeBytes: Long,
    val availableOffline: Boolean,
    val createdAtEpochMs: Long
)
