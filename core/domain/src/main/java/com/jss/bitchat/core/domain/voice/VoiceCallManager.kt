package com.jss.bitchat.core.domain.voice

import android.content.Context
import com.jss.bitchat.core.database.UserProfileStore
import com.jss.bitchat.core.domain.model.ActiveCallSession
import com.jss.bitchat.core.domain.model.CallDirection
import com.jss.bitchat.core.domain.model.CallPhase
import com.jss.bitchat.core.domain.model.CampusPeer
import com.jss.bitchat.core.domain.model.VoiceTransportMode
import com.jss.bitchat.core.domain.service.MeshSessionController
import com.jss.bitchat.core.domain.service.IncomingCallNotifier
import com.jss.bitchat.core.mesh.MeshEvent
import com.jss.bitchat.core.mesh.PeerId
import com.jss.bitchat.core.protocol.AppPayload
import com.jss.bitchat.core.protocol.AppPayloadCodec
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import java.util.UUID

@Singleton
class VoiceCallManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionController: MeshSessionController,
    private val profileStore: UserProfileStore,
    private val incomingCallNotifier: IncomingCallNotifier
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _activeCall = MutableStateFlow<ActiveCallSession?>(null)
    val activeCall: StateFlow<ActiveCallSession?> = _activeCall.asStateFlow()
    private var voiceSession: BluetoothVoiceSession? = null
    private var l2capAcceptJob: Job? = null
    private var ringTimeoutJob: Job? = null
    private var callPsm = 0

    init {
        scope.launch {
            sessionController.meshEvents.collect { event ->
                if (event is MeshEvent.MessageDelivered) {
                    when (val payload = AppPayloadCodec.decode(event.packet.payload)) {
                        is AppPayload.CallSignal -> handleSignal(event.source.value, payload)
                        is AppPayload.CallAudioFrame -> {
                            if (_activeCall.value?.peerId == event.source.value) {
                                voiceSession?.onIncomingGattAudio(payload)
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }

    suspend fun startCall(peer: CampusPeer) {
        if (_activeCall.value != null) return
        if (!peer.isOnline) {
            val unavailable = ActiveCallSession(
                callId = UUID.randomUUID().toString(),
                peerId = peer.peerId,
                peerName = peer.displayName,
                peerRole = peer.role,
                direction = CallDirection.OUTGOING,
                phase = CallPhase.ENDED,
                statusNote = "${peer.displayName} is offline or out of Bluetooth range. Move closer and wait for the mesh to connect."
            )
            _activeCall.value = unavailable
            scope.launch {
                delay(8_000)
                if (_activeCall.value?.callId == unavailable.callId) _activeCall.value = null
            }
            return
        }
        val profile = profileStore.currentProfile()
        val id = UUID.randomUUID().toString()
        val server = sessionController.openCallAudioServer()
        callPsm = server?.psm ?: 0
        val call = ActiveCallSession(
            callId = id,
            peerId = peer.peerId,
            peerName = peer.displayName,
            peerRole = peer.role,
            direction = CallDirection.OUTGOING,
            phase = CallPhase.OUTGOING_RINGING,
            statusNote = "Calling ${peer.displayName}"
        )
        _activeCall.value = call
        createVoiceSession(id).startRingingTone(incoming = false)
        l2capAcceptJob = server?.let { handle ->
            createVoiceSession(id).setL2capServer(handle)
            scope.launch {
                while (_activeCall.value?.callId == id && _activeCall.value?.phase != CallPhase.ENDED) {
                    val socket = handle.accept()
                    if (socket != null) {
                        voiceSession?.attachL2capSocket(socket)
                        break
                    }
                }
            }
        }
        val sent = sessionController.sendDirect(
            PeerId(peer.peerId),
            AppPayload.CallSignal(id, AppPayload.CallSignalType.INVITE, profile.displayName, profile.role, callPsm, System.currentTimeMillis())
        )
        if (sent == null) endCall(sendSignal = false, note = "Mesh is not running")
        else scheduleRingTimeout(id)
    }

    suspend fun answerCall() {
        val call = _activeCall.value ?: return
        if (call.direction != CallDirection.INCOMING || call.phase != CallPhase.INCOMING_RINGING) return
        sendSignal(call, AppPayload.CallSignalType.ACCEPT)
        ringTimeoutJob?.cancel()
        _activeCall.value = call.copy(phase = CallPhase.CONNECTING_AUDIO, statusNote = "Connecting audio")
        val session = createVoiceSession(call.callId)
        session.startVoiceAudio()
        if (callPsm > 0) {
            sessionController.connectCallAudioClient(PeerId(call.peerId), callPsm)?.let(session::attachL2capSocket)
        }
        setActive()
    }

    suspend fun declineCall() {
        val call = _activeCall.value ?: return
        if (call.phase == CallPhase.ENDED) {
            _activeCall.value = null
            return
        }
        sendSignal(call, AppPayload.CallSignalType.DECLINE)
        endCall(sendSignal = false, note = "Call declined")
    }

    suspend fun hangUp() {
        if (_activeCall.value?.phase == CallPhase.ENDED) {
            _activeCall.value = null
            return
        }
        endCall(sendSignal = true, note = "Call ended")
    }

    fun toggleMute() {
        val call = _activeCall.value ?: return
        val muted = !call.isMuted
        voiceSession?.setMuted(muted)
        _activeCall.value = call.copy(isMuted = muted)
    }

    fun toggleSpeaker() {
        val call = _activeCall.value ?: return
        val speaker = !call.isSpeakerphoneOn
        voiceSession?.setSpeakerphone(speaker)
        _activeCall.value = call.copy(isSpeakerphoneOn = speaker)
    }

    private suspend fun handleSignal(source: String, signal: AppPayload.CallSignal) {
        val current = _activeCall.value
        when (signal.signalType) {
            AppPayload.CallSignalType.INVITE -> {
                if (current != null) {
                    sessionController.sendDirect(PeerId(source), signal.copy(signalType = AppPayload.CallSignalType.BUSY, l2capPsm = 0, sentAtEpochMs = System.currentTimeMillis()))
                    return
                }
                callPsm = signal.l2capPsm
                val incoming = ActiveCallSession(
                    callId = signal.callId,
                    peerId = source,
                    peerName = signal.callerName,
                    peerRole = signal.callerRole,
                    direction = CallDirection.INCOMING,
                    phase = CallPhase.INCOMING_RINGING,
                    statusNote = "Incoming Bluetooth call"
                )
                _activeCall.value = incoming
                incomingCallNotifier.showIncomingCall(signal.callId, signal.callerName)
                createVoiceSession(signal.callId).startRingingTone(incoming = true)
                scheduleRingTimeout(signal.callId)
            }
            AppPayload.CallSignalType.ACCEPT -> if (current?.callId == signal.callId && current.direction == CallDirection.OUTGOING) {
                currentCallAudioStart(current)
            }
            AppPayload.CallSignalType.DECLINE,
            AppPayload.CallSignalType.BUSY,
            AppPayload.CallSignalType.HANGUP -> if (current?.callId == signal.callId) {
                endCall(sendSignal = false, note = when (signal.signalType) {
                    AppPayload.CallSignalType.BUSY -> "Peer is busy"
                    AppPayload.CallSignalType.DECLINE -> "Call declined"
                    else -> "Call ended by peer"
                })
            }
        }
    }

    private suspend fun currentCallAudioStart(call: ActiveCallSession) {
        ringTimeoutJob?.cancel()
        _activeCall.value = call.copy(phase = CallPhase.CONNECTING_AUDIO, statusNote = "Connecting audio")
        val session = voiceSession ?: createVoiceSession(call.callId)
        session.startVoiceAudio()
        setActive()
    }

    private fun createVoiceSession(callId: String): BluetoothVoiceSession {
        voiceSession?.takeIf { it.callId == callId }?.let { return it }
        voiceSession?.close()
        return BluetoothVoiceSession(
            context = context,
            callId = callId,
            sendGattAudio = { frame ->
                _activeCall.value?.let { call -> sessionController.sendControl(PeerId(call.peerId), frame) }
            },
            onTransportChanged = { mode -> _activeCall.value = _activeCall.value?.copy(transportMode = mode) },
            onTxPacket = { _activeCall.value = _activeCall.value?.let { it.copy(txPackets = it.txPackets + 1) } },
            onRxPacket = { mode -> _activeCall.value = _activeCall.value?.let { it.copy(transportMode = mode, rxPackets = it.rxPackets + 1) } }
        ).also { voiceSession = it }
    }

    private suspend fun sendSignal(call: ActiveCallSession, type: AppPayload.CallSignalType) {
        val profile = profileStore.currentProfile()
        sessionController.sendDirect(
            PeerId(call.peerId),
            AppPayload.CallSignal(call.callId, type, profile.displayName, profile.role, 0, System.currentTimeMillis())
        )
    }

    private fun setActive() {
        voiceSession?.stopRingingTone()
        voiceSession?.setSpeakerphone(_activeCall.value?.isSpeakerphoneOn ?: true)
        val current = _activeCall.value ?: return
        _activeCall.value = current.copy(phase = CallPhase.ACTIVE, connectedAtEpochMs = System.currentTimeMillis(), statusNote = "Connected · ${voiceSessionMode()}")
    }

    private fun scheduleRingTimeout(callId: String) {
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(30_000)
            val call = _activeCall.value
            if (call?.callId == callId && (call.phase == CallPhase.OUTGOING_RINGING || call.phase == CallPhase.INCOMING_RINGING)) {
                endCall(sendSignal = true, note = "No answer")
            }
        }
    }

    private fun voiceSessionMode(): String = _activeCall.value?.transportMode?.label ?: VoiceTransportMode.CONNECTING.label

    private suspend fun endCall(sendSignal: Boolean, note: String) {
        val call = _activeCall.value ?: return
        if (call.direction == CallDirection.INCOMING) {
            incomingCallNotifier.dismissIncomingCall(call.callId)
        }
        if (sendSignal) sendSignal(call, AppPayload.CallSignalType.HANGUP)
        _activeCall.value = call.copy(phase = CallPhase.ENDED, statusNote = note)
        voiceSession?.close()
        voiceSession = null
        ringTimeoutJob?.cancel()
        ringTimeoutJob = null
        l2capAcceptJob?.cancel()
        l2capAcceptJob = null
        callPsm = 0
        delay(2_000)
        if (_activeCall.value?.callId == call.callId) _activeCall.value = null
    }
}
