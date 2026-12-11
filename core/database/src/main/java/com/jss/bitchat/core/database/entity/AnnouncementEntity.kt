package com.jss.bitchat.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "announcements")
data class AnnouncementEntity(
    @PrimaryKey val id: String,
    val tag: String,
    val title: String,
    val body: String,
    val authorName: String,
    val authorRole: String,
    val authorPeerId: String,
    val featured: Boolean,
    val createdAtEpochMs: Long
)
