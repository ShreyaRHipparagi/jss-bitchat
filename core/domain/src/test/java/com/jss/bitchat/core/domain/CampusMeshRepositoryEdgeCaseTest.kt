package com.jss.bitchat.core.domain

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.jss.bitchat.core.database.LocalUserProfile
import com.jss.bitchat.core.database.UserProfileStore
import com.jss.bitchat.core.database.dao.AnnouncementDao
import com.jss.bitchat.core.database.dao.ConversationDao
import com.jss.bitchat.core.database.dao.FileTransferDao
import com.jss.bitchat.core.database.dao.MessageDao
import com.jss.bitchat.core.database.dao.PeerDao
import com.jss.bitchat.core.database.dao.SharedNoteDao
import com.jss.bitchat.core.database.entity.AnnouncementEntity
import com.jss.bitchat.core.database.entity.ConversationEntity
import com.jss.bitchat.core.database.entity.FileTransferEntity
import com.jss.bitchat.core.database.entity.MessageEntity
import com.jss.bitchat.core.database.entity.PeerEntity
import com.jss.bitchat.core.database.entity.SharedNoteEntity
import com.jss.bitchat.core.domain.model.DeliveryStatus
import com.jss.bitchat.core.domain.model.TransferStatus
import com.jss.bitchat.core.domain.repository.CampusMeshRepository
import com.jss.bitchat.core.domain.service.MeshSessionController
import com.jss.bitchat.core.domain.service.MeshSessionState
import com.jss.bitchat.core.mesh.ByteArrayKey
import com.jss.bitchat.core.mesh.LinkEvent
import com.jss.bitchat.core.mesh.MeshEvent
import com.jss.bitchat.core.mesh.PeerId
import com.jss.bitchat.core.protocol.AppPayload
import com.jss.bitchat.core.protocol.AppPayloadCodec
import com.jss.bitchat.core.protocol.MeshPacket
import com.jss.bitchat.core.protocol.PacketIdGenerator
import com.jss.bitchat.core.protocol.PacketType
import com.jss.bitchat.core.protocol.ProtocolLimits
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

class CampusMeshRepositoryEdgeCaseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var userProfileStore: UserProfileStore
    private lateinit var mockContext: Context
    private lateinit var sessionController: MeshSessionController

    private val meshStateFlow = MutableStateFlow<MeshSessionState>(MeshSessionState.Stopped)
    private val btEnabledFlow = MutableStateFlow(true)
    private val localPeerFlow = MutableStateFlow<PeerId?>(PeerId("11111111111111111111111111111111"))
    private val meshEventsFlow = MutableSharedFlow<MeshEvent>(extraBufferCapacity = 32)
    private val linkEventsFlow = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 32)

    private lateinit var peerDao: FakePeerDao
    private lateinit var conversationDao: FakeConversationDao
    private lateinit var messageDao: FakeMessageDao
    private lateinit var announcementDao: FakeAnnouncementDao
    private lateinit var sharedNoteDao: FakeSharedNoteDao
    private lateinit var fileTransferDao: FakeFileTransferDao

    private lateinit var repository: CampusMeshRepository

    private val remotePeerId = PeerId("22222222222222222222222222222222")

    private fun deliveredPayload(payload: AppPayload): MeshEvent.MessageDelivered {
        val id = PacketIdGenerator().generateId()
        return MeshEvent.MessageDelivered(
            messageId = ByteArrayKey(id),
            source = remotePeerId,
            packet = MeshPacket(
                protocolVersion = ProtocolLimits.PROTOCOL_VERSION,
                packetId = id,
                messageId = id,
                sourceId = remotePeerId.toByteArray(),
                destinationId = localPeerFlow.value!!.toByteArray(),
                packetType = PacketType.DATA,
                ttl = ProtocolLimits.INITIAL_TTL,
                sequenceNumber = 1L,
                payload = AppPayloadCodec.encode(payload)
            )
        )
    }

    @Before
    fun setUp(): Unit = runBlocking {
        storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        userProfileStore = UserProfileStore(
            PreferenceDataStoreFactory.create(
                scope = storeScope,
                produceFile = { File(tempFolder.root, "profile.preferences_pb") }
            )
        )
        userProfileStore.markSampleSeeded()
        userProfileStore.updateProfile("Shreya Test", "ISE", "CR")

        mockContext = mockk(relaxed = true)
        every { mockContext.filesDir } returns tempFolder.root

        sessionController = mockk(relaxed = true)
        every { sessionController.state } returns meshStateFlow
        every { sessionController.isBluetoothEnabled } returns btEnabledFlow
        every { sessionController.localPeerId } returns localPeerFlow
        every { sessionController.meshEvents } returns meshEventsFlow
        every { sessionController.linkEvents } returns linkEventsFlow
        every { sessionController.diagnostics } returns MutableStateFlow(emptyList())
        coEvery { sessionController.getOrCreateLocalPeerId() } returns localPeerFlow.value!!

        peerDao = FakePeerDao()
        conversationDao = FakeConversationDao()
        messageDao = FakeMessageDao()
        announcementDao = FakeAnnouncementDao()
        sharedNoteDao = FakeSharedNoteDao()
        fileTransferDao = FakeFileTransferDao()

        repository = CampusMeshRepository(
            context = mockContext,
            sessionController = sessionController,
            userProfileStore = userProfileStore,
            peerDao = peerDao,
            conversationDao = conversationDao,
            messageDao = messageDao,
            announcementDao = announcementDao,
            sharedNoteDao = sharedNoteDao,
            fileTransferDao = fileTransferDao
        )
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun `empty and oversized messages, announcements, and notes fail cleanly`(): Unit = runBlocking {
        val convId = repository.createGroupConversation("Test Room", "ISE")

        assertThat(repository.sendMessage(convId, "   ").isFailure).isTrue()
        assertThat(
            repository.sendMessage(convId, "X".repeat(ProtocolLimits.DEFAULT_MAX_PAYLOAD_SIZE_BYTES)).isFailure
        ).isTrue()

        assertThat(repository.publishAnnouncement("Department", "", "Body").isFailure).isTrue()
        assertThat(
            repository.publishAnnouncement(
                "Department",
                "Big",
                "Y".repeat(ProtocolLimits.DEFAULT_MAX_PAYLOAD_SIZE_BYTES)
            ).isFailure
        ).isTrue()

        assertThat(repository.publishSharedNote("ISE / CS", "Title", "Desc", "").isFailure).isTrue()
        assertThat(
            repository.publishSharedNote(
                "ISE / CS",
                "Big Note",
                "Desc",
                "Z".repeat(ProtocolLimits.DEFAULT_MAX_PAYLOAD_SIZE_BYTES)
            ).isFailure
        ).isTrue()
    }

    @Test
    fun `delivery status advances QUEUED to RELAYED to DELIVERED and never downgrades`(): Unit = runBlocking {
        val convId = CampusMeshRepository.directConversationId(remotePeerId.value)
        conversationDao.upsert(
            ConversationEntity(
                id = convId,
                title = "Peer",
                subtitle = "ISE",
                isGroup = false,
                peerId = remotePeerId.value,
                memberCount = 2,
                unreadCount = 0,
                lastMessagePreview = "",
                relaySummary = "BLE",
                lastActivityEpochMs = 1L
            )
        )

        val meshMsgId = ByteArrayKey(PacketIdGenerator().generateId())
        meshStateFlow.value = MeshSessionState.Running(localPeerFlow.value!!, setOf(remotePeerId))
        coEvery { sessionController.sendDirect(remotePeerId, any()) } returns meshMsgId

        val sendRes = repository.sendMessage(convId, "Hello over mesh")
        assertThat(sendRes.isSuccess).isTrue()

        val initial = repository.observeMessages(convId).first()
        assertThat(initial).hasSize(1)
        assertThat(initial.first().deliveryStatus).isEqualTo(DeliveryStatus.QUEUED)

        // Relay event updates QUEUED -> RELAYED
        meshEventsFlow.emit(
            MeshEvent.PacketRelayed(
                packetId = ByteArrayKey(PacketIdGenerator().generateId()),
                messageId = meshMsgId,
                packetType = PacketType.DATA,
                destination = remotePeerId,
                forwardedTo = setOf(remotePeerId)
            )
        )
        delay(80)
        assertThat(repository.observeMessages(convId).first().first().deliveryStatus)
            .isEqualTo(DeliveryStatus.RELAYED)

        // End-to-end ACK updates RELAYED -> DELIVERED
        meshEventsFlow.emit(MeshEvent.EndToEndAckReceived(meshMsgId, remotePeerId))
        delay(80)
        assertThat(repository.observeMessages(convId).first().first().deliveryStatus)
            .isEqualTo(DeliveryStatus.DELIVERED)

        // Late relay / failure must NEVER downgrade DELIVERED
        meshEventsFlow.emit(
            MeshEvent.PacketRelayed(
                packetId = ByteArrayKey(PacketIdGenerator().generateId()),
                messageId = meshMsgId,
                packetType = PacketType.DATA,
                destination = remotePeerId,
                forwardedTo = setOf(remotePeerId)
            )
        )
        meshEventsFlow.emit(MeshEvent.MessageDeliveryFailed(meshMsgId, remotePeerId, "Late timeout"))
        delay(80)
        assertThat(repository.observeMessages(convId).first().first().deliveryStatus)
            .isEqualTo(DeliveryStatus.DELIVERED)
    }

    @Test
    fun `out-of-order BLE file chunks reassemble accurately and corrupt chunks are ignored`(): Unit = runBlocking {
        val originalData = ByteArray(AppPayloadCodec.FILE_CHUNK_RAW_BYTES * 2 + 123) { i ->
            ((i * 17) and 0xFF).toByte()
        }
        val chunkSize = AppPayloadCodec.FILE_CHUNK_RAW_BYTES
        val totalChunks = 3
        val transferId = "tx-reorder"

        fun packetFor(payload: AppPayload): MeshEvent.MessageDelivered {
            val bytes = AppPayloadCodec.encode(payload)
            val id = PacketIdGenerator().generateId()
            return MeshEvent.MessageDelivered(
                messageId = ByteArrayKey(id),
                source = remotePeerId,
                packet = MeshPacket(
                    protocolVersion = ProtocolLimits.PROTOCOL_VERSION,
                    packetId = id,
                    messageId = id,
                    sourceId = remotePeerId.toByteArray(),
                    destinationId = localPeerFlow.value!!.toByteArray(),
                    packetType = PacketType.DATA,
                    ttl = ProtocolLimits.INITIAL_TTL,
                    sequenceNumber = 1L,
                    payload = bytes
                )
            )
        }

        // 1. Send offer
        meshEventsFlow.emit(
            packetFor(
                AppPayload.FileOffer(
                    transferId = transferId,
                    fileName = "lab report.txt",
                    mimeType = "text/plain",
                    sizeBytes = originalData.size.toLong(),
                    totalChunks = totalChunks,
                    senderName = "Rohan",
                    sentAtEpochMs = 10L
                )
            )
        )
        delay(50)

        assertThat(fileTransferDao.findById(transferId)?.status)
            .isEqualTo(TransferStatus.WAITING.wireValue)
        repository.acceptTransfer(transferId)

        // 2. Corrupt base64 chunk and out-of-bounds index must not crash collector
        meshEventsFlow.emit(
            packetFor(AppPayload.FileChunk(transferId, chunkIndex = 0, totalChunks = 3, dataBase64 = "%%%NOT_BASE64%%%"))
        )
        meshEventsFlow.emit(
            packetFor(AppPayload.FileChunk(transferId, chunkIndex = 99, totalChunks = 3, dataBase64 = "AAAA"))
        )
        delay(50)

        // 3. Deliver valid chunks out-of-order: chunk 2, chunk 0, chunk 1
        val chunks = (0 until totalChunks).map { idx ->
            val start = idx * chunkSize
            val end = minOf(originalData.size, start + chunkSize)
            val slice = originalData.copyOfRange(start, end)
            AppPayload.FileChunk(
                transferId = transferId,
                chunkIndex = idx,
                totalChunks = totalChunks,
                dataBase64 = Base64.getEncoder().encodeToString(slice)
            )
        }
        meshEventsFlow.emit(packetFor(chunks[2]))
        meshEventsFlow.emit(packetFor(chunks[0]))
        meshEventsFlow.emit(packetFor(chunks[1]))
        delay(120)

        val savedTransfer = fileTransferDao.findById(transferId)
        assertThat(savedTransfer).isNotNull()
        assertThat(savedTransfer!!.status).isEqualTo(TransferStatus.COMPLETED.wireValue)
        assertThat(savedTransfer.progressPercent).isEqualTo(100)
        assertThat(savedTransfer.localPath).isNotNull()

        val diskBytes = File(savedTransfer.localPath!!).readBytes()
        assertThat(diskBytes).isEqualTo(originalData)
    }

    @Test
    fun `file over 64 KiB limit is rejected`(): Unit = runBlocking {
        val oversized = ByteArray(AppPayloadCodec.MAX_INLINE_BLE_FILE_BYTES.toInt() + 1)
        val result = repository.sendFileToPeer(
            peerId = remotePeerId.value,
            peerName = "Rohan",
            fileName = "huge.bin",
            mimeType = "application/octet-stream",
            bytes = oversized
        )
        assertThat(result.isFailure).isTrue()
    }

    @Test
    fun `file send while mesh is stopped is rejected without a misleading waiting record`(): Unit = runBlocking {
        val result = repository.sendFileToPeer(
            peerId = remotePeerId.value,
            peerName = "Rohan",
            fileName = "notes.txt",
            mimeType = "text/plain",
            bytes = "notes".toByteArray()
        )

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("Start the Bluetooth mesh")
        assertThat(fileTransferDao.observeAll().first()).isEmpty()
    }

    @Test
    fun `group broadcast marks RELAYED when peers connected and informs when zero peers`(): Unit = runBlocking {
        val roomId = repository.createGroupConversation("ISE Broadcast Room", "Dept")
        val meshMsgId1 = ByteArrayKey(PacketIdGenerator().generateId())
        val meshMsgId2 = ByteArrayKey(PacketIdGenerator().generateId())

        meshStateFlow.value = MeshSessionState.Running(localPeerFlow.value!!, emptySet())
        coEvery { sessionController.sendBroadcast(any()) } returns meshMsgId1
        repository.sendMessage(roomId, "No peers yet")

        val msgNoPeers = repository.observeMessages(roomId).first().last()
        assertThat(msgNoPeers.deliveryStatus).isEqualTo(DeliveryStatus.QUEUED)
        assertThat(msgNoPeers.relayNote).contains("waiting for nearby BLE peer")

        meshStateFlow.value = MeshSessionState.Running(localPeerFlow.value!!, setOf(remotePeerId))
        coEvery { sessionController.sendBroadcast(any()) } returns meshMsgId2
        repository.sendMessage(roomId, "Hello connected mesh")

        val msgWithPeer = repository.observeMessages(roomId).first().last()
        assertThat(msgWithPeer.deliveryStatus).isEqualTo(DeliveryStatus.RELAYED)
        assertThat(msgWithPeer.relayNote).contains("1 peer")
    }

    @Test
    fun `stopping mesh marks all connected peers offline`(): Unit = runBlocking {
        meshStateFlow.value = MeshSessionState.Running(localPeerFlow.value!!, setOf(remotePeerId))
        linkEventsFlow.emit(LinkEvent.Connected(remotePeerId))
        delay(80)
        assertThat(peerDao.findById(remotePeerId.value)?.isOnline).isTrue()

        meshStateFlow.value = MeshSessionState.BluetoothDisabled("BT turned off")
        delay(80)
        assertThat(peerDao.findById(remotePeerId.value)?.isOnline).isFalse()
    }

    @Test
    fun `chunks arriving before FileOffer are preserved and reassembled`(): Unit = runBlocking {
        val originalData = "Pre-offer chunk ordering check over BLE GATT mesh".toByteArray()
        val transferId = "tx-preoffer"

        fun packetFor(payload: AppPayload): MeshEvent.MessageDelivered {
            val bytes = AppPayloadCodec.encode(payload)
            val id = PacketIdGenerator().generateId()
            return MeshEvent.MessageDelivered(
                messageId = ByteArrayKey(id),
                source = remotePeerId,
                packet = MeshPacket(
                    protocolVersion = ProtocolLimits.PROTOCOL_VERSION,
                    packetId = id,
                    messageId = id,
                    sourceId = remotePeerId.toByteArray(),
                    destinationId = localPeerFlow.value!!.toByteArray(),
                    packetType = PacketType.DATA,
                    ttl = ProtocolLimits.INITIAL_TTL,
                    sequenceNumber = 1L,
                    payload = bytes
                )
            )
        }

        // Deliver chunk 0 BEFORE FileOffer arrives
        meshEventsFlow.emit(
            packetFor(
                AppPayload.FileChunk(
                    transferId = transferId,
                    chunkIndex = 0,
                    totalChunks = 1,
                    dataBase64 = Base64.getEncoder().encodeToString(originalData)
                )
            )
        )
        delay(60)

        // Now deliver FileOffer — must NOT clear pre-received chunk 0
        meshEventsFlow.emit(
            packetFor(
                AppPayload.FileOffer(
                    transferId = transferId,
                    fileName = "preoffer.txt",
                    mimeType = "text/plain",
                    sizeBytes = originalData.size.toLong(),
                    totalChunks = 1,
                    senderName = "student 1",
                    sentAtEpochMs = 20L
                )
            )
        )
        delay(100)

        assertThat(fileTransferDao.findById(transferId)?.status)
            .isEqualTo(TransferStatus.WAITING.wireValue)
        repository.acceptTransfer(transferId)
        delay(100)

        val saved = fileTransferDao.findById(transferId)
        assertThat(saved).isNotNull()
        assertThat(saved!!.status).isEqualTo(TransferStatus.COMPLETED.wireValue)
        assertThat(saved.progressPercent).isEqualTo(100)
        assertThat(File(saved.localPath!!).readBytes()).isEqualTo(originalData)
    }

    @Test
    fun `sendFileToPeer waits for ACKs sequentially and marks FAILED when a chunk fails`(): Unit = runBlocking {
        meshStateFlow.value = MeshSessionState.Running(localPeerFlow.value!!, setOf(remotePeerId))
        val sentPayloads = mutableListOf<AppPayload>()
        var callCount = 0

        coEvery { sessionController.sendDirect(remotePeerId, any()) } coAnswers {
            val payload = secondArg<AppPayload>()
            sentPayloads.add(payload)
            val msgId = ByteArrayKey(PacketIdGenerator().generateId())
            val idx = callCount++
            // ACK offer + chunk 0, then fail chunk 1
            if (idx < 2) {
                meshEventsFlow.emit(MeshEvent.EndToEndAckReceived(msgId, remotePeerId))
                if (payload is AppPayload.FileOffer) {
                    meshEventsFlow.emit(
                        deliveredPayload(
                            AppPayload.FileTransferDecision(
                                transferId = payload.transferId,
                                accepted = true,
                                completed = false
                            )
                        )
                    )
                }
            } else {
                meshEventsFlow.emit(MeshEvent.MessageDeliveryFailed(msgId, remotePeerId, "Link lost"))
            }
            msgId
        }

        val payloadBytes = ByteArray(AppPayloadCodec.FILE_CHUNK_RAW_BYTES * 2 + 50) { 0x2A }
        val result = repository.sendFileToPeer(
            peerId = remotePeerId.value,
            peerName = "lohit",
            fileName = "notes.bin",
            mimeType = "application/octet-stream",
            bytes = payloadBytes
        )

        assertThat(result.isFailure).isTrue()
        // Stopped cleanly at chunk 1 without flooding chunk 2
        assertThat(sentPayloads).hasSize(3)
        assertThat(sentPayloads[0]).isInstanceOf(AppPayload.FileOffer::class.java)
        assertThat(sentPayloads[1]).isInstanceOf(AppPayload.FileChunk::class.java)
        assertThat(sentPayloads[2]).isInstanceOf(AppPayload.FileChunk::class.java)

        val transfer = fileTransferDao.observeAll().first().first()
        assertThat(transfer.status).isEqualTo(TransferStatus.FAILED.wireValue)
        assertThat(transfer.receivedChunks).isEqualTo(1)
    }

    @Test
    fun `sendFileToPeer stops before sending chunks when recipient declines`(): Unit = runBlocking {
        meshStateFlow.value = MeshSessionState.Running(localPeerFlow.value!!, setOf(remotePeerId))
        val sentPayloads = mutableListOf<AppPayload>()
        coEvery { sessionController.sendDirect(remotePeerId, any()) } coAnswers {
            val payload = secondArg<AppPayload>()
            sentPayloads.add(payload)
            val msgId = ByteArrayKey(PacketIdGenerator().generateId())
            meshEventsFlow.emit(MeshEvent.EndToEndAckReceived(msgId, remotePeerId))
            if (payload is AppPayload.FileOffer) {
                meshEventsFlow.emit(
                    deliveredPayload(
                        AppPayload.FileTransferDecision(
                            transferId = payload.transferId,
                            accepted = false,
                            completed = false
                        )
                    )
                )
            }
            msgId
        }

        val result = repository.sendFileToPeer(
            peerId = remotePeerId.value,
            peerName = "lohit",
            fileName = "notes.txt",
            mimeType = "text/plain",
            bytes = "study notes".toByteArray()
        )

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("declined")
        assertThat(sentPayloads).hasSize(1)
        assertThat(sentPayloads.single()).isInstanceOf(AppPayload.FileOffer::class.java)
        assertThat(fileTransferDao.observeAll().first().single().status)
            .isEqualTo(TransferStatus.DECLINED.wireValue)
    }

    @Test
    fun `inbound messages emit alerts and respect active open conversation suppression`(): Unit = runBlocking {
        val convId = CampusMeshRepository.directConversationId(remotePeerId.value)
        val alertPayload = AppPayload.DirectText(
            clientMessageId = "msg-alert-1",
            senderName = "lohit",
            senderRole = "Student",
            body = "Lab starts in 5 mins",
            sentAtEpochMs = 100L
        )
        val packetId1 = PacketIdGenerator().generateId()
        val encoded1 = AppPayloadCodec.encode(alertPayload)

        meshEventsFlow.emit(
            MeshEvent.MessageDelivered(
                messageId = ByteArrayKey(packetId1),
                source = remotePeerId,
                packet = MeshPacket(
                    protocolVersion = ProtocolLimits.PROTOCOL_VERSION,
                    packetId = packetId1,
                    messageId = packetId1,
                    sourceId = remotePeerId.toByteArray(),
                    destinationId = localPeerFlow.value!!.toByteArray(),
                    packetType = PacketType.DATA,
                    ttl = ProtocolLimits.INITIAL_TTL,
                    sequenceNumber = 1L,
                    payload = encoded1
                )
            )
        )
        delay(80)

        assertThat(repository.alerts.value).hasSize(1)
        assertThat(repository.alerts.value.first().isRead).isFalse()
        assertThat(repository.alerts.value.first().title).isEqualTo("lohit")

        // When user opens that conversation, existing alert marks read and unread count clears
        repository.setActiveConversation(convId)
        delay(80)
        assertThat(repository.alerts.value.first().isRead).isTrue()
        assertThat(repository.databaseSnapshot.first().messageCount).isAtLeast(1)
    }

    @Test
    fun `multi-hop peer presence calculates hopCount and sends direct presence reply`() = runBlocking {
        meshStateFlow.value = MeshSessionState.Running(
            localPeerId = localPeerFlow.value!!,
            readyPeers = setOf(PeerId("33333333333333333333333333333333"))
        )
        val distantPeer = PeerId("44444444444444444444444444444444")
        val presence = AppPayload.PeerPresence(
            displayName = "Distant Peer C",
            department = "ISE · Year 3",
            role = "Student",
            campus = "JSSATE Bengaluru",
            sentAtEpochMs = 2000L,
            isReply = false
        )
        val packetId = PacketIdGenerator().generateId()
        meshEventsFlow.emit(
            MeshEvent.MessageDelivered(
                messageId = ByteArrayKey(packetId),
                source = distantPeer,
                packet = MeshPacket(
                    protocolVersion = ProtocolLimits.PROTOCOL_VERSION,
                    packetId = packetId,
                    messageId = packetId,
                    sourceId = distantPeer.toByteArray(),
                    destinationId = PeerId.BROADCAST.toByteArray(),
                    packetType = PacketType.DATA,
                    ttl = ProtocolLimits.INITIAL_TTL - 1, // 2 hops away
                    sequenceNumber = 1L,
                    payload = AppPayloadCodec.encode(presence)
                )
            )
        )
        delay(80)

        val peer = repository.peers.first().first { it.peerId == distantPeer.value }
        assertThat(peer.isOnline).isTrue()
        assertThat(peer.hopCount).isEqualTo(2)
        io.mockk.coVerify {
            sessionController.sendDirect(
                distantPeer,
                match { it is AppPayload.PeerPresence && it.isReply }
            )
        }
    }
}

