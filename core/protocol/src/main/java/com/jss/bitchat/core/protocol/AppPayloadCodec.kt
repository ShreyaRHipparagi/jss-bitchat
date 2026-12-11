package com.jss.bitchat.core.protocol

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Encodes and decodes [AppPayload] instances into UTF-8 bytes bounded by
 * [ProtocolLimits.DEFAULT_MAX_PAYLOAD_SIZE_BYTES].
 */
object AppPayloadCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "kind"
    }

    /** Raw bytes per BLE file chunk (Base64 expands by ~4/3, fitting well inside 4020 bytes). */
    const val FILE_CHUNK_RAW_BYTES: Int = 1536

    /** Maximum inline file size transferred directly over BLE GATT mesh (64 KiB). */
    const val MAX_INLINE_BLE_FILE_BYTES: Long = 64L * 1024L

    fun encode(payload: AppPayload): ByteArray {
        val bytes = json.encodeToString<AppPayload>(payload).toByteArray(Charsets.UTF_8)
        require(bytes.size <= ProtocolLimits.DEFAULT_MAX_PAYLOAD_SIZE_BYTES) {
            "Serialized AppPayload exceeds ${ProtocolLimits.DEFAULT_MAX_PAYLOAD_SIZE_BYTES} bytes (${bytes.size})"
        }
        return bytes
    }

    /**
     * Decodes [bytes] into an [AppPayload]. If [bytes] is legacy plain UTF-8 text
     * (not a typed JSON envelope), falls back to [AppPayload.DirectText] so
     * interoperable mesh peers remain supported.
     */
    fun decode(bytes: ByteArray, fallbackTimestampMs: Long = System.currentTimeMillis()): AppPayload {
        val text = bytes.toString(Charsets.UTF_8)
        val trimmed = text.trimStart()
        if (trimmed.startsWith("{") && trimmed.contains("\"kind\"")) {
            try {
                return json.decodeFromString<AppPayload>(text)
            } catch (_: Exception) {
                // Fall back to plain direct text when payload is arbitrary UTF-8 JSON.
            }
        }
        return AppPayload.DirectText(
            clientMessageId = "legacy-$fallbackTimestampMs-${bytes.contentHashCode()}",
            senderName = "Nearby Peer",
            senderRole = "Mesh Node",
            body = text,
            sentAtEpochMs = fallbackTimestampMs
        )
    }
}
