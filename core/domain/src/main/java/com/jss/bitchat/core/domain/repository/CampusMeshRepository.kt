package com.jss.bitchat.core.domain.repository

import android.content.Context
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
import com.jss.bitchat.core.domain.model.AlertKind
import com.jss.bitchat.core.domain.model.CampusAlertItem
import com.jss.bitchat.core.domain.model.CampusAnnouncement
import com.jss.bitchat.core.domain.model.CampusConversation
import com.jss.bitchat.core.domain.model.CampusFileTransfer
import com.jss.bitchat.core.domain.model.CampusMessage
import com.jss.bitchat.core.domain.model.CampusPeer
import com.jss.bitchat.core.domain.model.CampusSharedNote
import com.jss.bitchat.core.domain.model.DatabaseInspectorSnapshot
import com.jss.bitchat.core.domain.model.DeliveryStatus
import com.jss.bitchat.core.domain.model.MeshDiagnosticEntry
import com.jss.bitchat.core.domain.model.TransferDirection
import com.jss.bitchat.core.domain.model.TransferStatus
import com.jss.bitchat.core.domain.service.MeshSessionController
import com.jss.bitchat.core.domain.service.MeshSessionState
import com.jss.bitchat.core.mesh.ByteArrayKey
import com.jss.bitchat.core.mesh.LinkEvent
import com.jss.bitchat.core.mesh.MeshEvent
import com.jss.bitchat.core.mesh.PeerId
import com.jss.bitchat.core.protocol.AppPayload
import com.jss.bitchat.core.protocol.AppPayloadCodec
import com.jss.bitchat.core.protocol.ProtocolLimits
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

