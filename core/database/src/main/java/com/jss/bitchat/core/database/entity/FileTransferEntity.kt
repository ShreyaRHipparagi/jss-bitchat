package com.jss.bitchat.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "file_transfers")
data class FileTransferEntity(
    @PrimaryKey val id: String,
    val direction: String,
    val peerId: String,
    val peerName: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localPath: String?,
    val status: String,
    val progressPercent: Int,
    val totalChunks: Int,
    val receivedChunks: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)
