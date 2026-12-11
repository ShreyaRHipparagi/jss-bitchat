package com.jss.bitchat.core.domain.service

import android.bluetooth.BluetoothSocket
import android.content.Context
import com.jss.bitchat.core.bluetooth.BleAdapterMonitor
import com.jss.bitchat.core.bluetooth.BleCapabilities
import com.jss.bitchat.core.bluetooth.BleL2capVoiceSocket
import com.jss.bitchat.core.bluetooth.BleMeshEngine
import com.jss.bitchat.core.bluetooth.BlePermissions
import com.jss.bitchat.core.bluetooth.BleStartResult
import com.jss.bitchat.core.domain.model.MeshDiagnosticEntry
import com.jss.bitchat.core.identity.FixedLocalPeerIdentity
import com.jss.bitchat.core.identity.LocalIdentityStore
import com.jss.bitchat.core.mesh.ByteArrayKey
import com.jss.bitchat.core.mesh.LinkEvent
import com.jss.bitchat.core.mesh.MeshEvent
import com.jss.bitchat.core.mesh.PeerId
import com.jss.bitchat.core.protocol.AppPayload
import com.jss.bitchat.core.protocol.AppPayloadCodec
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

sealed interface MeshSessionState {
    data object Stopped : MeshSessionState
    data object Starting : MeshSessionState
    data class Running(
        val localPeerId: PeerId,
        val readyPeers: Set<PeerId>,
        val canAdvertise: Boolean = true,
        val scanStarted: Boolean = true
    ) : MeshSessionState

    data class PermissionRequired(val missing: List<String>) : MeshSessionState
    data class BluetoothDisabled(val reason: String) : MeshSessionState
    data class LocationServicesDisabled(val reason: String) : MeshSessionState
    data class Failed(val reason: String) : MeshSessionState
}

/**
 * Application-scoped lifecycle controller for the single [BleMeshEngine] instance.
 *
 * Bridges Android BLE hardware readiness, live Bluetooth adapter state monitoring,
 * and higher-layer domain/repository event streams.
 */
