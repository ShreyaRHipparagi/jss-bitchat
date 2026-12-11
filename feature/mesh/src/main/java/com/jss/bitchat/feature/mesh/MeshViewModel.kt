package com.jss.bitchat.feature.mesh

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jss.bitchat.core.bluetooth.BleStartResult
import com.jss.bitchat.core.database.LocalUserProfile
import com.jss.bitchat.core.domain.model.CampusPeer
import com.jss.bitchat.core.domain.model.MeshDiagnosticEntry
import com.jss.bitchat.core.domain.repository.CampusMeshRepository
import com.jss.bitchat.core.domain.service.MeshServiceLauncher
import com.jss.bitchat.core.domain.service.MeshSessionController
import com.jss.bitchat.core.domain.service.MeshSessionState
import com.jss.bitchat.core.domain.voice.VoiceCallManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MeshDashboardUiState(
    val sessionState: MeshSessionState = MeshSessionState.Stopped,
    val isBluetoothEnabled: Boolean = false,
    val localPeerHex: String = "",
    val profile: LocalUserProfile = LocalUserProfile(),
    val peers: List<CampusPeer> = emptyList(),
    val diagnostics: List<MeshDiagnosticEntry> = emptyList(),
    val showProfileDialog: Boolean = false
)

@HiltViewModel
class MeshViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionController: MeshSessionController,
    private val serviceLauncher: MeshServiceLauncher,
    private val repository: CampusMeshRepository,
    private val voiceCallManager: VoiceCallManager
) : ViewModel() {

    val activeCall = voiceCallManager.activeCall

    private val showProfileDialog = MutableStateFlow(false)

    val uiState: StateFlow<MeshDashboardUiState> = combine(
        sessionController.state,
        sessionController.isBluetoothEnabled,
        sessionController.localPeerId,
        repository.userProfile,
        repository.peers,
        sessionController.diagnostics,
        showProfileDialog
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        MeshDashboardUiState(
            sessionState = values[0] as MeshSessionState,
            isBluetoothEnabled = values[1] as Boolean,
            localPeerHex = (values[2] as com.jss.bitchat.core.mesh.PeerId?)?.value.orEmpty(),
            profile = values[3] as LocalUserProfile,
            peers = values[4] as List<CampusPeer>,
            diagnostics = values[5] as List<MeshDiagnosticEntry>,
            showProfileDialog = values[6] as Boolean
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MeshDashboardUiState()
    )

    fun missingPermissions(): List<String> = sessionController.missingPermissions()

    fun optionalPermissions(): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return emptyList()
        val notification = Manifest.permission.POST_NOTIFICATIONS
        return if (
            ContextCompat.checkSelfPermission(context, notification) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            emptyList()
        } else {
            listOf(notification)
        }
    }

    fun startMesh() {
        if (!sessionController.ensureReadyOrUpdateState()) {
            return
        }
        serviceLauncher.startMeshService()
    }

    fun onPermissionsResult() {
        if (sessionController.ensureReadyOrUpdateState()) {
            serviceLauncher.startMeshService()
        }
    }

    fun onBluetoothTurnedOn() {
        if (sessionController.ensureReadyOrUpdateState()) {
            serviceLauncher.startMeshService()
        }
    }

    fun stopMesh() {
        serviceLauncher.stopMeshService()
    }

    fun openProfileEditor() {
        showProfileDialog.value = true
    }

    fun closeProfileEditor() {
        showProfileDialog.value = false
    }

    fun saveProfile(displayName: String, department: String, role: String) {
        viewModelScope.launch {
            repository.updateProfile(displayName, department, role)
            showProfileDialog.value = false
        }
    }

    fun openDirectChat(peer: CampusPeer, onNavigate: (String) -> Unit) {
        viewModelScope.launch {
            val convId = repository.startDirectConversation(peer)
            onNavigate(convId)
        }
    }

    fun startCall(peer: CampusPeer) {
        viewModelScope.launch { voiceCallManager.startCall(peer) }
    }

    fun answerCall() { viewModelScope.launch { voiceCallManager.answerCall() } }
    fun declineCall() { viewModelScope.launch { voiceCallManager.declineCall() } }
    fun hangUp() { viewModelScope.launch { voiceCallManager.hangUp() } }
    fun toggleMute() = voiceCallManager.toggleMute()
    fun toggleSpeaker() = voiceCallManager.toggleSpeaker()
}