private class FakePeerDao : PeerDao {
    private val data = MutableStateFlow<Map<String, PeerEntity>>(emptyMap())
    override fun observeAll(): Flow<List<PeerEntity>> = data.map { it.values.toList() }
    override suspend fun findById(peerId: String): PeerEntity? = data.value[peerId]
    override suspend fun upsert(peer: PeerEntity) {
        data.value = data.value + (peer.peerId to peer)
    }
    override suspend fun upsertAll(peers: List<PeerEntity>) {
        data.value = data.value + peers.associateBy { it.peerId }
    }
    override suspend fun updateOnlineStatus(peerId: String, online: Boolean, seenAtMs: Long) {
        data.value[peerId]?.let { existing ->
            upsert(existing.copy(isOnline = online, lastSeenEpochMs = seenAtMs))
        }
    }
    override suspend fun markAllOffline() {
        data.value = data.value.mapValues { (_, p) -> p.copy(isOnline = false) }
    }
}

private class FakeConversationDao : ConversationDao {
    private val data = MutableStateFlow<Map<String, ConversationEntity>>(emptyMap())
    override fun observeAll(): Flow<List<ConversationEntity>> = data.map { it.values.toList() }
    override suspend fun findById(id: String): ConversationEntity? = data.value[id]
    override suspend fun upsert(conversation: ConversationEntity) {
        data.value = data.value + (conversation.id to conversation)
    }
    override suspend fun upsertAll(conversations: List<ConversationEntity>) {
        data.value = data.value + conversations.associateBy { it.id }
    }
    override suspend fun clearUnread(conversationId: String) {
        data.value[conversationId]?.let { upsert(it.copy(unreadCount = 0)) }
    }
    override fun observeTotalUnread(): Flow<Int> = data.map { it.values.sumOf { c -> c.unreadCount } }
}

