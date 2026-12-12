package com.jss.bitchat.feature.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jss.bitchat.core.domain.model.CampusFileTransfer
import com.jss.bitchat.core.domain.model.CampusPeer
import com.jss.bitchat.core.domain.repository.CampusMeshRepository
import com.jss.bitchat.core.domain.service.MeshSessionState
import com.jss.bitchat.core.protocol.AppPayloadCodec
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class FilesUiState(
    val peers: List<CampusPeer> = emptyList(),
    val selectedPeerId: String? = null,
    val transfers: List<CampusFileTransfer> = emptyList(),
    val isMeshRunning: Boolean = false,
    val statusNotice: String? = null
)

@HiltViewModel
class FilesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: CampusMeshRepository
) : ViewModel() {

    private val selectedPeerId = MutableStateFlow<String?>(null)
    private val statusNotice = MutableStateFlow<String?>(null)

    val uiState: StateFlow<FilesUiState> = combine(
        repository.peers,
        selectedPeerId,
        repository.fileTransfers,
        repository.meshState,
        statusNotice
    ) { peers, chosenId, transfers, meshState, notice ->
        val effectivePeer = chosenId?.takeIf { id -> peers.any { it.peerId == id } }
            ?: peers.firstOrNull { it.isOnline }?.peerId
            ?: peers.firstOrNull()?.peerId

        FilesUiState(
            peers = peers,
            selectedPeerId = effectivePeer,
            transfers = transfers,
            isMeshRunning = meshState is MeshSessionState.Running,
            statusNotice = notice
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FilesUiState()
    )

    fun selectPeer(peerId: String) {
        selectedPeerId.value = peerId
    }

    fun dismissNotice() {
        statusNotice.value = null
    }

    fun sendPickedFile(uri: Uri) {
        val currentState = uiState.value
        if (!currentState.isMeshRunning) {
            statusNotice.value = "Start the Bluetooth mesh before selecting a file. Offline file transfers are not queued for later delivery."
            return
        }
        val targetPeer = currentState.peers.firstOrNull { it.peerId == currentState.selectedPeerId }
            ?.takeIf { it.isOnline }
        if (targetPeer == null) {
            statusNotice.value = "Wait until a peer is marked Live before sending a file."
            return
        }

        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { readUriBytes(uri) }
            if (loaded == null) {
                statusNotice.value = "Could not read the selected file."
                return@launch
            }
            val (fileName, mimeType, bytes) = loaded
            val result = repository.sendFileToPeer(
                peerId = targetPeer.peerId,
                peerName = targetPeer.displayName,
                fileName = fileName,
                mimeType = mimeType,
                bytes = bytes
            )
            statusNotice.value = result.fold(
                onSuccess = { "Sent $fileName (${bytes.size} bytes) to ${targetPeer.displayName}" },
                onFailure = { it.message ?: "File transfer failed" }
            )
        }
    }

    fun acceptTransfer(transferId: String) {
        viewModelScope.launch { repository.acceptTransfer(transferId) }
    }

    fun declineTransfer(transferId: String) {
        viewModelScope.launch { repository.declineTransfer(transferId) }
    }

    fun clearFinished() {
        viewModelScope.launch { repository.clearFinishedTransfers() }
    }

    private fun readUriBytes(uri: Uri): Triple<String, String, ByteArray>? {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        var fileName = "shared_file.bin"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                }
            }
        }
        val bytes = resolver.openInputStream(uri)?.use { stream ->
            val max = AppPayloadCodec.MAX_INLINE_BLE_FILE_BYTES.toInt() + 1
            val buffer = stream.readNBytes(max)
            buffer
        } ?: return null

        return Triple(fileName, mime, bytes)
    }
}
