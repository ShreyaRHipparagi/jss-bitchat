package com.jss.bitchat.di

import com.jss.bitchat.core.domain.service.MeshServiceLauncher
import com.jss.bitchat.core.domain.service.IncomingCallNotifier
import com.jss.bitchat.service.MeshAlertNotifier
import com.jss.bitchat.service.AndroidMeshServiceLauncher
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ServiceLauncherModule {

    @Binds
    @Singleton
    abstract fun bindMeshServiceLauncher(
        impl: AndroidMeshServiceLauncher
    ): MeshServiceLauncher

    @Binds
    @Singleton
    abstract fun bindIncomingCallNotifier(
        impl: MeshAlertNotifier
    ): IncomingCallNotifier
}
