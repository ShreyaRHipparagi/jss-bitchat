package com.jss.bitchat.core.database.di

import android.content.Context
import androidx.room.Room
import com.jss.bitchat.core.database.BitChatDatabase
import com.jss.bitchat.core.database.DataStoreLocalIdentityStore
import com.jss.bitchat.core.database.UserProfileStore
import com.jss.bitchat.core.database.dao.AnnouncementDao
import com.jss.bitchat.core.database.dao.ConversationDao
import com.jss.bitchat.core.database.dao.FileTransferDao
import com.jss.bitchat.core.database.dao.MessageDao
import com.jss.bitchat.core.database.dao.PeerDao
import com.jss.bitchat.core.database.dao.SharedNoteDao
import com.jss.bitchat.core.database.localIdentityDataStore
import com.jss.bitchat.core.database.userProfileDataStore
import com.jss.bitchat.core.identity.LocalIdentityStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideLocalIdentityStore(
        @ApplicationContext context: Context
    ): LocalIdentityStore = DataStoreLocalIdentityStore(context.localIdentityDataStore)

    @Provides
    @Singleton
    fun provideUserProfileStore(
        @ApplicationContext context: Context
    ): UserProfileStore = UserProfileStore(context.userProfileDataStore)

    @Provides
    @Singleton
    fun provideBitChatDatabase(
        @ApplicationContext context: Context
    ): BitChatDatabase = Room.databaseBuilder(
        context,
        BitChatDatabase::class.java,
        "jss_bitchat.db"
    )
        .fallbackToDestructiveMigration()
        .build()

    @Provides
    fun providePeerDao(db: BitChatDatabase): PeerDao = db.peerDao()

    @Provides
    fun provideConversationDao(db: BitChatDatabase): ConversationDao = db.conversationDao()

    @Provides
    fun provideMessageDao(db: BitChatDatabase): MessageDao = db.messageDao()

    @Provides
    fun provideAnnouncementDao(db: BitChatDatabase): AnnouncementDao = db.announcementDao()

    @Provides
    fun provideSharedNoteDao(db: BitChatDatabase): SharedNoteDao = db.sharedNoteDao()

    @Provides
    fun provideFileTransferDao(db: BitChatDatabase): FileTransferDao = db.fileTransferDao()
}
