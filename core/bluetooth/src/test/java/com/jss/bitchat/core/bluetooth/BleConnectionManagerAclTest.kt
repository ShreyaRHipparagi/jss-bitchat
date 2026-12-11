package com.jss.bitchat.core.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.jss.bitchat.core.mesh.PeerId
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Test

class BleConnectionManagerAclTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private lateinit var context: Context
    private lateinit var scanner: BleScanner
    private lateinit var advertiser: BleAdvertiser

    @Before
    fun setUp() {
        context = mockk(relaxed = true)
        scanner = mockk(relaxed = true)
        advertiser = mockk(relaxed = true)
        every { scanner.discoveredPeers } returns MutableSharedFlow()
        every { scanner.state } returns MutableStateFlow(BleScanState.Idle)
        every { advertiser.state } returns MutableStateFlow(BleAdvertiseState.Idle)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `server disconnect callback does not tear down active central link on same address`() {
        val local = BleHandshake(peerId = PeerId("11111111111111111111111111111111"))
        val manager = BleConnectionManager(
            context = context,
            localHandshake = local,
            externalScope = scope,
            scanner = scanner,
            advertiser = advertiser
        )

        // Reflect serverListener and centralLinksByAddress to simulate Android firing
        // GattServer.onConnectionStateChange for the same MAC owned by a CENTRAL client.
        val centralMapField = BleConnectionManager::class.java.getDeclaredField("centralLinksByAddress")
        centralMapField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val centralMap = centralMapField.get(manager) as MutableMap<String, Any>

        val linkClass = Class.forName("com.jss.bitchat.core.bluetooth.BleConnectionManager\$Link")
        val linkCtor = linkClass.getDeclaredConstructor(
            String::class.java,
            BleLinkRole::class.java,
            BleLinkSession::class.java,
            FrameReassembler::class.java,
            BleGattClient::class.java
        )
        linkCtor.isAccessible = true
        val centralSession = BleLinkSession(local, BleLinkRole.CENTRAL, "AA:BB:CC:DD:EE:FF")
        centralSession.markConnecting()
        val mockClient = mockk<BleGattClient>(relaxed = true)
        val centralLink = linkCtor.newInstance(
            "AA:BB:CC:DD:EE:FF",
            BleLinkRole.CENTRAL,
            centralSession,
            FrameReassembler(),
            mockClient
        )
        centralMap["AA:BB:CC:DD:EE:FF"] = centralLink

        val serverField = BleConnectionManager::class.java.getDeclaredField("server")
        serverField.isAccessible = true
        val mockServer = mockk<BleGattServer>(relaxed = true)
        serverField.set(manager, mockServer)

        val listenerField = BleConnectionManager::class.java.getDeclaredField("serverListener")
        listenerField.isAccessible = true
        val serverListener = listenerField.get(manager) as BleGattServer.Listener

        // Simulate Android GattServer firing connected + disconnected on the same MAC
        serverListener.onPeerConnected("AA:BB:CC:DD:EE:FF")
        serverListener.onPeerDisconnected("AA:BB:CC:DD:EE:FF")

        // The CENTRAL client link must remain intact and GattServer.disconnect must NOT fire.
        assertThat(centralMap.containsKey("AA:BB:CC:DD:EE:FF")).isTrue()
        verify(exactly = 0) { mockServer.disconnect("AA:BB:CC:DD:EE:FF") }
        verify(exactly = 0) { mockClient.close() }
    }

    @Test
    fun `duplicate central connection suppresses rapid retries until preferred link drops`() {
        val local = BleHandshake(peerId = PeerId("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"))
        val remotePeer = PeerId("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")
        val remoteHandshake = BleHandshake(peerId = remotePeer)
        var nowMs = 1_000L

        val manager = BleConnectionManager(
            context = context,
            localHandshake = local,
            externalScope = scope,
            scanner = scanner,
            advertiser = advertiser,
            duplicateCooldownMs = 15_000L,
            elapsedTimeProvider = { nowMs }
        )

        val startedField = BleConnectionManager::class.java.getDeclaredField("started")
        startedField.isAccessible = true
        startedField.setBoolean(manager, true)

        val serverField = BleConnectionManager::class.java.getDeclaredField("server")
        serverField.isAccessible = true
        serverField.set(manager, mockk<BleGattServer>(relaxed = true))

        val listenerField = BleConnectionManager::class.java.getDeclaredField("serverListener")
        listenerField.isAccessible = true
        val serverListener = listenerField.get(manager) as BleGattServer.Listener

        // Remote peer ("aaaa..." < "bbbb...") connects as CENTRAL -> local prefers PERIPHERAL.
        val peripheralAddr = "11:22:33:44:55:66"
        serverListener.onPeerConnected(peripheralAddr)
        serverListener.onMtuChanged(peripheralAddr, 517)
        serverListener.onControlFrame(peripheralAddr, remoteHandshake.toByteArray())
        assertThat(manager.readyPeers()).containsExactly(remotePeer)

        // Simulate duplicate CENTRAL connect on rotated scan MAC failing in registerReadyLink
        val linkClass = Class.forName("com.jss.bitchat.core.bluetooth.BleConnectionManager\$Link")
        val linkCtor = linkClass.getDeclaredConstructor(
            String::class.java,
            BleLinkRole::class.java,
            BleLinkSession::class.java,
            FrameReassembler::class.java,
            BleGattClient::class.java
        )
        linkCtor.isAccessible = true
        val scanAddr = "66:55:44:33:22:11"
        val dupSession = BleLinkSession(local, BleLinkRole.CENTRAL, scanAddr).apply {
            markConnecting()
            onConnected()
            onMtuChanged(247)
            onRemoteHandshake(remoteHandshake.toByteArray())
        }
        val dupLink = linkCtor.newInstance(
            scanAddr,
            BleLinkRole.CENTRAL,
            dupSession,
            FrameReassembler(),
            mockk<BleGattClient>(relaxed = true)
        )
        val regMethod = BleConnectionManager::class.java.getDeclaredMethod(
            "registerReadyLink",
            linkClass,
            PeerId::class.java
        )
        regMethod.isAccessible = true
        regMethod.invoke(manager, dupLink, remotePeer)

        val canAttemptMethod = BleConnectionManager::class.java.getDeclaredMethod(
            "canAttemptConnection",
            String::class.java
        )
        canAttemptMethod.isAccessible = true

        // Even after duplicateCooldownMs passes, active preferred link suppresses duplicate central connects
        nowMs += 60_000L
        assertThat(canAttemptMethod.invoke(manager, scanAddr) as Boolean).isFalse()

        // Once the active PERIPHERAL link drops, reconnection to the scan MAC becomes eligible again
        serverListener.onPeerDisconnected(peripheralAddr)
        assertThat(manager.readyPeers()).isEmpty()
        assertThat(canAttemptMethod.invoke(manager, scanAddr) as Boolean).isTrue()
    }
}