@Singleton
class MeshSessionController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identityStore: LocalIdentityStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private val adapterMonitor = BleAdapterMonitor(context)

    private val _state = MutableStateFlow<MeshSessionState>(MeshSessionState.Stopped)
    val state: StateFlow<MeshSessionState> = _state.asStateFlow()

    val isBluetoothEnabled: StateFlow<Boolean> = adapterMonitor.isBluetoothEnabled

    private val _meshEvents = MutableSharedFlow<MeshEvent>(extraBufferCapacity = 128)
    val meshEvents: SharedFlow<MeshEvent> = _meshEvents.asSharedFlow()

    private val _linkEvents = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 64)
    val linkEvents: SharedFlow<LinkEvent> = _linkEvents.asSharedFlow()

    private val _diagnostics = MutableStateFlow<List<MeshDiagnosticEntry>>(emptyList())
    val diagnostics: StateFlow<List<MeshDiagnosticEntry>> = _diagnostics.asStateFlow()

    private val _localPeerId = MutableStateFlow<PeerId?>(null)
    val localPeerId: StateFlow<PeerId?> = _localPeerId.asStateFlow()

    private var engine: BleMeshEngine? = null
    private var linkJob: Job? = null
    private var routerEventsJob: Job? = null
    private var discoveryJob: Job? = null
    private val lastScanLogMsByAddress = ConcurrentHashMap<String, Long>()

    init {
        adapterMonitor.register()
        scope.launch {
            adapterMonitor.isBluetoothEnabled.collect { enabled ->
                if (!enabled) {
                    handleBluetoothTurnedOff()
                }
            }
        }
        scope.launch {
            runCatching { identityStore.getOrCreate() }
                .onSuccess { _localPeerId.value = it }
        }
    }

    fun refreshCapabilities(): BleStartResult? {
        adapterMonitor.refresh()
        return BleCapabilities(context).evaluatePrecondition()
    }

    /**
     * Checks BLE permissions, Bluetooth adapter state, and Location services
     * without launching the foreground service. Returns true only when ready to start.
     */
    fun ensureReadyOrUpdateState(): Boolean {
        val precondition = refreshCapabilities() ?: return true
        applyStartFailure(precondition)
        return false
    }

    fun missingPermissions(): List<String> = BlePermissions.missingPermissions(context)

    suspend fun getOrCreateLocalPeerId(): PeerId {
        _localPeerId.value?.let { return it }
        return identityStore.getOrCreate().also { _localPeerId.value = it }
    }

    suspend fun start(): Boolean = mutex.withLock {
        if (engine != null) {
            true
        } else {
            startLocked()
        }
    }

    suspend fun stop() = mutex.withLock {
        stopLocked(MeshSessionState.Stopped)
    }

    suspend fun sendDirect(destination: PeerId, payload: AppPayload): ByteArrayKey? {
        val activeEngine = engine ?: return null
        val bytes = AppPayloadCodec.encode(payload)
        val messageId = activeEngine.sendMessage(destination, bytes)
        recordDiagnostic("TX_DIRECT", "Queued direct packet ${messageId.toString().take(8)} -> ${destination.value.take(8)}")
        return messageId
    }

    suspend fun sendBroadcast(payload: AppPayload): ByteArrayKey? {
        val activeEngine = engine ?: return null
        val bytes = AppPayloadCodec.encode(payload)
        val messageId = activeEngine.sendBroadcast(bytes)
        recordDiagnostic("TX_BCAST", "Queued broadcast ${messageId.toString().take(8)} (${bytes.size}B)")
        return messageId
    }

    suspend fun sendControl(
        destination: PeerId,
        payload: AppPayload,
        ttl: Int = com.jss.bitchat.core.protocol.ProtocolLimits.INITIAL_TTL
    ): ByteArrayKey? {
        val activeEngine = engine ?: return null
        val bytes = AppPayloadCodec.encode(payload)
        return activeEngine.sendControl(destination, bytes, ttl)
    }

    fun openCallAudioServer(): BleL2capVoiceSocket.ServerHandle? {
        if (engine == null) return null
        return BleL2capVoiceSocket.openServer(context)
    }

    suspend fun connectCallAudioClient(peerId: PeerId, psm: Int): BluetoothSocket? {
        val dev = engine?.deviceForPeer(peerId) ?: return null
        return BleL2capVoiceSocket.connectClient(dev, psm)
    }

    private suspend fun startLocked(): Boolean {
        adapterMonitor.refresh()
        val precondition = BleCapabilities(context).evaluatePrecondition()
        if (precondition != null) {
            applyStartFailure(precondition)
            return false
        }

        _state.value = MeshSessionState.Starting

        val peerId = try {
            getOrCreateLocalPeerId()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _state.value = MeshSessionState.Failed(
                "Could not load local peer identity: " + (error.message ?: error.javaClass.simpleName)
            )
            return false
        }

        val newEngine = BleMeshEngine(
            context = context.applicationContext,
            identity = FixedLocalPeerIdentity(peerId)
        )

        return try {
            when (val result = withContext(Dispatchers.Default) { newEngine.startWithResult() }) {
                is BleStartResult.Started -> {
                    engine = newEngine
                    _state.value = MeshSessionState.Running(
                        localPeerId = peerId,
                        readyPeers = newEngine.readyPeers(),
                        canAdvertise = result.canAdvertise,
                        scanStarted = result.scanStarted
                    )
                    recordDiagnostic(
                        "ENGINE",
                        "Started (adv=${result.canAdvertise}, gatt=${result.serverReady}, scan=${result.scanStarted})"
                    )
                    attachEngineCollectors(newEngine)
                    true
                }

                else -> {
                    newEngine.stop()
                    applyStartFailure(result)
                    false
                }
            }
        } catch (error: CancellationException) {
            newEngine.stop()
            throw error
        } catch (error: Exception) {
            newEngine.stop()
            val msg = "BLE mesh start failed: " + (error.message ?: error.javaClass.simpleName)
            _state.value = MeshSessionState.Failed(msg)
            recordDiagnostic("ERROR", msg)
            false
        }
    }

    private fun attachEngineCollectors(activeEngine: BleMeshEngine) {
        linkJob = scope.launch {
            activeEngine.connectionManager.linkEvents.collect { event ->
                _linkEvents.tryEmit(event)
                val currentState = _state.value
                if (currentState is MeshSessionState.Running) {
                    _state.value = currentState.copy(readyPeers = activeEngine.readyPeers())
                }
                when (event) {
                    is LinkEvent.Connected ->
                        recordDiagnostic("LINK", "Connected peer ${event.peerId.value.take(8)}")
                    is LinkEvent.Disconnected ->
                        recordDiagnostic("LINK", "Disconnected ${event.peerId.value.take(8)}: ${event.reason ?: "closed"}")
                    is LinkEvent.Failed ->
                        recordDiagnostic("LINK_ERR", event.reason)
                }
            }
        }

        routerEventsJob = scope.launch {
            activeEngine.router.events.collect { event ->
                _meshEvents.tryEmit(event)
                when (event) {
                    is MeshEvent.MessageDelivered ->
                        recordDiagnostic("RX_DELIVERED", "Delivered ${event.messageId.toString().take(8)} from ${event.source.value.take(8)}")
                    is MeshEvent.EndToEndAckReceived ->
                        recordDiagnostic("ACK", "E2E ACK for ${event.messageId.toString().take(8)} from ${event.acknowledgedBy.value.take(8)}")
                    is MeshEvent.PacketRelayed ->
                        recordDiagnostic("RELAY", "Relayed ${event.packetType} to ${event.forwardedTo.size} peer(s)")
                    is MeshEvent.DuplicateDropped ->
                        recordDiagnostic("DUP", "Dropped duplicate ${event.packetId.toString().take(8)}")
                    is MeshEvent.TtlExpired ->
                        recordDiagnostic("TTL", "TTL expired for ${event.messageId.toString().take(8)}")
                    is MeshEvent.ForwardingQueueFull ->
                        recordDiagnostic("QUEUE", "Queue full for ${event.targetPeer.value.take(8)}")
                    is MeshEvent.LinkSendFailed ->
                        recordDiagnostic("HOP_FAIL", "Hop failed -> ${event.targetPeer.value.take(8)}: ${event.reason}")
                    is MeshEvent.PacketRejected ->
                        recordDiagnostic("REJECT", event.reason)
                    is MeshEvent.MessageDeliveryFailed ->
                        recordDiagnostic("TX_FAIL", "Delivery failed for ${event.messageId.toString().take(8)}: ${event.reason}")
                }
            }
        }

        scope.launch {
            activeEngine.connectionManager.advertiseState.collect { advState ->
                if (advState is com.jss.bitchat.core.bluetooth.BleAdvertiseState.Failed) {
                    val current = _state.value
                    if (current is MeshSessionState.Running) {
                        _state.value = current.copy(canAdvertise = false)
                    }
                    recordDiagnostic("ADV_FAIL", advState.reason)
                }
            }
        }

        discoveryJob = scope.launch {
            activeEngine.connectionManager.discoveredPeers.collect { peer ->
                val now = System.currentTimeMillis()
                val prev = lastScanLogMsByAddress[peer.address] ?: 0L
                if (now - prev >= SCAN_LOG_THROTTLE_MS) {
                    lastScanLogMsByAddress[peer.address] = now
                    recordDiagnostic("SCAN", "Discovered BLE ${peer.address} (RSSI ${peer.rssi} dBm)")
                }
            }
        }
    }

    private suspend fun handleBluetoothTurnedOff() = mutex.withLock {
        val current = _state.value
        if (engine != null || current is MeshSessionState.Starting || current is MeshSessionState.Running) {
            recordDiagnostic("BT_OFF", "System Bluetooth turned OFF; stopping mesh cleanly")
            stopLocked(
                MeshSessionState.BluetoothDisabled(
                    "Bluetooth was turned off. Turn Bluetooth back on to resume mesh discovery."
                )
            )
        }
    }

    private fun applyStartFailure(result: BleStartResult) {
        when (result) {
            is BleStartResult.MissingPermissions -> {
                _state.value = MeshSessionState.PermissionRequired(result.missing)
                recordDiagnostic("PERM", "Missing permissions: ${result.missing.joinToString()}")
            }
            is BleStartResult.BluetoothDisabled -> {
                _state.value = MeshSessionState.BluetoothDisabled(result.reason)
                recordDiagnostic("BT_OFF", result.reason)
            }
            is BleStartResult.LocationServicesDisabled -> {
                _state.value = MeshSessionState.LocationServicesDisabled(result.reason)
                recordDiagnostic("LOC_OFF", result.reason)
            }
            is BleStartResult.HardwareUnsupported -> {
                _state.value = MeshSessionState.Failed(result.reason)
                recordDiagnostic("UNSUPPORTED", result.reason)
            }
            is BleStartResult.StartupFailed -> {
                _state.value = MeshSessionState.Failed(result.reason)
                recordDiagnostic("START_FAIL", result.reason)
            }
            is BleStartResult.Started -> Unit
        }
    }

    private fun stopLocked(targetState: MeshSessionState) {
        linkJob?.cancel()
        linkJob = null
        routerEventsJob?.cancel()
        routerEventsJob = null
        discoveryJob?.cancel()
        discoveryJob = null
        engine?.stop()
        engine = null
        _state.value = targetState
    }

    private fun recordDiagnostic(category: String, summary: String) {
        val entry = MeshDiagnosticEntry(
            id = UUID.randomUUID().toString(),
            timestampEpochMs = System.currentTimeMillis(),
            category = category,
            summary = summary
        )
        _diagnostics.value = (listOf(entry) + _diagnostics.value).take(MAX_DIAGNOSTICS)
        runCatching { android.util.Log.d("JssMesh", "[$category] $summary") }
    }

    companion object {
        private const val MAX_DIAGNOSTICS = 80
        private const val SCAN_LOG_THROTTLE_MS = 30_000L
    }
}
