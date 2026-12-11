package com.jss.bitchat.core.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.SystemClock
import com.jss.bitchat.core.mesh.LinkEvent
import com.jss.bitchat.core.mesh.PeerId
import com.jss.bitchat.core.mesh.ReceivedFrame
import com.jss.bitchat.core.mesh.SendResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.coroutineContext

/**
 * Owns BLE links, the GATT client/server roles, handshakes, and ready-peer
 * bookkeeping. Higher layers only see PeerIds and complete frames.
 */
class BleConnectionManager(
    private val context: Context,
    val localHandshake: BleHandshake,
    externalScope: CoroutineScope? = null,
    private val scanner: BleScanner = BleScanner(context),
    private val advertiser: BleAdvertiser = BleAdvertiser(context),
    private val maxConnections: Int = 4,
    private val targetMtu: Int = 247,
    private val handshakeReadAttempts: Int = 4,
    private val handshakeRetryDelayMs: Long = 250L,
    private val reconnectBackoff: ReconnectBackoff = ReconnectBackoff(),
    private val duplicateCooldownMs: Long = 15_000L,
    private val timeProvider: () -> Long = { System.currentTimeMillis() },
    private val elapsedTimeProvider: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private val scope = externalScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ownsScope = externalScope == null

    private val _receivedFrames = MutableSharedFlow<ReceivedFrame>(extraBufferCapacity = 128)
    val receivedFrames: SharedFlow<ReceivedFrame> = _receivedFrames.asSharedFlow()

    private val _linkEvents = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 64)
    val linkEvents: SharedFlow<LinkEvent> = _linkEvents.asSharedFlow()

    private val lock = Any()
    private val centralLinksByAddress = HashMap<String, Link>()
    private val peripheralLinksByAddress = HashMap<String, Link>()
    private val linksByPeer = HashMap<PeerId, Link>()
    private val fragmenter = FrameFragmenter()

    private val reconnectAttempts = LinkedHashMap<String, Int>()
    private val nextReconnectAtMs = LinkedHashMap<String, Long>()
    private val recentDevices = LinkedHashMap<String, BluetoothDevice>()
    private val knownPeerByAddress = LinkedHashMap<String, PeerId>()
    private val duplicateCooldownUntilMs = LinkedHashMap<String, Long>()
    private val reconnectJobs = HashMap<String, Job>()

    val advertiseState: kotlinx.coroutines.flow.StateFlow<BleAdvertiseState>
        get() = advertiser.state

    val scanState: kotlinx.coroutines.flow.StateFlow<BleScanState>
        get() = scanner.state

    val discoveredPeers: SharedFlow<DiscoveredBlePeer>
        get() = scanner.discoveredPeers

    private var scanJob: Job? = null
    private var started = false

    private class Link(
        val address: String,
        val role: BleLinkRole,
        val session: BleLinkSession,
        val reassembler: FrameReassembler,
        @Volatile var client: BleGattClient?
    ) {
        val sendMutex = Mutex()
    }

    private val serverListener = object : BleGattServer.Listener {
        override fun onPeerConnected(address: String) {
            val existingPeripheral = synchronized(lock) { peripheralLinksByAddress[address] }
            if (existingPeripheral != null) {
                // Only reject genuine duplicate peripheral callbacks when no central link shares this ACL.
                val hasCentral = synchronized(lock) { centralLinksByAddress.containsKey(address) }
                if (!hasCentral) {
                    server.disconnect(address)
                }
                return
            }

            val link = Link(
                address = address,
                role = BleLinkRole.PERIPHERAL,
                session = BleLinkSession(
                    localHandshake = localHandshake,
                    role = BleLinkRole.PERIPHERAL,
                    remoteAddress = address
                ),
                reassembler = FrameReassembler(),
                client = null
            )
            link.session.onConnected()
            synchronized(lock) {
                if (peripheralLinksByAddress[address] == null) {
                    peripheralLinksByAddress[address] = link
                }
            }
        }

        override fun onPeerDisconnected(address: String) {
            // Only tear down the PERIPHERAL link; Android fires GattServer disconnects when
            // closing/resetting a shared ACL without meaning the CENTRAL client role failed.
            val link = synchronized(lock) { peripheralLinksByAddress[address] } ?: return
            handleLinkDown(link, "Peripheral disconnected")
        }

        override fun onMtuChanged(address: String, mtu: Int) {
            val link = synchronized(lock) { peripheralLinksByAddress[address] } ?: return
            link.session.onMtuChanged(mtu)
        }

        override fun onRxFrame(address: String, value: ByteArray) {
            val link = synchronized(lock) { peripheralLinksByAddress[address] } ?: return
            handleDataFragment(link, value)
        }

        override fun onControlFrame(address: String, value: ByteArray) {
            val link = synchronized(lock) { peripheralLinksByAddress[address] } ?: return
            handleIncomingControl(link, value)
        }

        override fun onControlRead(address: String): ByteArray? {
            val exists = synchronized(lock) {
                peripheralLinksByAddress.containsKey(address) || centralLinksByAddress.containsKey(address)
            }
            return if (exists) localHandshake.toByteArray() else null
        }

        override fun onNotificationSent(address: String, status: Int) {
            // Notification failures are per-frame and are surfaced through the
            // send result. A failed indication does not necessarily mean the
            // link is gone, so keep the link alive.
        }
    }

    private val server: BleGattServer = BleGattServer(context, serverListener)

    // ---------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------

    fun start(): Boolean = startWithResult() is BleStartResult.Started

    fun startWithResult(): BleStartResult {
        if (started) {
            return BleStartResult.Started(
                canAdvertise = advertiser.state.value is BleAdvertiseState.Advertising ||
                    advertiser.state.value is BleAdvertiseState.Starting,
                serverReady = true,
                scanStarted = scanner.state.value is BleScanState.Scanning
            )
        }

        val preconditionFailure = BleCapabilities(context).evaluatePrecondition()
        if (preconditionFailure != null) {
            val reason = when (preconditionFailure) {
                is BleStartResult.MissingPermissions -> "Missing BLE runtime permissions"
                is BleStartResult.BluetoothDisabled -> preconditionFailure.reason
                is BleStartResult.LocationServicesDisabled -> preconditionFailure.reason
                is BleStartResult.HardwareUnsupported -> preconditionFailure.reason
                is BleStartResult.StartupFailed -> preconditionFailure.reason
                is BleStartResult.Started -> ""
            }
            _linkEvents.tryEmit(LinkEvent.Failed(null, reason))
            return preconditionFailure
        }

        started = true

        synchronized(lock) {
            reconnectAttempts.clear()
            nextReconnectAtMs.clear()
            recentDevices.clear()
            knownPeerByAddress.clear()
            duplicateCooldownUntilMs.clear()
        }

        val serverReady = server.open()
        if (!serverReady) {
            _linkEvents.tryEmit(LinkEvent.Failed(null, "GATT server unavailable"))
        }

        val advertiseStarted = advertiser.startAdvertising()

        scanJob = scope.launch {
            scanner.discoveredPeers.collect { peer ->
                maybeConnect(peer)
            }
        }
        val scanOk = scanner.startScanning()

        if (!serverReady && !scanOk) {
            // Roll back partial state so future retries start from a clean slate.
            stop()
            val scanReason = (scanner.state.value as? BleScanState.Failed)?.reason
            val advReason = (advertiser.state.value as? BleAdvertiseState.Failed)?.reason
            val detail = listOfNotNull(scanReason, advReason)
                .distinct()
                .joinToString("; ")
                .ifBlank { "GATT server and BLE scanner could not start." }
            return BleStartResult.StartupFailed(detail)
        }

        return BleStartResult.Started(
            canAdvertise = advertiseStarted,
            serverReady = serverReady,
            scanStarted = scanOk
        )
    }

    fun stop() {
        if (!started) return
        started = false

        scanJob?.cancel()
        scanJob = null
        scanner.stopScanning()
        advertiser.stopAdvertising()

        val jobs = synchronized(lock) {
            val active = reconnectJobs.values.toList()
            reconnectJobs.clear()
            active
        }
        jobs.forEach { it.cancel() }

        val links = synchronized(lock) {
            centralLinksByAddress.values.toList() + peripheralLinksByAddress.values.toList()
        }
        for (link in links) {
            closeLinkResources(link)
        }
        synchronized(lock) {
            centralLinksByAddress.clear()
            peripheralLinksByAddress.clear()
            linksByPeer.clear()
            reconnectAttempts.clear()
            nextReconnectAtMs.clear()
            recentDevices.clear()
            knownPeerByAddress.clear()
            duplicateCooldownUntilMs.clear()
        }
        server.close()

        if (ownsScope) {
            scope.cancel()
        }
    }

    fun readyPeers(): Set<PeerId> {
        return synchronized(lock) {
            linksByPeer.filterValues { it.session.isReady }.keys.toSet()
        }
    }

    fun deviceForPeer(peerId: PeerId): BluetoothDevice? {
        return synchronized(lock) {
            val link = linksByPeer[peerId]
            val clientDevice = link?.client?.connectedDevice()
            val serverDevice = link?.let { server.deviceForAddress(it.address) }
            val recent = link?.let { recentDevices[it.address] }
            clientDevice ?: serverDevice ?: recent
        }
    }

    // ---------------------------------------------------------------------
    // Central/client bring-up
    // ---------------------------------------------------------------------

    private fun maybeConnect(peer: DiscoveredBlePeer) {
        val device = peer.bluetoothDevice ?: return
        val address = peer.address
        synchronized(lock) {
            recentDevices[address] = device
            trimBackoffState()
        }
        if (!canAttemptConnection(address)) return
        startCentralConnection(address, device)
    }

    private fun preferredRoleFor(peerId: PeerId): BleLinkRole {
        return if (localHandshake.peerId.value < peerId.value) {
            BleLinkRole.CENTRAL
        } else {
            BleLinkRole.PERIPHERAL
        }
    }

    private fun canAttemptConnection(address: String): Boolean = synchronized(lock) {
        if (!started) return@synchronized false
        if (centralLinksByAddress.containsKey(address)) return@synchronized false
        if (totalActiveAddressesLocked() >= maxConnections) return@synchronized false
        val now = elapsedTimeProvider()
        val duplicateUntil = duplicateCooldownUntilMs[address]
        if (duplicateUntil != null && now < duplicateUntil) return@synchronized false
        val knownPeer = knownPeerByAddress[address]
        if (knownPeer != null) {
            val activeLink = linksByPeer[knownPeer]
            if (activeLink != null && activeLink.session.isReady &&
                activeLink.role == preferredRoleFor(knownPeer)
            ) {
                return@synchronized false
            }
        }
        val nextAt = nextReconnectAtMs[address] ?: return@synchronized true
        now >= nextAt
    }

    private fun totalActiveAddressesLocked(): Int {
        return (centralLinksByAddress.keys + peripheralLinksByAddress.keys).size
    }

    private fun startCentralConnection(address: String, device: BluetoothDevice) {
        val session = BleLinkSession(
            localHandshake = localHandshake,
            role = BleLinkRole.CENTRAL,
            remoteAddress = address
        )
        session.markConnecting()

        val link = Link(
            address = address,
            role = BleLinkRole.CENTRAL,
            session = session,
            reassembler = FrameReassembler(),
            client = null
        )
        synchronized(lock) {
            if (!started || centralLinksByAddress.containsKey(address)) return
            if (totalActiveAddressesLocked() >= maxConnections) return
            centralLinksByAddress[address] = link
        }

        val client = BleGattClient(context, clientListener(link))
        link.client = client
        if (!client.connect(device)) {
            failLink(link, "connectGatt failed for $address")
        }
    }

    private fun clientListener(link: Link): BleGattClient.Listener {
        return object : BleGattClient.Listener {
            override fun onConnected() {
                link.session.onConnected()
                scope.launch {
                    bringUpCentral(link)
                }
            }

            override fun onDisconnected(status: Int) {
                handleLinkDown(link, "GATT disconnected (status=$status)")
            }

            override fun onMtuChanged(mtu: Int) {
                link.session.onMtuChanged(mtu)
            }

            override fun onRxFrame(value: ByteArray) {
                handleDataFragment(link, value)
            }

            override fun onControlFrame(value: ByteArray) {
                handleIncomingControl(link, value)
            }
        }
    }

    private suspend fun bringUpCentral(link: Link) {
        if (!isCurrentLink(link)) return
        val client = link.client ?: run {
            failLink(link, "GATT client missing")
            return
        }

        val discovery = client.discoverServices()
        if (discovery !is GattOpResult.Success) {
            failLink(link, "Service discovery failed: ${describe(discovery)}")
            return
        }
        if (!isCurrentLink(link)) return

        if (!client.verifyService()) {
            failLink(link, "Required service/characteristics missing")
            return
        }

        val mtuResult = client.requestMtu(targetMtu)
        val mtu = when (mtuResult) {
            is GattOpResult.Success -> mtuResult.mtu ?: client.mtu
            else -> client.mtu
        }
        link.session.onMtuChanged(mtu)
        if (mtu < BleLinkSession.MIN_HANDSHAKE_MTU) {
            failLink(
                link,
                "Negotiated MTU $mtu is below required ${BleLinkSession.MIN_HANDSHAKE_MTU}"
            )
            return
        }
        if (!isCurrentLink(link)) return

        val notifications = client.enableNotifications()
        if (notifications !is GattOpResult.Success) {
            failLink(link, "Notification setup failed: ${describe(notifications)}")
            return
        }
        if (!isCurrentLink(link)) return

        val localBytes = link.session.beginHandshake().getOrElse { error ->
            failLink(link, error.message ?: "Handshake start failed")
            return
        }

        val write = client.writeControl(localBytes)
        if (write !is GattOpResult.Success) {
            failLink(link, "Handshake write failed: ${describe(write)}")
            return
        }

        var remoteBytes: ByteArray? = null
        for (attempt in 0 until handshakeReadAttempts) {
            if (link.session.isReady) return
            val read = client.readControl()
            if (read is GattOpResult.Success) {
                val value = read.value
                if (value != null && value.size == BleHandshake.WIRE_SIZE_BYTES) {
                    remoteBytes = value
                    break
                }
            }
            if (attempt < handshakeReadAttempts - 1) {
                delay(handshakeRetryDelayMs)
            }
        }

        if (remoteBytes == null) {
            failLink(link, "Remote handshake was not available")
            return
        }
        completeHandshake(link, remoteBytes)
    }

    // ---------------------------------------------------------------------
    // Handshake and data
    // ---------------------------------------------------------------------

    private fun handleIncomingControl(link: Link, bytes: ByteArray) {
        if (link.session.isReady) return
        // Receiving a full 27-byte handshake proves the link can carry at least
        // MTU 30, even if the server's onMtuChanged callback is delivered late.
        if (bytes.size == BleHandshake.WIRE_SIZE_BYTES &&
            link.session.mtu < BleLinkSession.MIN_HANDSHAKE_MTU
        ) {
            link.session.onMtuChanged(BleLinkSession.MIN_HANDSHAKE_MTU)
        }
        completeHandshake(link, bytes)
    }

    private fun completeHandshake(link: Link, bytes: ByteArray) {
        if (link.session.isReady) return
        when (val result = link.session.onRemoteHandshake(bytes)) {
            is HandshakeNegotiationResult.Compatible -> {
                registerReadyLink(link, result.remotePeerId)
            }

            is HandshakeNegotiationResult.Incompatible -> {
                failLink(link, result.reason)
            }
        }
    }

    private fun registerReadyLink(link: Link, peerId: PeerId) {
        var closeNewLink = false
        var replacedLink: Link? = null

        synchronized(lock) {
            knownPeerByAddress[link.address] = peerId
            val existing = linksByPeer[peerId]
            if (existing != null && existing !== link) {
                val preferredRole = preferredRoleFor(peerId)
                when {
                    existing.role == preferredRole -> closeNewLink = true
                    link.role == preferredRole -> {
                        replacedLink = existing
                        linksByPeer[peerId] = link
                    }
                    else -> closeNewLink = true
                }
            } else {
                linksByPeer[peerId] = link
            }
            if (closeNewLink) {
                duplicateCooldownUntilMs[link.address] = elapsedTimeProvider() + duplicateCooldownMs
            }
            trimBackoffState()
        }

        if (closeNewLink) {
            val sharesAddress = synchronized(lock) {
                centralLinksByAddress.containsKey(link.address) && link.role == BleLinkRole.PERIPHERAL
            }
            if (sharesAddress) {
                detachLink(link)
            } else {
                failLink(link, "Duplicate link to $peerId", trackFailure = false, allowReconnect = false)
            }
            return
        }
        replacedLink?.let { old ->
            val sharesAddress = synchronized(lock) {
                old.address == link.address && old.role == BleLinkRole.PERIPHERAL && link.role == BleLinkRole.CENTRAL
            }
            if (sharesAddress) {
                detachLink(old)
            } else {
                failLink(old, "Replaced by preferred link to $peerId", allowReconnect = false)
            }
        }

        onLinkReady(link.address)
        _linkEvents.tryEmit(LinkEvent.Connected(peerId))
    }

    private fun handleDataFragment(link: Link, bytes: ByteArray) {
        if (!link.session.isReady) return
        val peerId = link.session.remotePeerId ?: return

        when (val result = link.reassembler.onFragmentReceived(peerId, bytes)) {
            is ReassemblyResult.Complete -> {
                _receivedFrames.tryEmit(
                    ReceivedFrame(
                        from = peerId,
                        bytes = result.frame,
                        receivedAtEpochMs = timeProvider()
                    )
                )
            }

            is ReassemblyResult.Rejected -> {
                // Malformed fragments are dropped. They must not tear down an
                // otherwise healthy link.
            }

            is ReassemblyResult.DuplicateFragment,
            is ReassemblyResult.Incomplete -> {
                // Nothing to deliver yet.
            }
        }
    }

    suspend fun send(peerId: PeerId, frame: ByteArray): SendResult {
        val link = synchronized(lock) { linksByPeer[peerId] }
            ?: return SendResult.Rejected("Peer $peerId is not READY")
        if (!link.session.isReady) {
            return SendResult.Rejected("Peer $peerId is not READY")
        }

        return link.sendMutex.withLock {
            val fragments = try {
                fragmenter.fragment(
                    logicalFrame = frame,
                    usableAttPayloadBytes = link.session.usableAttPayloadBytes()
                )
            } catch (e: IllegalArgumentException) {
                return@withLock SendResult.Rejected(e.message ?: "Frame fragmentation failed")
            }

            for (fragment in fragments) {
                val result = when (link.role) {
                    BleLinkRole.CENTRAL -> {
                        link.client?.writeRx(fragment)
                            ?: GattOpResult.Failure(-1, "GATT client missing")
                    }

                    BleLinkRole.PERIPHERAL -> {
                        server.sendTx(link.address, fragment)
                    }
                }

                if (result !is GattOpResult.Success) {
                    return@withLock SendResult.Rejected(
                        "Write to $peerId failed: ${describe(result)}"
                    )
                }
            }

            SendResult.Accepted
        }
    }

    // ---------------------------------------------------------------------
    // Cleanup
    // ---------------------------------------------------------------------

    private fun handleLinkDown(link: Link, reason: String) {
        val wasReady = link.session.isReady
        link.session.onDisconnected(reason)
        val peerId = link.session.remotePeerId
        val wasTracked = detachLink(link)
        closeLinkResources(link)
        if (wasTracked && started) {
            if (wasReady && link.role == BleLinkRole.CENTRAL) {
                scheduleReconnect(link.address)
            } else {
                noteFailure(link.address)
            }
        }
        if (wasTracked && peerId != null) {
            _linkEvents.tryEmit(LinkEvent.Disconnected(peerId, reason))
        }
    }

    private fun failLink(
        link: Link,
        reason: String,
        trackFailure: Boolean = true,
        allowReconnect: Boolean = true
    ) {
        val wasReady = link.session.isReady
        link.session.fail(reason)
        val peerId = link.session.remotePeerId
        val wasTracked = detachLink(link)
        closeLinkResources(link)
        if (wasTracked && trackFailure && started) {
            if (allowReconnect && wasReady && link.role == BleLinkRole.CENTRAL) {
                scheduleReconnect(link.address)
            } else {
                noteFailure(link.address)
            }
        }
        if (wasTracked) {
            _linkEvents.tryEmit(LinkEvent.Failed(peerId, reason))
        }
    }

    /**
     * Records a failed attempt for [address] and returns the next allowed
     * attempt time on the elapsed-realtime clock.
     */
    private fun noteFailure(address: String): Long {
        return synchronized(lock) {
            val attempt = (reconnectAttempts[address] ?: 0) + 1
            reconnectAttempts[address] = attempt
            val nextAt = elapsedTimeProvider() + reconnectBackoff.delayForAttempt(attempt)
            nextReconnectAtMs[address] = nextAt
            trimBackoffState()
            nextAt
        }
    }

    /**
     * Schedules one delayed central reconnect attempt for a link that was
     * previously READY. Scan-driven attempts remain gated by the same backoff.
     */
    private fun scheduleReconnect(address: String) {
        if (!synchronized(lock) { started }) return
        val nextAt = noteFailure(address)
        val device = synchronized(lock) { recentDevices[address] } ?: return
        val delayMs = (nextAt - elapsedTimeProvider()).coerceAtLeast(1L)

        val job = scope.launch {
            delay(delayMs)
            if (!synchronized(lock) { started }) return@launch
            val currentJob = coroutineContext[Job]
            synchronized(lock) {
                if (reconnectJobs[address] === currentJob) {
                    reconnectJobs.remove(address)
                }
            }
            if (canAttemptConnection(address)) {
                startCentralConnection(address, device)
            }
        }

        synchronized(lock) {
            reconnectJobs.remove(address)?.cancel()
            reconnectJobs[address] = job
        }
        job.invokeOnCompletion {
            synchronized(lock) {
                if (reconnectJobs[address] === job) {
                    reconnectJobs.remove(address)
                }
            }
        }
    }

    private fun onLinkReady(address: String) {
        val job = synchronized(lock) {
            reconnectAttempts.remove(address)
            nextReconnectAtMs.remove(address)
            duplicateCooldownUntilMs.remove(address)
            reconnectJobs.remove(address)
        }
        job?.cancel()
    }

    /**
     * Bounds backoff bookkeeping so rotating BLE addresses cannot grow memory
     * without bound. Caller must hold [lock].
     */
    private fun trimBackoffState() {
        while (reconnectAttempts.size > MAX_TRACKED_RECONNECTS) {
            val oldest = reconnectAttempts.keys.firstOrNull() ?: break
            reconnectAttempts.remove(oldest)
            nextReconnectAtMs.remove(oldest)
            recentDevices.remove(oldest)
            reconnectJobs.remove(oldest)?.cancel()
        }
        while (nextReconnectAtMs.size > MAX_TRACKED_RECONNECTS) {
            val oldest = nextReconnectAtMs.keys.firstOrNull() ?: break
            nextReconnectAtMs.remove(oldest)
        }
        while (recentDevices.size > MAX_TRACKED_RECONNECTS) {
            val oldest = recentDevices.keys.firstOrNull() ?: break
            recentDevices.remove(oldest)
        }
        while (knownPeerByAddress.size > MAX_TRACKED_RECONNECTS) {
            val oldest = knownPeerByAddress.keys.firstOrNull() ?: break
            knownPeerByAddress.remove(oldest)
        }
        while (duplicateCooldownUntilMs.size > MAX_TRACKED_RECONNECTS) {
            val oldest = duplicateCooldownUntilMs.keys.firstOrNull() ?: break
            duplicateCooldownUntilMs.remove(oldest)
        }
    }

    private fun detachLink(link: Link): Boolean {
        synchronized(lock) {
            val map = when (link.role) {
                BleLinkRole.CENTRAL -> centralLinksByAddress
                BleLinkRole.PERIPHERAL -> peripheralLinksByAddress
            }
            val wasTracked = map[link.address] === link
            if (wasTracked) {
                map.remove(link.address)
            }
            val peerId = link.session.remotePeerId
            if (peerId != null && linksByPeer[peerId] === link) {
                linksByPeer.remove(peerId)
                // Allow immediate reconnection to any known address once the active link drops.
                val iter = duplicateCooldownUntilMs.keys.iterator()
                while (iter.hasNext()) {
                    val addr = iter.next()
                    if (knownPeerByAddress[addr] == peerId) {
                        iter.remove()
                    }
                }
            }
            return wasTracked
        }
    }

    private fun closeLinkResources(link: Link) {
        link.client?.close()
        if (link.role == BleLinkRole.PERIPHERAL) {
            // Never cancel the GATT server ACL while an active CENTRAL link uses the same MAC address.
            val centralStillActive = synchronized(lock) { centralLinksByAddress.containsKey(link.address) }
            if (!centralStillActive) {
                server.disconnect(link.address)
            }
        }
    }

    private fun isCurrentLink(link: Link): Boolean {
        return synchronized(lock) {
            when (link.role) {
                BleLinkRole.CENTRAL -> centralLinksByAddress[link.address] === link
                BleLinkRole.PERIPHERAL -> peripheralLinksByAddress[link.address] === link
            }
        }
    }

    private fun describe(result: GattOpResult): String {
        return when (result) {
            is GattOpResult.Success -> "success"
            is GattOpResult.Failure -> "failure(status=${result.status}, ${result.reason})"
            is GattOpResult.Timeout -> "timeout(${result.opType})"
            is GattOpResult.Cancelled -> "cancelled(${result.reason})"
        }
    }

    companion object {
        private const val MAX_TRACKED_RECONNECTS = 128

        /**
         * Convenience factory for the common case where the app supplies a
         * local identity rather than constructing a BleHandshake directly.
         */
        fun create(
            context: Context,
            identity: com.jss.bitchat.core.identity.LocalPeerIdentity,
            scope: CoroutineScope? = null
        ): BleConnectionManager {
            return BleConnectionManager(
                context = context,
                localHandshake = BleHandshake(peerId = identity.peerId),
                externalScope = scope
            )
        }
    }
}
