package com.jss.bitchat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jss.bitchat.core.domain.repository.CampusMeshRepository
import com.jss.bitchat.core.domain.service.MeshSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class AppShellUiState(
    val meshState: MeshSessionState = MeshSessionState.Stopped,
    val isBluetoothEnabled: Boolean = false,
    val totalUnread: Int = 0
)

@HiltViewModel
class AppShellViewModel @Inject constructor(
    repository: CampusMeshRepository
) : ViewModel() {

    val uiState: StateFlow<AppShellUiState> = combine(
        repository.meshState,
        repository.isBluetoothEnabled,
        repository.totalUnreadCount
    ) { meshState, btEnabled, unread ->
        AppShellUiState(
            meshState = meshState,
            isBluetoothEnabled = btEnabled,
            totalUnread = unread
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppShellUiState()
    )
}
