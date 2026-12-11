package com.jss.bitchat.core.protocol

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class AppPayloadCodecTest {

    @Test
    fun `direct text payload round-trips cleanly`() {
        val original = AppPayload.DirectText(
            clientMessageId = "msg-1",
            senderName = "Shreya RH",
            senderRole = "ISE Lead",
            body = "Meet at Main Block Lab 3",
            sentAtEpochMs = 1_700_000_000_000L
        )

        val encoded = AppPayloadCodec.encode(original)
        val decoded = AppPayloadCodec.decode(encoded)

        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `announcement and shared note payloads round-trip cleanly`() {
        val announcement = AppPayload.AnnouncementBroadcast(
            announcementId = "ann-1",
            tag = "Department",
            title = "ISE Viva Schedule",
            body = "Lab viva starts at 2:00 PM in Room 304.",
            authorName = "Dr. Meera",
            authorRole = "Faculty",
            featured = true,
            sentAtEpochMs = 1_700_000_001_000L
        )
        val note = AppPayload.SharedNoteBroadcast(
            noteId = "note-1",
            category = "ISE / CS",
            title = "BLE Mesh Notes",
            description = "Controlled flooding and TTL rules",
            content = "Every hop decrements TTL by 1 and checks DuplicateCache.",
            authorName = "Arjun",
            sizeBytes = 1024L,
            sentAtEpochMs = 1_700_000_002_000L
        )

        assertThat(AppPayloadCodec.decode(AppPayloadCodec.encode(announcement))).isEqualTo(announcement)
        assertThat(AppPayloadCodec.decode(AppPayloadCodec.encode(note))).isEqualTo(note)
    }

    @Test
    fun `file chunk payload fits well within protocol packet limit`() {
        val chunkBytes = "A".repeat(AppPayloadCodec.FILE_CHUNK_RAW_BYTES)
        val chunk = AppPayload.FileChunk(
            transferId = "tx-1",
            chunkIndex = 0,
            totalChunks = 3,
            dataBase64 = chunkBytes
        )

        val encoded = AppPayloadCodec.encode(chunk)
        assertThat(encoded.size).isLessThan(ProtocolLimits.DEFAULT_MAX_PAYLOAD_SIZE_BYTES)
        assertThat(AppPayloadCodec.decode(encoded)).isEqualTo(chunk)
    }

    @Test
    fun `legacy plain utf8 text falls back to DirectText`() {
        val legacy = "Hello from raw BLE test".toByteArray(Charsets.UTF_8)
        val decoded = AppPayloadCodec.decode(legacy, fallbackTimestampMs = 1234L)

        assertThat(decoded).isInstanceOf(AppPayload.DirectText::class.java)
        val direct = decoded as AppPayload.DirectText
        assertThat(direct.body).isEqualTo("Hello from raw BLE test")
        assertThat(direct.sentAtEpochMs).isEqualTo(1234L)
    }

    @Test
    fun `oversized payload is rejected before encoding`() {
        val hugeBody = "X".repeat(ProtocolLimits.DEFAULT_MAX_PAYLOAD_SIZE_BYTES + 100)
        val payload = AppPayload.DirectText(
            clientMessageId = "big-1",
            senderName = "Test",
            senderRole = "Student",
            body = hugeBody,
            sentAtEpochMs = 1L
        )

        assertThrows(IllegalArgumentException::class.java) {
            AppPayloadCodec.encode(payload)
        }
    }

    @Test
    fun `call signal and compact audio frame round-trip within ble packet limits`() {
        val signal = AppPayload.CallSignal(
            callId = "call-1",
            signalType = AppPayload.CallSignalType.INVITE,
            callerName = "Shreya R Hipparagi",
            callerRole = "Project Lead",
            l2capPsm = 135,
            sentAtEpochMs = 1_700_000_003_000L
        )
        val decodedSignal = AppPayloadCodec.decode(AppPayloadCodec.encode(signal))
        assertThat(decodedSignal).isEqualTo(signal)

        val adpcmBase64 = java.util.Base64.getEncoder().encodeToString(ByteArray(240) { 0x55 })
        val frame = AppPayload.CallAudioFrame(
            callId = "call-1",
            seq = 7,
            sampleRateHz = 8_000,
            sampleCount = 480,
            prevSample = 321,
            stepIndex = 12,
            dataBase64 = adpcmBase64
        )
        val encodedFrame = AppPayloadCodec.encode(frame)
        assertThat(encodedFrame.size).isLessThan(500)
        assertThat(AppPayloadCodec.decode(encodedFrame)).isEqualTo(frame)
    }
}
