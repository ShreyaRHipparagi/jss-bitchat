package com.jss.bitchat.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String,
    val isGroup: Boolean,
    val peerId: String?,
    val memberCount: Int,
    val unreadCount: Int,
    val lastMessagePreview: String,
    val relaySummary: String,
    val lastActivityEpochMs: Long
)
