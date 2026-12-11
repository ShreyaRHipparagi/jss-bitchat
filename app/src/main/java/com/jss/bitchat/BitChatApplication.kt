package com.jss.bitchat

import android.app.Application
import com.jss.bitchat.core.domain.repository.CampusMeshRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class BitChatApplication : Application() {
    // Eagerly instantiate repository so BLE mesh events and workspace seeding initialize once at startup.
    @Inject
    lateinit var campusMeshRepository: CampusMeshRepository
}
