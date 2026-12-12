package com.jss.bitchat.core.domain.voice

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.jss.bitchat.core.database.UserProfileStore
import com.jss.bitchat.core.domain.model.CallPhase
import com.jss.bitchat.core.domain.model.CampusPeer
import com.jss.bitchat.core.domain.service.MeshSessionController
import com.jss.bitchat.core.domain.service.IncomingCallNotifier
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.Test

class VoiceCallManagerTest {

    @Test
    fun `calling an offline peer publishes a readable unavailable state`() = runBlocking {
        val sessionController = mockk<MeshSessionController> {
            every { meshEvents } returns MutableSharedFlow()
        }
        val manager = VoiceCallManager(
            context = mockk<Context>(relaxed = true),
            sessionController = sessionController,
            profileStore = mockk<UserProfileStore>(relaxed = true),
            incomingCallNotifier = mockk<IncomingCallNotifier>(relaxed = true)
        )
        val peer = CampusPeer(
            peerId = "22222222222222222222222222222222",
            displayName = "Maya Iyer",
            department = "ISE",
            role = "Student",
            campus = "JSSATE",
            isOnline = false,
            rssi = -90,
            signalBars = 0,
            hopCount = 0,
            lastSeenEpochMs = 1L
        )

        manager.startCall(peer)

        assertThat(manager.activeCall.value?.phase).isEqualTo(CallPhase.ENDED)
        assertThat(manager.activeCall.value?.statusNote).contains("offline or out of Bluetooth range")
    }
}
