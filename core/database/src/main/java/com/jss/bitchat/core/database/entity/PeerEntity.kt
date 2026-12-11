package com.jss.bitchat.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "peers")
data class PeerEntity(
    @PrimaryKey val peerId: String,
    val displayName: String,
    val department: String,
    val role: String,
    val campus: String,
    val isOnline: Boolean,
    val rssi: Int,
    val signalBars: Int,
    val hopCount: Int,
    val lastSeenEpochMs: Long
)