private class FakeMessageDao : MessageDao {
    private val data = MutableStateFlow<Map<String, MessageEntity>>(emptyMap())
    override fun observeByConversation(conversationId: String): Flow<List<MessageEntity>> =
        data.map { map -> map.values.filter { it.conversationId == conversationId }.sortedBy { it.sentAtEpochMs } }
    override fun observeTotalCount(): Flow<Int> = data.map { it.size }
    override fun observeRecent(limit: Int): Flow<List<MessageEntity>> =
        data.map { map -> map.values.sortedByDescending { it.sentAtEpochMs }.take(limit) }
    override suspend fun upsert(message: MessageEntity) {
        data.value = data.value + (message.id to message)
    }
    override suspend fun upsertAll(messages: List<MessageEntity>) {
        data.value = data.value + messages.associateBy { it.id }
    }
    override suspend fun updateDeliveryStatusByMeshId(meshMessageId: String, status: String) {
        data.value = data.value.mapValues { (_, m) ->
            if (m.meshMessageId == meshMessageId) m.copy(deliveryStatus = status) else m
        }
    }
    override suspend fun markRelayedIfQueued(meshMessageId: String) {
        data.value = data.value.mapValues { (_, m) ->
            if (m.meshMessageId == meshMessageId && m.deliveryStatus == "QUEUED") {
                m.copy(deliveryStatus = "RELAYED")
            } else m
        }
    }
    override suspend fun markFailedIfNotDelivered(meshMessageId: String) {
        data.value = data.value.mapValues { (_, m) ->
            if (m.meshMessageId == meshMessageId && m.deliveryStatus != "DELIVERED") {
                m.copy(deliveryStatus = "FAILED")
            } else m
        }
    }
}

