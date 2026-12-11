package com.jss.bitchat.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.jss.bitchat.core.database.dao.AnnouncementDao
import com.jss.bitchat.core.database.dao.ConversationDao
import com.jss.bitchat.core.database.dao.FileTransferDao
import com.jss.bitchat.core.database.dao.MessageDao
import com.jss.bitchat.core.database.dao.PeerDao
import com.jss.bitchat.core.database.dao.SharedNoteDao
import com.jss.bitchat.core.database.entity.AnnouncementEntity
import com.jss.bitchat.core.database.entity.ConversationEntity
import com.jss.bitchat.core.database.entity.FileTransferEntity
import com.jss.bitchat.core.database.entity.MessageEntity
import com.jss.bitchat.core.database.entity.PeerEntity
import com.jss.bitchat.core.database.entity.SharedNoteEntity

@Database(
    entities = [
        PeerEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        AnnouncementEntity::class,
        SharedNoteEntity::class,
        FileTransferEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class BitChatDatabase : RoomDatabase() {
    abstract fun peerDao(): PeerDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun announcementDao(): AnnouncementDao
    abstract fun sharedNoteDao(): SharedNoteDao
    abstract fun fileTransferDao(): FileTransferDao
}
