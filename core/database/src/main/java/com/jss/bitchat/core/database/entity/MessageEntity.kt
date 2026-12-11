package com.jss.bitchat.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["conversationId", "sentAtEpochMs"]),
        Index(value = ["meshMessageId"])
    ]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val meshMessageId: String,
    val conversationId: String,
    val senderPeerId: String,
    val senderName: String,
    val isFromMe: Boolean,
    val body: String,
    val attachmentName: String? = null,
    val attachmentSizeBytes: Long? = null,
    val deliveryStatus: String,
    val relayNote: String? = null,
    val sentAtEpochMs: Long
)
