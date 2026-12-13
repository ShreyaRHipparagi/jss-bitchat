package com.jss.bitchat.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Typed application-layer messages transported inside [MeshPacket.payload].
 *
 * Every subtype fits within [ProtocolLimits.DEFAULT_MAX_PAYLOAD_SIZE_BYTES] (4020 bytes)
 * so multi-hop BLE mesh packets stay compact and deterministic.
 */
@Serializable
sealed interface AppPayload {

    @Serializable
    @SerialName("presence")
    data class PeerPresence(
        val displayName: String,
        val department: String,
        val role: String,
        val campus: String,
        val sentAtEpochMs: Long,
        val isReply: Boolean = false
    ) : AppPayload

    @Serializable
    @SerialName("direct")
    data class DirectText(
        val clientMessageId: String,
        val senderName: String,
        val senderRole: String,
        val body: String,
        val sentAtEpochMs: Long
    ) : AppPayload

    @Serializable
    @SerialName("group")
    data class GroupText(
        val clientMessageId: String,
        val roomId: String,
        val roomName: String,
        val senderName: String,
        val senderRole: String,
        val body: String,
        val sentAtEpochMs: Long
    ) : AppPayload

    @Serializable
    @SerialName("announcement")
    data class AnnouncementBroadcast(
        val announcementId: String,
        val tag: String,
        val title: String,
        val body: String,
        val authorName: String,
        val authorRole: String,
        val featured: Boolean = false,
        val sentAtEpochMs: Long
    ) : AppPayload

    @Serializable
    @SerialName("note")
    data class SharedNoteBroadcast(
        val noteId: String,
        val category: String,
        val title: String,
        val description: String,
        val content: String,
        val authorName: String,
        val sizeBytes: Long,
        val sentAtEpochMs: Long
    ) : AppPayload

    @Serializable
    @SerialName("file_offer")
    data class FileOffer(
        val transferId: String,
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val totalChunks: Int,
        val senderName: String,
        val sentAtEpochMs: Long
    ) : AppPayload

    @Serializable
    @SerialName("file_chunk")
    data class FileChunk(
        val transferId: String,
        val chunkIndex: Int,
        val totalChunks: Int,
        val dataBase64: String
    ) : AppPayload

    @Serializable
    @SerialName("file_ack")
    data class FileTransferDecision(
        val transferId: String,
        val accepted: Boolean,
        val completed: Boolean
    ) : AppPayload

    @Serializable
    enum class CallSignalType {
        INVITE,
        ACCEPT,
        DECLINE,
        BUSY,
        HANGUP
    }

    @Serializable
    @SerialName("call_signal")
    data class CallSignal(
        val callId: String,
        val signalType: CallSignalType,
        val callerName: String,
        val callerRole: String,
        val l2capPsm: Int = 0,
        val sentAtEpochMs: Long
    ) : AppPayload

    @Serializable
    @SerialName("call_audio")
    data class CallAudioFrame(
        @SerialName("c") val callId: String,
        @SerialName("q") val seq: Int,
        @SerialName("r") val sampleRateHz: Int,
        @SerialName("n") val sampleCount: Int,
        @SerialName("p") val prevSample: Int,
        @SerialName("i") val stepIndex: Int,
        @SerialName("d") val dataBase64: String
    ) : AppPayload
}
