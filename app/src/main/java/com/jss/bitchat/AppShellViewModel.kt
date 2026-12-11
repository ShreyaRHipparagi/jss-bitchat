package com.jss.bitchat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jss.bitchat.core.database.LocalUserProfile
import com.jss.bitchat.core.domain.model.CampusAlertItem
import com.jss.bitchat.core.domain.model.DatabaseInspectorSnapshot
import com.jss.bitchat.core.domain.repository.CampusMeshRepository
import com.jss.bitchat.core.domain.service.MeshSessionState
import com.jss.bitchat.core.domain.voice.VoiceCallManager
import com.jss.bitchat.service.MeshAlertNotifier
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AppShellUiState(
    val meshState: MeshSessionState = MeshSessionState.Stopped,
    val isBluetoothEnabled: Boolean = false,
    val totalUnread: Int = 0,
    val localPeerHex: String = "",
    val userProfile: LocalUserProfile = LocalUserProfile(),
    val alerts: List<CampusAlertItem> = emptyList(),
    val unreadAlertCount: Int = 0,
    val activePopup: CampusAlertItem? = null,
    val databaseSnapshot: DatabaseInspectorSnapshot = DatabaseInspectorSnapshot(),
    val hasNotificationPermission: Boolean = true
)

@HiltViewModel
class AppShellViewModel @Inject constructor(
    private val repository: CampusMeshRepository,
    private val alertNotifier: MeshAlertNotifier,
    private val voiceCallManager: VoiceCallManager
) : ViewModel() {

    val activeCall = voiceCallManager.activeCall

    fun answerCall() { viewModelScope.launch { voiceCallManager.answerCall() } }
    fun declineCall() { viewModelScope.launch { voiceCallManager.declineCall() } }
    fun hangUp() { viewModelScope.launch { voiceCallManager.hangUp() } }
    fun toggleCallMute() = voiceCallManager.toggleMute()
    fun toggleCallSpeaker() = voiceCallManager.toggleSpeaker()

    private val activePopup = MutableStateFlow<CampusAlertItem?>(null)
    private val notificationPermissionGranted = MutableStateFlow(alertNotifier.hasNotificationPermission())

    init {
        viewModelScope.launch {
            repository.popupAlerts.collect { alert ->
                activePopup.value = alert
            }
        }
    }

    val uiState: StateFlow<AppShellUiState> = combine(
        combine(
            repository.meshState,
            repository.isBluetoothEnabled,
            repository.totalUnreadCount,
            repository.localPeerId
        ) { meshState, btEnabled, unread, localPeer ->
            ShellMeshPart(meshState, btEnabled, unread, localPeer?.value.orEmpty())
        },
        combine(
            repository.userProfile,
            repository.alerts,
            activePopup,
            repository.databaseSnapshot,
            notificationPermissionGranted
        ) { profile, alertList, popup, dbSnapshot, hasNotif ->
            ShellContentPart(profile, alertList, popup, dbSnapshot, hasNotif)
        }
    ) { mesh, content ->
        AppShellUiState(
            meshState = mesh.meshState,
            isBluetoothEnabled = mesh.btEnabled,
            totalUnread = mesh.totalUnread,
            localPeerHex = mesh.localPeerHex,
            userProfile = content.profile,
            alerts = content.alerts,
            unreadAlertCount = content.alerts.count { !it.isRead },
            activePopup = content.popup,
            databaseSnapshot = content.dbSnapshot,
            hasNotificationPermission = content.hasNotif
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppShellUiState()
    )

    fun refreshNotificationPermission() {
        notificationPermissionGranted.value = alertNotifier.hasNotificationPermission()
    }

    fun dismissPopup() {
        activePopup.value = null
    }

    fun markAlertRead(alertId: String) {
        repository.markAlertRead(alertId)
    }

    fun markAllAlertsRead() {
        repository.markAllAlertsRead()
    }

    fun clearAlerts() {
        repository.clearAlerts()
    }

    fun saveProfile(
        displayName: String,
        department: String,
        role: String,
        campus: String
    ) {
        viewModelScope.launch {
            repository.updateProfile(displayName, department, role, campus)
        }
    }

    private data class ShellMeshPart(
        val meshState: MeshSessionState,
        val btEnabled: Boolean,
        val totalUnread: Int,
        val localPeerHex: String
    )

    private data class ShellContentPart(
        val profile: LocalUserProfile,
        val alerts: List<CampusAlertItem>,
        val popup: CampusAlertItem?,
        val dbSnapshot: DatabaseInspectorSnapshot,
        val hasNotif: Boolean
    )
}
