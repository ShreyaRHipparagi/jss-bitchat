package com.jss.bitchat.core.domain.model

enum class DeliveryStatus(val wireValue: String) {
    QUEUED("QUEUED"),
    RELAYED("RELAYED"),
    DELIVERED("DELIVERED"),
    FAILED("FAILED");

    companion object {
        fun fromWire(value: String): DeliveryStatus =
            entries.firstOrNull { it.wireValue == value } ?: QUEUED
    }
}

enum class TransferDirection(val wireValue: String) {
    INCOMING("INCOMING"),
    OUTGOING("OUTGOING");

    companion object {
        fun fromWire(value: String): TransferDirection =
            entries.firstOrNull { it.wireValue == value } ?: OUTGOING
    }
}

enum class TransferStatus(val wireValue: String) {
    WAITING("WAITING"),
    TRANSFERRING("TRANSFERRING"),
    COMPLETED("COMPLETED"),
    DECLINED("DECLINED"),
    FAILED("FAILED");

    companion object {
        fun fromWire(value: String): TransferStatus =
            entries.firstOrNull { it.wireValue == value } ?: WAITING
    }
}

data class CampusPeer(
    val peerId: String,
    val displayName: String,
    val department: String,
    val role: String,
    val campus: String,
    val isOnline: Boolean,
    val rssi: Int,
    val signalBars: Int,
    val hopCount: Int,
    val lastSeenEpochMs: Long
)

data class CampusConversation(
    val id: String,
    val title: String,
    val subtitle: String,
    val isGroup: Boolean,
    val peerId: String?,
    val memberCount: Int,
    val unreadCount: Int,
    val lastMessagePreview: String,
    val relaySummary: String,
    val lastActivityEpochMs: Long
)

data class CampusMessage(
    val id: String,
    val meshMessageId: String,
    val conversationId: String,
    val senderPeerId: String,
    val senderName: String,
    val isFromMe: Boolean,
    val body: String,
    val attachmentName: String?,
    val attachmentSizeBytes: Long?,
    val deliveryStatus: DeliveryStatus,
    val relayNote: String?,
    val sentAtEpochMs: Long
)

data class CampusAnnouncement(
    val id: String,
    val tag: String,
    val title: String,
    val body: String,
    val authorName: String,
    val authorRole: String,
    val authorPeerId: String,
    val featured: Boolean,
    val createdAtEpochMs: Long
)

data class CampusSharedNote(
    val id: String,
    val category: String,
    val title: String,
    val description: String,
    val content: String,
    val authorName: String,
    val authorPeerId: String,
    val sizeBytes: Long,
    val availableOffline: Boolean,
    val createdAtEpochMs: Long
)

data class CampusFileTransfer(
    val id: String,
    val direction: TransferDirection,
    val peerId: String,
    val peerName: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localPath: String?,
    val status: TransferStatus,
    val progressPercent: Int,
    val totalChunks: Int,
    val receivedChunks: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

data class MeshDiagnosticEntry(
    val id: String,
    val timestampEpochMs: Long,
    val category: String,
    val summary: String
)

enum class AlertKind(val label: String) {
    DIRECT_MESSAGE("Direct Chat"),
    GROUP_MESSAGE("Group Chat"),
    BROADCAST("Broadcast"),
    STUDY_NOTE("Study Note"),
    FILE_TRANSFER("File Share"),
    VOICE_CALL("Bluetooth Call")
}

enum class CallDirection {
    OUTGOING,
    INCOMING
}

enum class CallPhase {
    OUTGOING_RINGING,
    INCOMING_RINGING,
    CONNECTING_AUDIO,
    ACTIVE,
    ENDED
}

enum class VoiceTransportMode(val label: String) {
    CONNECTING("Starting Bluetooth audio…"),
    L2CAP_HD("BLE L2CAP Voice Stream"),
    GATT_MESH("BLE GATT Mesh Voice (8 kHz)")
}

data class ActiveCallSession(
    val callId: String,
    val peerId: String,
    val peerName: String,
    val peerRole: String,
    val direction: CallDirection,
    val phase: CallPhase,
    val transportMode: VoiceTransportMode = VoiceTransportMode.CONNECTING,
    val isMuted: Boolean = false,
    val isSpeakerphoneOn: Boolean = true,
    val hasMicPermission: Boolean = true,
    val startedAtEpochMs: Long = System.currentTimeMillis(),
    val connectedAtEpochMs: Long? = null,
    val txPackets: Int = 0,
    val rxPackets: Int = 0,
    val statusNote: String = ""
)

data class CampusAlertItem(
    val id: String,
    val kind: AlertKind,
    val title: String,
    val body: String,
    val senderName: String,
    val conversationId: String? = null,
    val transferId: String? = null,
    val timestampEpochMs: Long,
    val isRead: Boolean = false
)

data class DatabaseInspectorSnapshot(
    val dbName: String = "jss_bitchat.db",
    val schemaVersion: Int = 1,
    val dbPath: String = "",
    val mainFileBytes: Long = 0L,
    val walFileBytes: Long = 0L,
    val localPeerHex: String = "",
    val totalPeers: Int = 0,
    val onlinePeers: Int = 0,
    val conversationCount: Int = 0,
    val messageCount: Int = 0,
    val unreadCount: Int = 0,
    val announcementCount: Int = 0,
    val sharedNoteCount: Int = 0,
    val fileTransferCount: Int = 0,
    val completedTransferCount: Int = 0,
    val peers: List<CampusPeer> = emptyList(),
    val conversations: List<CampusConversation> = emptyList(),
    val recentMessages: List<CampusMessage> = emptyList(),
    val announcements: List<CampusAnnouncement> = emptyList(),
    val sharedNotes: List<CampusSharedNote> = emptyList(),
    val fileTransfers: List<CampusFileTransfer> = emptyList()
)