private class FakeAnnouncementDao : AnnouncementDao {
    private val data = MutableStateFlow<Map<String, AnnouncementEntity>>(emptyMap())
    override fun observeAll(): Flow<List<AnnouncementEntity>> = data.map { it.values.toList() }
    override suspend fun upsert(announcement: AnnouncementEntity) {
        data.value = data.value + (announcement.id to announcement)
    }
    override suspend fun upsertAll(announcements: List<AnnouncementEntity>) {
        data.value = data.value + announcements.associateBy { it.id }
    }
}

private class FakeSharedNoteDao : SharedNoteDao {
    private val data = MutableStateFlow<Map<String, SharedNoteEntity>>(emptyMap())
    override fun observeAll(): Flow<List<SharedNoteEntity>> = data.map { it.values.toList() }
    override suspend fun upsert(note: SharedNoteEntity) {
        data.value = data.value + (note.id to note)
    }
    override suspend fun upsertAll(notes: List<SharedNoteEntity>) {
        data.value = data.value + notes.associateBy { it.id }
    }
}

private class FakeFileTransferDao : FileTransferDao {
    private val data = MutableStateFlow<Map<String, FileTransferEntity>>(emptyMap())
    override fun observeAll(): Flow<List<FileTransferEntity>> = data.map { it.values.toList() }
    override suspend fun findById(id: String): FileTransferEntity? = data.value[id]
    override suspend fun upsert(transfer: FileTransferEntity) {
        data.value = data.value + (transfer.id to transfer)
    }
    override suspend fun upsertAll(transfers: List<FileTransferEntity>) {
        data.value = data.value + transfers.associateBy { it.id }
    }
    override suspend fun clearFinished() {
        data.value = data.value.filterValues { it.status !in setOf("COMPLETED", "DECLINED", "FAILED") }
    }
    override suspend fun failStaleTransfers(updatedAtMs: Long) {
        data.value = data.value.mapValues { (_, t) ->
            if (t.status == "TRANSFERRING") t.copy(status = "FAILED", updatedAtEpochMs = updatedAtMs) else t
        }
    }
}
