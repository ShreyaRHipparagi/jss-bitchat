package com.jss.bitchat.core.mesh

import com.jss.bitchat.core.protocol.PacketCodec
import com.jss.bitchat.core.protocol.PacketType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ControlPacketTest {

    private val local = PeerId("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")
    private val remote = PeerId("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb")

    private class FakeTransport(private val peers: Set<PeerId>) : PacketTransport {
        val sent = mutableListOf<Pair<PeerId, ByteArray>>()
        override val receivedFrames = MutableSharedFlow<ReceivedFrame>(extraBufferCapacity = 16)
        override val linkEvents = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 16)

        override suspend fun send(peerId: PeerId, frame: ByteArray): SendResult {
            sent += peerId to frame.copyOf()
            return SendResult.Accepted
        }

        override fun connectedPeers(): Set<PeerId> = peers
    }

    @Test
    fun `sendControl transmits unacked control packet with zero retries`() = runTest {
        val transport = FakeTransport(setOf(remote))
        val codec = PacketCodec()
        val router = MeshRouter(
            localPeerId = local,
            transport = transport,
            scope = this
        )
        router.start()
        val events = mutableListOf<MeshEvent>()
        val job = launch { router.events.collect { events.add(it) } }
        runCurrent()

        router.sendControl(remote, "voice-frame".toByteArray())
        runCurrent()

        assertEquals(1, transport.sent.size)
        val decoded = codec.decode(transport.sent.first().second)
        assertEquals(PacketType.CONTROL, decoded.packetType)
        assertEquals("voice-frame", decoded.payload.toString(Charsets.UTF_8))

        // Advancing time should never re-transmit control frames or fail with retry exhaustion
        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(1, transport.sent.size)
        assertTrue(events.none { it is MeshEvent.MessageDeliveryFailed })

        job.cancel()
        router.stop()
    }
}