@Singleton
class CampusMeshRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionController: MeshSessionController,
    private val userProfileStore: UserProfileStore,
    private val peerDao: PeerDao,
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val announcementDao: AnnouncementDao,
    private val sharedNoteDao: SharedNoteDao,
    private val fileTransferDao: FileTransferDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val incomingChunks = ConcurrentHashMap<String, ConcurrentHashMap<Int, ByteArray>>()
    private val activeConversationId = MutableStateFlow<String?>(null)
    private val _alerts = MutableStateFlow<List<CampusAlertItem>>(emptyList())
    val alerts: StateFlow<List<CampusAlertItem>> = _alerts.asStateFlow()
    private val _popupAlerts = MutableSharedFlow<CampusAlertItem>(extraBufferCapacity = 32)
    val popupAlerts: SharedFlow<CampusAlertItem> = _popupAlerts.asSharedFlow()
    private val directAckLock = Any()
    private val pendingDirectAcks = HashMap<ByteArrayKey, CompletableDeferred<Result<Unit>>>()
    private val pendingFileTransferDecisions = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val recentDirectOutcomes = object : LinkedHashMap<ByteArrayKey, Result<Unit>>(64, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ByteArrayKey, Result<Unit>>?): Boolean {
            return size > 64
        }
    }

    val meshState: StateFlow<MeshSessionState> = sessionController.state
    val isBluetoothEnabled: StateFlow<Boolean> = sessionController.isBluetoothEnabled
    val localPeerId: StateFlow<PeerId?> = sessionController.localPeerId
    val diagnostics: StateFlow<List<MeshDiagnosticEntry>> = sessionController.diagnostics
    val userProfile: Flow<LocalUserProfile> = userProfileStore.profile

    val peers: Flow<List<CampusPeer>> = peerDao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    val conversations: Flow<List<CampusConversation>> = conversationDao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    val totalUnreadCount: Flow<Int> = conversationDao.observeTotalUnread()

    val announcements: Flow<List<CampusAnnouncement>> = announcementDao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    val sharedNotes: Flow<List<CampusSharedNote>> = sharedNoteDao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    val fileTransfers: Flow<List<CampusFileTransfer>> = fileTransferDao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    val databaseSnapshot: Flow<DatabaseInspectorSnapshot> = combine(
        combine(peers, conversations, announcements) { p, c, a -> Triple(p, c, a) },
        combine(sharedNotes, fileTransfers, messageDao.observeTotalCount()) { n, f, mc -> Triple(n, f, mc) },
        combine(messageDao.observeRecent(20), totalUnreadCount, localPeerId) { rm, unread, local ->
            Triple(rm, unread, local)
        }
    ) { (peerList, convList, annList), (noteList, transferList, msgCount), (recentMsgs, unread, local) ->
        val dbFile = runCatching { context.getDatabasePath(DB_FILE_NAME) }.getOrNull()
        val dbPath = runCatching { dbFile?.absolutePath }.getOrNull().orEmpty()
        val mainBytes = runCatching { if (dbFile != null && dbFile.exists()) dbFile.length() else 0L }.getOrDefault(0L)
        val walBytes = runCatching {
            val walFile = if (dbPath.isNotBlank()) File("$dbPath-wal") else null
            if (walFile != null && walFile.exists()) walFile.length() else 0L
        }.getOrDefault(0L)

        DatabaseInspectorSnapshot(
            dbName = DB_FILE_NAME,
            schemaVersion = 1,
            dbPath = dbPath,
            mainFileBytes = mainBytes,
            walFileBytes = walBytes,
            localPeerHex = local?.value.orEmpty(),
            totalPeers = peerList.size,
            onlinePeers = peerList.count { it.isOnline },
            conversationCount = convList.size,
            messageCount = msgCount,
            unreadCount = unread,
            announcementCount = annList.size,
            sharedNoteCount = noteList.size,
            fileTransferCount = transferList.size,
            completedTransferCount = transferList.count { it.status == TransferStatus.COMPLETED },
            peers = peerList,
            conversations = convList,
            recentMessages = recentMsgs.map { it.toDomain() },
            announcements = annList,
            sharedNotes = noteList,
            fileTransfers = transferList
        )
    }

    init {
        scope.launch {
            fileTransferDao.failStaleTransfers(System.currentTimeMillis())
            conversationDao.observeAll().first()
                .filter { it.lastMessagePreview == "Direct BLE encrypted chat ready" }
                .forEach { conversationDao.upsert(it.copy(lastMessagePreview = "Direct BLE chat ready")) }
            seedCampusWorkspaceOnce()
        }
        observeMeshCallbacks()
    }

    fun observeMessages(conversationId: String): Flow<List<CampusMessage>> {
        return messageDao.observeByConversation(conversationId).map { list ->
            list.map { it.toDomain() }
        }
    }

    suspend fun markConversationRead(conversationId: String) {
        conversationDao.clearUnread(conversationId)
    }

    fun setActiveConversation(conversationId: String?) {
        activeConversationId.value = conversationId
        if (conversationId != null) {
            scope.launch {
                conversationDao.clearUnread(conversationId)
            }
            _alerts.value = _alerts.value.map { alert ->
                if (alert.conversationId == conversationId && !alert.isRead) {
                    alert.copy(isRead = true)
                } else {
                    alert
                }
            }
        }
    }

    fun markAlertRead(alertId: String) {
        _alerts.value = _alerts.value.map { if (it.id == alertId) it.copy(isRead = true) else it }
    }

    fun markAllAlertsRead() {
        _alerts.value = _alerts.value.map { if (it.isRead) it else it.copy(isRead = true) }
    }

    fun clearAlerts() {
        _alerts.value = emptyList()
    }

    private fun recordInboundAlert(
        kind: AlertKind,
        title: String,
        body: String,
        senderName: String,
        conversationId: String? = null,
        transferId: String? = null,
        timestampEpochMs: Long = System.currentTimeMillis(),
        suppressPopup: Boolean = false
    ) {
        val item = CampusAlertItem(
            id = "alert-${UUID.randomUUID().toString().take(8)}",
            kind = kind,
            title = title,
            body = body,
            senderName = senderName,
            conversationId = conversationId,
            transferId = transferId,
            timestampEpochMs = timestampEpochMs,
            isRead = suppressPopup
        )
        _alerts.value = (listOf(item) + _alerts.value).take(MAX_ALERTS)
        if (!suppressPopup) {
            _popupAlerts.tryEmit(item)
        }
    }

    suspend fun updateProfile(
        displayName: String,
        department: String,
        role: String,
        campus: String = "JSSATE Bengaluru"
    ) {
        userProfileStore.updateProfile(displayName, department, role, campus)
        broadcastOwnPresence()
    }

    suspend fun startDirectConversation(peer: CampusPeer): String {
        val convId = directConversationId(peer.peerId)
        val existing = conversationDao.findById(convId)
        if (existing == null) {
            conversationDao.upsert(
                ConversationEntity(
                    id = convId,
                    title = peer.displayName,
                    subtitle = "${peer.department} · ${peer.role}",
                    isGroup = false,
                    peerId = peer.peerId,
                    memberCount = 2,
                    unreadCount = 0,
                    lastMessagePreview = "Direct BLE chat ready",
                    relaySummary = if (peer.hopCount <= 1) "Direct BLE link" else "${peer.hopCount} mesh hops",
                    lastActivityEpochMs = System.currentTimeMillis()
                )
            )
        }
        return convId
    }

    suspend fun createGroupConversation(title: String, subtitle: String = "Campus group"): String {
        val cleanTitle = title.trim().ifBlank { "Campus Group" }
        val roomId = "room-${UUID.randomUUID().toString().take(8)}"
        val now = System.currentTimeMillis()
        conversationDao.upsert(
            ConversationEntity(
                id = roomId,
                title = cleanTitle,
                subtitle = subtitle.trim().ifBlank { "Multi-hop mesh channel" },
                isGroup = true,
                peerId = null,
                memberCount = 1,
                unreadCount = 0,
                lastMessagePreview = "Channel created",
                relaySummary = "Controlled flooding · TTL 5",
                lastActivityEpochMs = now
            )
        )
        return roomId
    }

    suspend fun sendMessage(conversationId: String, body: String): Result<Unit> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty"))

        val conv = conversationDao.findById(conversationId)
            ?: return Result.failure(IllegalStateException("Conversation not found"))
        val profile = userProfileStore.currentProfile()
        val localId = sessionController.getOrCreateLocalPeerId().value
        val now = System.currentTimeMillis()
        val clientMsgId = UUID.randomUUID().toString()

        val targetPeerId = conv.peerId
        val isBroadcast = conv.isGroup || targetPeerId == null

        val payload = if (isBroadcast) {
            AppPayload.GroupText(
                clientMessageId = clientMsgId,
                roomId = conv.id,
                roomName = conv.title,
                senderName = profile.displayName,
                senderRole = profile.role,
                body = trimmed,
                sentAtEpochMs = now
            )
        } else {
            AppPayload.DirectText(
                clientMessageId = clientMsgId,
                senderName = profile.displayName,
                senderRole = profile.role,
                body = trimmed,
                sentAtEpochMs = now
            )
        }

        runCatching { AppPayloadCodec.encode(payload) }.onFailure { err ->
            return Result.failure(
                IllegalArgumentException(err.message ?: "Message exceeds BLE packet size limit")
            )
        }

        val meshMsgId = runCatching {
            if (isBroadcast) {
                sessionController.sendBroadcast(payload)
            } else {
                sessionController.sendDirect(PeerId(targetPeerId!!), payload)
            }
        }.getOrNull()

        val runningState = sessionController.state.value as? MeshSessionState.Running
        val connectedCount = runningState?.readyPeers?.size ?: 0
        val status = when {
            meshMsgId == null -> DeliveryStatus.QUEUED
            isBroadcast && connectedCount > 0 -> DeliveryStatus.RELAYED
            else -> DeliveryStatus.QUEUED
        }
        val relayNote = when {
            runningState == null -> "Saved offline · start BLE mesh to send"
            meshMsgId == null -> "Mesh starting · saved locally"
            connectedCount == 0 -> "Mesh active · waiting for nearby BLE peer to connect"
            isBroadcast -> "Broadcast flooded to $connectedCount peer(s)"
            else -> null
        }

        messageDao.upsert(
            MessageEntity(
                id = clientMsgId,
                meshMessageId = meshMsgId?.toString() ?: clientMsgId,
                conversationId = conv.id,
                senderPeerId = localId,
                senderName = profile.displayName,
                isFromMe = true,
                body = trimmed,
                deliveryStatus = status.wireValue,
                relayNote = relayNote,
                sentAtEpochMs = now
            )
        )

        conversationDao.upsert(
            conv.copy(
                lastMessagePreview = trimmed,
                lastActivityEpochMs = now
            )
        )
        return Result.success(Unit)
    }

    suspend fun publishAnnouncement(
        tag: String,
        title: String,
        body: String,
        featured: Boolean = false
    ): Result<Unit> {
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        if (cleanTitle.isEmpty() || cleanBody.isEmpty()) {
            return Result.failure(IllegalArgumentException("Title and message are required"))
        }

        val profile = userProfileStore.currentProfile()
        val localId = sessionController.getOrCreateLocalPeerId().value
        val now = System.currentTimeMillis()
        val id = "ann-${UUID.randomUUID().toString().take(8)}"

        val payload = AppPayload.AnnouncementBroadcast(
            announcementId = id,
            tag = tag,
            title = cleanTitle,
            body = cleanBody,
            authorName = profile.displayName,
            authorRole = profile.role,
            featured = featured,
            sentAtEpochMs = now
        )
        runCatching { AppPayloadCodec.encode(payload) }.onFailure { err ->
            return Result.failure(
                IllegalArgumentException(err.message ?: "Announcement exceeds BLE packet size limit")
            )
        }

        announcementDao.upsert(
            AnnouncementEntity(
                id = id,
                tag = tag,
                title = cleanTitle,
                body = cleanBody,
                authorName = profile.displayName,
                authorRole = profile.role,
                authorPeerId = localId,
                featured = featured,
                createdAtEpochMs = now
            )
        )

        runCatching {
            sessionController.sendBroadcast(payload)
        }

        return Result.success(Unit)
    }

    suspend fun publishSharedNote(
        category: String,
        title: String,
        description: String,
        content: String
    ): Result<Unit> {
        val cleanTitle = title.trim()
        val cleanContent = content.trim()
        if (cleanTitle.isEmpty() || cleanContent.isEmpty()) {
            return Result.failure(IllegalArgumentException("Title and note content are required"))
        }

        val cleanDesc = description.trim().ifBlank { cleanContent.take(100) }
        val profile = userProfileStore.currentProfile()
        val localId = sessionController.getOrCreateLocalPeerId().value
        val now = System.currentTimeMillis()
        val id = "note-${UUID.randomUUID().toString().take(8)}"
        val sizeBytes = cleanContent.toByteArray(Charsets.UTF_8).size.toLong()

        val payload = AppPayload.SharedNoteBroadcast(
            noteId = id,
            category = category,
            title = cleanTitle,
            description = cleanDesc,
            content = cleanContent,
            authorName = profile.displayName,
            sizeBytes = sizeBytes,
            sentAtEpochMs = now
        )
        runCatching { AppPayloadCodec.encode(payload) }.onFailure { err ->
            return Result.failure(
                IllegalArgumentException(err.message ?: "Note exceeds BLE packet size limit")
            )
        }

        sharedNoteDao.upsert(
            SharedNoteEntity(
                id = id,
                category = category,
                title = cleanTitle,
                description = cleanDesc,
                content = cleanContent,
                authorName = profile.displayName,
                authorPeerId = localId,
                sizeBytes = sizeBytes,
                availableOffline = true,
                createdAtEpochMs = now
            )
        )

        runCatching {
            sessionController.sendBroadcast(payload)
        }

        return Result.success(Unit)
    }

    suspend fun sendFileToPeer(
        peerId: String,
        peerName: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): Result<Unit> {
        if (bytes.size.toLong() > AppPayloadCodec.MAX_INLINE_BLE_FILE_BYTES) {
            return Result.failure(
                IllegalArgumentException(
                    "File exceeds 64 KiB BLE mesh limit (${bytes.size / 1024} KiB). Compress or share a smaller study file."
                )
            )
        }

        val runningMesh = sessionController.state.value as? MeshSessionState.Running
            ?: return Result.failure(IllegalStateException("Start the Bluetooth mesh before sending a file."))
        val destination = PeerId(peerId)
        if (destination !in runningMesh.readyPeers) {
            return Result.failure(IllegalStateException("$peerName is not connected. Wait until the peer is live, then try again."))
        }

        val profile = userProfileStore.currentProfile()
        val transferId = "tx-${UUID.randomUUID().toString().take(10)}"
        val now = System.currentTimeMillis()
        val chunkSize = AppPayloadCodec.FILE_CHUNK_RAW_BYTES
        val totalChunks = max(1, (bytes.size + chunkSize - 1) / chunkSize)
        fileTransferDao.upsert(
            FileTransferEntity(
                id = transferId,
                direction = TransferDirection.OUTGOING.wireValue,
                peerId = peerId,
                peerName = peerName,
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = bytes.size.toLong(),
                localPath = null,
                status = TransferStatus.WAITING.wireValue,
                progressPercent = 0,
                totalChunks = totalChunks,
                receivedChunks = 0,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )

        val transferDecision = CompletableDeferred<Boolean>()
        pendingFileTransferDecisions[transferId] = transferDecision
        try {
            val offerResult = sendDirectAndAwaitAck(
                destination,
                AppPayload.FileOffer(
                    transferId = transferId,
                    fileName = fileName,
                    mimeType = mimeType,
                    sizeBytes = bytes.size.toLong(),
                    totalChunks = totalChunks,
                    senderName = profile.displayName,
                    sentAtEpochMs = now
                )
            )
            if (offerResult.isFailure) {
                markOutgoingTransferFailed(transferId)
                return Result.failure(
                    IllegalStateException(
                        offerResult.exceptionOrNull()?.message
                            ?: "Peer $peerName did not acknowledge file offer over BLE"
                    )
                )
            }

            val accepted = withTimeoutOrNull(FILE_TRANSFER_DECISION_TIMEOUT_MS) {
                transferDecision.await()
            }
            if (accepted != true) {
                fileTransferDao.findById(transferId)?.let { existing ->
                    fileTransferDao.upsert(
                        existing.copy(
                            status = if (accepted == false) TransferStatus.DECLINED.wireValue
                            else TransferStatus.FAILED.wireValue,
                            updatedAtEpochMs = System.currentTimeMillis()
                        )
                    )
                }
                val message = if (accepted == false) {
                    "$peerName declined the file transfer."
                } else {
                    "$peerName did not respond to the file offer."
                }
                return Result.failure(IllegalStateException(message))
            }

            fileTransferDao.findById(transferId)?.let { existing ->
                fileTransferDao.upsert(
                    existing.copy(
                        status = TransferStatus.TRANSFERRING.wireValue,
                        progressPercent = 1,
                        updatedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
        } finally {
            pendingFileTransferDecisions.remove(transferId, transferDecision)
        }

        for (index in 0 until totalChunks) {
            val latest = fileTransferDao.findById(transferId)
            if (latest == null || latest.status == TransferStatus.DECLINED.wireValue) {
                return Result.failure(IllegalStateException("File transfer was cancelled or declined"))
            }

            val start = index * chunkSize
            val end = minOf(bytes.size, start + chunkSize)
            val slice = bytes.copyOfRange(start, end)
            val encoded = java.util.Base64.getEncoder().encodeToString(slice)

            val chunkResult = sendDirectAndAwaitAck(
                destination,
                AppPayload.FileChunk(
                    transferId = transferId,
                    chunkIndex = index,
                    totalChunks = totalChunks,
                    dataBase64 = encoded
                )
            )
            if (chunkResult.isFailure) {
                markOutgoingTransferFailed(transferId)
                return Result.failure(
                    IllegalStateException(
                        "Failed at chunk ${index + 1}/$totalChunks: " +
                            (chunkResult.exceptionOrNull()?.message ?: "BLE delivery failed")
                    )
                )
            }

            val percent = (((index + 1) * 100) / totalChunks).coerceIn(1, 100)
            fileTransferDao.findById(transferId)?.let { existing ->
                fileTransferDao.upsert(
                    existing.copy(
                        receivedChunks = index + 1,
                        progressPercent = percent,
                        status = if (index + 1 == totalChunks) {
                            TransferStatus.COMPLETED.wireValue
                        } else {
                            TransferStatus.TRANSFERRING.wireValue
                        },
                        updatedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
        }

        return Result.success(Unit)
    }

    private suspend fun markOutgoingTransferFailed(transferId: String) {
        fileTransferDao.findById(transferId)?.let { existing ->
            if (existing.status != TransferStatus.COMPLETED.wireValue) {
                fileTransferDao.upsert(
                    existing.copy(
                        status = TransferStatus.FAILED.wireValue,
                        updatedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    private suspend fun sendDirectAndAwaitAck(
        destination: PeerId,
        payload: AppPayload,
        timeoutMs: Long = DIRECT_ACK_TIMEOUT_MS
    ): Result<Unit> {
        val msgId = sessionController.sendDirect(destination, payload)
            ?: return Result.failure(IllegalStateException("BLE mesh is not running"))

        val deferred = CompletableDeferred<Result<Unit>>()
        synchronized(directAckLock) {
            val completedEarly = recentDirectOutcomes.remove(msgId)
            if (completedEarly != null) {
                return completedEarly
            }
            pendingDirectAcks[msgId] = deferred
        }

        return try {
            withTimeoutOrNull(timeoutMs) { deferred.await() }
                ?: Result.failure(IllegalStateException("Timed out waiting for peer ACK over BLE"))
        } finally {
            synchronized(directAckLock) {
                pendingDirectAcks.remove(msgId)
            }
        }
    }

    private fun recordDirectOutcome(messageId: ByteArrayKey, result: Result<Unit>) {
        synchronized(directAckLock) {
            val waiter = pendingDirectAcks.remove(messageId)
            if (waiter != null) {
                waiter.complete(result)
            } else {
                recentDirectOutcomes[messageId] = result
            }
        }
    }

    suspend fun acceptTransfer(transferId: String) {
        val existing = fileTransferDao.findById(transferId) ?: return
        if (existing.direction != TransferDirection.INCOMING.wireValue ||
            existing.status != TransferStatus.WAITING.wireValue
        ) return
        fileTransferDao.upsert(
            existing.copy(
                status = TransferStatus.TRANSFERRING.wireValue,
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
        runCatching {
            sessionController.sendDirect(
                PeerId(existing.peerId),
                AppPayload.FileTransferDecision(
                    transferId = transferId,
                    accepted = true,
                    completed = false
                )
            )
        }
        tryAssembleIncomingFile(transferId, PeerId(existing.peerId), System.currentTimeMillis())
    }

    suspend fun declineTransfer(transferId: String) {
        val existing = fileTransferDao.findById(transferId) ?: return
        if (existing.direction != TransferDirection.INCOMING.wireValue ||
            existing.status != TransferStatus.WAITING.wireValue
        ) return
        incomingChunks.remove(transferId)
        fileTransferDao.upsert(
            existing.copy(
                status = TransferStatus.DECLINED.wireValue,
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
        runCatching {
            sessionController.sendDirect(
                PeerId(existing.peerId),
                AppPayload.FileTransferDecision(
                    transferId = transferId,
                    accepted = false,
                    completed = false
                )
            )
        }
    }

    suspend fun clearFinishedTransfers() {
        fileTransferDao.clearFinished()
    }

    private fun observeMeshCallbacks() {
        scope.launch {
            sessionController.state.collect { state ->
                if (state !is MeshSessionState.Running && state !is MeshSessionState.Starting) {
                    peerDao.markAllOffline()
                }
            }
        }

        scope.launch {
            sessionController.linkEvents.collect { event ->
                val now = System.currentTimeMillis()
                when (event) {
                    is LinkEvent.Connected -> {
                        val id = event.peerId.value
                        val existing = peerDao.findById(id)
                        peerDao.upsert(
                            existing?.copy(isOnline = true, lastSeenEpochMs = now)
                                ?: PeerEntity(
                                    peerId = id,
                                    displayName = "Peer ${id.take(6).uppercase()}",
                                    department = "JSSATE Campus",
                                    role = "Mesh Node",
                                    campus = "JSSATE Bengaluru",
                                    isOnline = true,
                                    rssi = -62,
                                    signalBars = 4,
                                    hopCount = 1,
                                    lastSeenEpochMs = now
                                )
                        )
                        broadcastOwnPresence(target = null)
                    }

                    is LinkEvent.Disconnected -> {
                        peerDao.updateOnlineStatus(event.peerId.value, online = false, seenAtMs = now)
                    }

                    is LinkEvent.Failed -> Unit
                }
            }
        }

        scope.launch {
            sessionController.meshEvents.collect { event ->
                runCatching {
                    when (event) {
                        is MeshEvent.MessageDelivered -> handleInboundPayload(event)
                        is MeshEvent.EndToEndAckReceived -> {
                            recordDirectOutcome(event.messageId, Result.success(Unit))
                            messageDao.updateDeliveryStatusByMeshId(
                                meshMessageId = event.messageId.toString(),
                                status = DeliveryStatus.DELIVERED.wireValue
                            )
                        }
                        is MeshEvent.PacketRelayed -> {
                            messageDao.markRelayedIfQueued(event.messageId.toString())
                        }
                        is MeshEvent.MessageDeliveryFailed -> {
                            recordDirectOutcome(
                                event.messageId,
                                Result.failure(IllegalStateException(event.reason))
                            )
                            messageDao.markFailedIfNotDelivered(event.messageId.toString())
                        }
                        else -> Unit
                    }
                }
            }
        }
    }

    private suspend fun broadcastOwnPresence(
        target: PeerId? = null,
        isReply: Boolean = false
    ) {
        if (sessionController.state.value !is MeshSessionState.Running) return
        val profile = userProfileStore.currentProfile()
        val payload = AppPayload.PeerPresence(
            displayName = profile.displayName,
            department = profile.department,
            role = profile.role,
            campus = profile.campus,
            sentAtEpochMs = System.currentTimeMillis(),
            isReply = isReply
        )
        runCatching {
            if (target != null) {
                sessionController.sendDirect(target, payload)
            } else {
                sessionController.sendBroadcast(payload)
            }
        }
    }

    private suspend fun handleInboundPayload(event: MeshEvent.MessageDelivered) {
        val now = System.currentTimeMillis()
        val sourceId = event.source.value
        val decoded = AppPayloadCodec.decode(event.packet.payload, fallbackTimestampMs = now)

        when (decoded) {
            is AppPayload.PeerPresence -> {
                val existing = peerDao.findById(sourceId)
                val hops = (ProtocolLimits.INITIAL_TTL - event.packet.ttl + 1).coerceIn(1, ProtocolLimits.INITIAL_TTL)
                peerDao.upsert(
                    PeerEntity(
                        peerId = sourceId,
                        displayName = decoded.displayName,
                        department = decoded.department,
                        role = decoded.role,
                        campus = decoded.campus,
                        isOnline = true,
                        rssi = existing?.rssi ?: -60,
                        signalBars = existing?.signalBars ?: 4,
                        hopCount = hops,
                        lastSeenEpochMs = now
                    )
                )
                val convId = directConversationId(sourceId)
                conversationDao.findById(convId)?.let { conv ->
                    conversationDao.upsert(
                        conv.copy(
                            title = decoded.displayName,
                            subtitle = "${decoded.department} · ${decoded.role}",
                            relaySummary = if (hops <= 1) "Direct BLE link" else "$hops mesh hops"
                        )
                    )
                }
                if (!decoded.isReply && hops > 1) {
                    broadcastOwnPresence(target = event.source, isReply = true)
                }
            }

            is AppPayload.DirectText -> {
                val convId = directConversationId(sourceId)
                val peer = peerDao.findById(sourceId)
                val existingConv = conversationDao.findById(convId)
                val isCurrentlyViewing = activeConversationId.value == convId
                val senderLabel = decoded.senderName.ifBlank { peer?.displayName ?: "Peer ${sourceId.take(6)}" }
                conversationDao.upsert(
                    ConversationEntity(
                        id = convId,
                        title = senderLabel,
                        subtitle = peer?.let { "${it.department} · ${it.role}" } ?: decoded.senderRole,
                        isGroup = false,
                        peerId = sourceId,
                        memberCount = 2,
                        unreadCount = if (isCurrentlyViewing) 0 else (existingConv?.unreadCount ?: 0) + 1,
                        lastMessagePreview = decoded.body,
                        relaySummary = "Delivered via BLE mesh",
                        lastActivityEpochMs = decoded.sentAtEpochMs
                    )
                )
                messageDao.upsert(
                    MessageEntity(
                        id = decoded.clientMessageId,
                        meshMessageId = event.messageId.toString(),
                        conversationId = convId,
                        senderPeerId = sourceId,
                        senderName = senderLabel,
                        isFromMe = false,
                        body = decoded.body,
                        deliveryStatus = DeliveryStatus.DELIVERED.wireValue,
                        sentAtEpochMs = decoded.sentAtEpochMs
                    )
                )
                recordInboundAlert(
                    kind = AlertKind.DIRECT_MESSAGE,
                    title = senderLabel,
                    body = decoded.body,
                    senderName = senderLabel,
                    conversationId = convId,
                    timestampEpochMs = decoded.sentAtEpochMs,
                    suppressPopup = isCurrentlyViewing
                )
            }

            is AppPayload.GroupText -> {
                val existingConv = conversationDao.findById(decoded.roomId)
                val isCurrentlyViewing = activeConversationId.value == decoded.roomId
                conversationDao.upsert(
                    ConversationEntity(
                        id = decoded.roomId,
                        title = decoded.roomName,
                        subtitle = existingConv?.subtitle ?: "Campus mesh channel",
                        isGroup = true,
                        peerId = null,
                        memberCount = existingConv?.memberCount ?: 3,
                        unreadCount = if (isCurrentlyViewing) 0 else (existingConv?.unreadCount ?: 0) + 1,
                        lastMessagePreview = "${decoded.senderName}: ${decoded.body}",
                        relaySummary = "Multi-hop mesh channel",
                        lastActivityEpochMs = decoded.sentAtEpochMs
                    )
                )
                messageDao.upsert(
                    MessageEntity(
                        id = decoded.clientMessageId,
                        meshMessageId = event.messageId.toString(),
                        conversationId = decoded.roomId,
                        senderPeerId = sourceId,
                        senderName = decoded.senderName,
                        isFromMe = false,
                        body = decoded.body,
                        deliveryStatus = DeliveryStatus.DELIVERED.wireValue,
                        sentAtEpochMs = decoded.sentAtEpochMs
                    )
                )
                recordInboundAlert(
                    kind = AlertKind.GROUP_MESSAGE,
                    title = decoded.roomName,
                    body = "${decoded.senderName}: ${decoded.body}",
                    senderName = decoded.senderName,
                    conversationId = decoded.roomId,
                    timestampEpochMs = decoded.sentAtEpochMs,
                    suppressPopup = isCurrentlyViewing
                )
            }

            is AppPayload.AnnouncementBroadcast -> {
                announcementDao.upsert(
                    AnnouncementEntity(
                        id = decoded.announcementId,
                        tag = decoded.tag,
                        title = decoded.title,
                        body = decoded.body,
                        authorName = decoded.authorName,
                        authorRole = decoded.authorRole,
                        authorPeerId = sourceId,
                        featured = decoded.featured,
                        createdAtEpochMs = decoded.sentAtEpochMs
                    )
                )
                recordInboundAlert(
                    kind = AlertKind.BROADCAST,
                    title = "${decoded.tag}: ${decoded.title}",
                    body = decoded.body,
                    senderName = decoded.authorName,
                    timestampEpochMs = decoded.sentAtEpochMs
                )
            }

            is AppPayload.SharedNoteBroadcast -> {
                sharedNoteDao.upsert(
                    SharedNoteEntity(
                        id = decoded.noteId,
                        category = decoded.category,
                        title = decoded.title,
                        description = decoded.description,
                        content = decoded.content,
                        authorName = decoded.authorName,
                        authorPeerId = sourceId,
                        sizeBytes = decoded.sizeBytes,
                        availableOffline = true,
                        createdAtEpochMs = decoded.sentAtEpochMs
                    )
                )
                recordInboundAlert(
                    kind = AlertKind.STUDY_NOTE,
                    title = "Study Note: ${decoded.title}",
                    body = decoded.description,
                    senderName = decoded.authorName,
                    timestampEpochMs = decoded.sentAtEpochMs
                )
            }

            is AppPayload.FileOffer -> {
                val existing = fileTransferDao.findById(decoded.transferId)
                if (existing?.status == TransferStatus.COMPLETED.wireValue) {
                    return
                }
                val map = incomingChunks.getOrPut(decoded.transferId) { ConcurrentHashMap() }
                val received = map.size
                val percent = ((received * 100) / max(1, decoded.totalChunks)).coerceIn(0, 99)
                val status = if (existing?.status == TransferStatus.TRANSFERRING.wireValue) {
                    TransferStatus.TRANSFERRING.wireValue
                } else {
                    TransferStatus.WAITING.wireValue
                }
                fileTransferDao.upsert(
                    FileTransferEntity(
                        id = decoded.transferId,
                        direction = TransferDirection.INCOMING.wireValue,
                        peerId = sourceId,
                        peerName = decoded.senderName,
                        fileName = decoded.fileName,
                        mimeType = decoded.mimeType,
                        sizeBytes = decoded.sizeBytes,
                        localPath = existing?.localPath,
                        status = status,
                        progressPercent = percent,
                        totalChunks = decoded.totalChunks,
                        receivedChunks = received,
                        createdAtEpochMs = decoded.sentAtEpochMs,
                        updatedAtEpochMs = now
                    )
                )
                recordInboundAlert(
                    kind = AlertKind.FILE_TRANSFER,
                    title = "Receiving ${decoded.fileName}",
                    body = "From ${decoded.senderName} · ${decoded.totalChunks} BLE chunks",
                    senderName = decoded.senderName,
                    transferId = decoded.transferId,
                    timestampEpochMs = decoded.sentAtEpochMs
                )
                if (status == TransferStatus.TRANSFERRING.wireValue) {
                    tryAssembleIncomingFile(decoded.transferId, event.source, now)
                }
            }

            is AppPayload.FileChunk -> {
                if (decoded.totalChunks <= 0 || decoded.chunkIndex !in 0 until decoded.totalChunks) {
                    return
                }
                val raw = runCatching {
                    java.util.Base64.getDecoder().decode(decoded.dataBase64)
                }.getOrNull() ?: return

                val map = incomingChunks.getOrPut(decoded.transferId) { ConcurrentHashMap() }
                map[decoded.chunkIndex] = raw
                tryAssembleIncomingFile(decoded.transferId, event.source, now)
            }

            is AppPayload.FileTransferDecision -> {
                pendingFileTransferDecisions[decoded.transferId]?.complete(decoded.accepted)
                fileTransferDao.findById(decoded.transferId)?.let { existing ->
                    val newStatus = when {
                        !decoded.accepted -> TransferStatus.DECLINED
                        decoded.completed -> TransferStatus.COMPLETED
                        else -> TransferStatus.TRANSFERRING
                    }
                    fileTransferDao.upsert(
                        existing.copy(
                            status = newStatus.wireValue,
                            progressPercent = if (newStatus == TransferStatus.COMPLETED) 100 else existing.progressPercent,
                            updatedAtEpochMs = now
                        )
                    )
                }
            }
            is AppPayload.CallSignal -> {
                // Call signal (ring, accept, decline, hang up) - logged only for now
            }

            is AppPayload.CallAudioFrame -> {
                // Audio frame for peer-to-peer BLE calling - logged only for now
            }
        }
    }

    private suspend fun seedCampusWorkspaceOnce() {
        if (userProfileStore.isSampleSeeded()) return
        val now = System.currentTimeMillis()

        val peerMaya = "a1b2c3d4e5f60718293a4b5c6d7e8f01"
        val peerProf = "b2c3d4e5f60718293a4b5c6d7e8f0102"
        val peerRohan = "c3d4e5f60718293a4b5c6d7e8f010203"

        peerDao.upsertAll(
            listOf(
                PeerEntity(
                    peerId = peerMaya,
                    displayName = "Maya Iyer",
                    department = "ISE · Year 3",
                    role = "CR",
                    campus = "JSSATE Bengaluru",
                    isOnline = false,
                    rssi = -58,
                    signalBars = 4,
                    hopCount = 1,
                    lastSeenEpochMs = now - 120_000L
                ),
                PeerEntity(
                    peerId = peerProf,
                    displayName = "Dr. Meera Rao",
                    department = "Information Science",
                    role = "Faculty",
                    campus = "JSSATE Bengaluru",
                    isOnline = false,
                    rssi = -67,
                    signalBars = 3,
                    hopCount = 2,
                    lastSeenEpochMs = now - 300_000L
                ),
                PeerEntity(
                    peerId = peerRohan,
                    displayName = "Rohan Kulkarni",
                    department = "CSE · Year 2",
                    role = "Student",
                    campus = "JSSATE Bengaluru",
                    isOnline = false,
                    rssi = -71,
                    signalBars = 3,
                    hopCount = 2,
                    lastSeenEpochMs = now - 480_000L
                )
            )
        )

        conversationDao.upsertAll(
            listOf(
                ConversationEntity(
                    id = "room-ise-general",
                    title = "ISE Campus General",
                    subtitle = "Department multi-hop channel",
                    isGroup = true,
                    peerId = null,
                    memberCount = 14,
                    unreadCount = 1,
                    lastMessagePreview = "Welcome to JSS BitChat offline BLE mesh!",
                    relaySummary = "Controlled flooding · TTL 5",
                    lastActivityEpochMs = now - 60_000L
                ),
                ConversationEntity(
                    id = directConversationId(peerMaya),
                    title = "Maya Iyer",
                    subtitle = "ISE · Year 3 · CR",
                    isGroup = false,
                    peerId = peerMaya,
                    memberCount = 2,
                    unreadCount = 0,
                    lastMessagePreview = "Tap Start Mesh on two phones to chat live over BLE",
                    relaySummary = "Direct or multi-hop relay",
                    lastActivityEpochMs = now - 180_000L
                )
            )
        )

        messageDao.upsert(
            MessageEntity(
                id = "seed-msg-1",
                meshMessageId = "seed-msg-1",
                conversationId = "room-ise-general",
                senderPeerId = peerMaya,
                senderName = "Maya Iyer",
                isFromMe = false,
                body = "Welcome to JSS BitChat! Enable Bluetooth and start the mesh to discover nearby JSSATE phones without internet.",
                deliveryStatus = DeliveryStatus.DELIVERED.wireValue,
                relayNote = "Campus sample message",
                sentAtEpochMs = now - 60_000L
            )
        )

        announcementDao.upsertAll(
            listOf(
                AnnouncementEntity(
                    id = "seed-ann-1",
                    tag = "Department",
                    title = "ISE Project Demo — Offline BLE Mesh Verification",
                    body = "Ensure Bluetooth is enabled on both test phones. Broadcasts propagate up to 5 hops without Wi-Fi or mobile data.",
                    authorName = "Dr. Meera Rao",
                    authorRole = "Faculty",
                    authorPeerId = peerProf,
                    featured = true,
                    createdAtEpochMs = now - 90_000L
                ),
                AnnouncementEntity(
                    id = "seed-ann-2",
                    tag = "Academic",
                    title = "Data Structures & Algorithms Lab Slot Updated",
                    body = "Batch B2 shifts to Main Block Lab 3 from 2:00 PM to 4:00 PM.",
                    authorName = "Maya Iyer",
                    authorRole = "CR",
                    authorPeerId = peerMaya,
                    featured = false,
                    createdAtEpochMs = now - 600_000L
                )
            )
        )

        sharedNoteDao.upsertAll(
            listOf(
                SharedNoteEntity(
                    id = "seed-note-1",
                    category = "ISE / CS",
                    title = "BLE GATT & Multi-Hop Flooding Cheat Sheet",
                    description = "76-byte binary header, 4096-byte packet budget, TTL decrement & DuplicateCache.",
                    content = "1. Every packet carries a 16-byte packetId and 16-byte messageId.\n2. Intermediate relays decrement TTL by 1 and never forward back to the ingress peer.\n3. End-to-end ACK confirms destination delivery independently of local BLE hop writes.",
                    authorName = "Maya Iyer",
                    authorPeerId = peerMaya,
                    sizeBytes = 248L,
                    availableOffline = true,
                    createdAtEpochMs = now - 120_000L
                ),
                SharedNoteEntity(
                    id = "seed-note-2",
                    category = "Mathematics",
                    title = "Graph Theory — BFS Flooding & Diameter Bounds",
                    description = "Hop budget (TTL = 5) covers up to 5-hop campus topologies with bounded queues.",
                    content = "Controlled flooding guarantees shortest-hop arrival first while DuplicateCache prevents broadcast storms.",
                    authorName = "Rohan Kulkarni",
                    authorPeerId = peerRohan,
                    sizeBytes = 120L,
                    availableOffline = true,
                    createdAtEpochMs = now - 720_000L
                )
            )
        )

        userProfileStore.markSampleSeeded()
    }

    private suspend fun tryAssembleIncomingFile(
        transferId: String,
        source: PeerId,
        now: Long
    ) {
        val existing = fileTransferDao.findById(transferId) ?: return
        if (existing.status == TransferStatus.COMPLETED.wireValue) return
        if (existing.direction == TransferDirection.INCOMING.wireValue &&
            existing.status != TransferStatus.TRANSFERRING.wireValue
        ) return
        val map = incomingChunks[transferId] ?: return
        val total = max(1, existing.totalChunks)
        val receivedCount = map.size.coerceAtMost(total)
        val allChunksPresent = (0 until total).all { map.containsKey(it) }

        if (allChunksPresent) {
            val outDir = File(context.filesDir, "received").apply { mkdirs() }
            val safeName = existing.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val outFile = File(outDir, "${transferId}_$safeName")
            outFile.outputStream().use { out ->
                for (i in 0 until total) {
                    map[i]?.let { out.write(it) }
                }
            }
            incomingChunks.remove(transferId)

            fileTransferDao.upsert(
                existing.copy(
                    receivedChunks = total,
                    progressPercent = 100,
                    localPath = outFile.absolutePath,
                    status = TransferStatus.COMPLETED.wireValue,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            )

            recordInboundAlert(
                kind = AlertKind.FILE_TRANSFER,
                title = "Received ${existing.fileName}",
                body = "Saved offline from ${existing.peerName} (${existing.totalChunks}/${existing.totalChunks} chunks)",
                senderName = existing.peerName,
                transferId = transferId,
                timestampEpochMs = System.currentTimeMillis()
            )

            runCatching {
                sessionController.sendDirect(
                    source,
                    AppPayload.FileTransferDecision(
                        transferId = transferId,
                        accepted = true,
                        completed = true
                    )
                )
            }
        } else {
            val percent = ((receivedCount * 100) / total).coerceIn(0, 99)
            fileTransferDao.upsert(
                existing.copy(
                    receivedChunks = receivedCount,
                    progressPercent = percent,
                    status = TransferStatus.TRANSFERRING.wireValue,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    companion object {
        fun directConversationId(peerId: String): String = "dm-$peerId"
        private const val DIRECT_ACK_TIMEOUT_MS = 12_000L
        private const val FILE_TRANSFER_DECISION_TIMEOUT_MS = 60_000L
        private const val MAX_ALERTS = 40
        private const val DB_FILE_NAME = "jss_bitchat.db"
    }
}

private fun PeerEntity.toDomain() = CampusPeer(
    peerId = peerId,
    displayName = displayName,
    department = department,
    role = role,
    campus = campus,
    isOnline = isOnline,
    rssi = rssi,
    signalBars = signalBars,
    hopCount = hopCount,
    lastSeenEpochMs = lastSeenEpochMs
)

private fun ConversationEntity.toDomain() = CampusConversation(
    id = id,
    title = title,
    subtitle = subtitle,
    isGroup = isGroup,
    peerId = peerId,
    memberCount = memberCount,
    unreadCount = unreadCount,
    lastMessagePreview = lastMessagePreview,
    relaySummary = relaySummary,
    lastActivityEpochMs = lastActivityEpochMs
)

private fun MessageEntity.toDomain() = CampusMessage(
    id = id,
    meshMessageId = meshMessageId,
    conversationId = conversationId,
    senderPeerId = senderPeerId,
    senderName = senderName,
    isFromMe = isFromMe,
    body = body,
    attachmentName = attachmentName,
    attachmentSizeBytes = attachmentSizeBytes,
    deliveryStatus = DeliveryStatus.fromWire(deliveryStatus),
    relayNote = relayNote,
    sentAtEpochMs = sentAtEpochMs
)

private fun AnnouncementEntity.toDomain() = CampusAnnouncement(
    id = id,
    tag = tag,
    title = title,
    body = body,
    authorName = authorName,
    authorRole = authorRole,
    authorPeerId = authorPeerId,
    featured = featured,
    createdAtEpochMs = createdAtEpochMs
)

private fun SharedNoteEntity.toDomain() = CampusSharedNote(
    id = id,
    category = category,
    title = title,
    description = description,
    content = content,
    authorName = authorName,
    authorPeerId = authorPeerId,
    sizeBytes = sizeBytes,
    availableOffline = availableOffline,
    createdAtEpochMs = createdAtEpochMs
)

private fun FileTransferEntity.toDomain() = CampusFileTransfer(
    id = id,
    direction = TransferDirection.fromWire(direction),
    peerId = peerId,
    peerName = peerName,
    fileName = fileName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    localPath = localPath,
    status = TransferStatus.fromWire(status),
    progressPercent = progressPercent,
    totalChunks = totalChunks,
    receivedChunks = receivedChunks,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)
