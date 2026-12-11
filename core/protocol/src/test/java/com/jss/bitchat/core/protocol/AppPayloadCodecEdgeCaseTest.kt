package com.jss.bitchat.core.protocol

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Base64

class AppPayloadCodecEdgeCaseTest {

    @Test
    fun `json without kind discriminator falls back cleanly to DirectText`() {
        val rawJson = """{"hello":"world","count":42}""".toByteArray(Charsets.UTF_8)
        val decoded = AppPayloadCodec.decode(rawJson, fallbackTimestampMs = 999L)

        assertThat(decoded).isInstanceOf(AppPayload.DirectText::class.java)
        val direct = decoded as AppPayload.DirectText
        assertThat(direct.body).contains("\"hello\":\"world\"")
        assertThat(direct.sentAtEpochMs).isEqualTo(999L)
    }

    @Test
    fun `malformed typed json envelope falls back safely without throwing`() {
        val badEnvelope = """{"kind":"unknown_future_type","broken":true""".toByteArray(Charsets.UTF_8)
        val decoded = AppPayloadCodec.decode(badEnvelope, fallbackTimestampMs = 555L)

        assertThat(decoded).isInstanceOf(AppPayload.DirectText::class.java)
        assertThat((decoded as AppPayload.DirectText).sentAtEpochMs).isEqualTo(555L)
    }

    @Test
    fun `unicode and emoji content round-trips across GroupText and PeerPresence`() {
        val presence = AppPayload.PeerPresence(
            displayName = "Shreya 🚀",
            department = "ISE · Year 3",
            role = "CR",
            campus = "JSSATE Bengaluru",
            sentAtEpochMs = 100L
        )
        val group = AppPayload.GroupText(
            clientMessageId = "g-1",
            roomId = "room-1",
            roomName = "ISE Lab Team 💻",
            senderName = "Shreya 🚀",
            senderRole = "CR",
            body = "Demo starts at 3:00 PM! ✅",
            sentAtEpochMs = 200L
        )

        assertThat(AppPayloadCodec.decode(AppPayloadCodec.encode(presence))).isEqualTo(presence)
        assertThat(AppPayloadCodec.decode(AppPayloadCodec.encode(group))).isEqualTo(group)
    }

    @Test
    fun `worst-case random base64 file chunk fits comfortably inside max payload`() {
        val randomBytes = ByteArray(AppPayloadCodec.FILE_CHUNK_RAW_BYTES) { (it * 31).toByte() }
        val encodedB64 = Base64.getEncoder().encodeToString(randomBytes)
        val chunk = AppPayload.FileChunk(
            transferId = "tx-1234567890",
            chunkIndex = 41,
            totalChunks = 43,
            dataBase64 = encodedB64
        )

        val wireBytes = AppPayloadCodec.encode(chunk)
        assertThat(wireBytes.size).isLessThan(ProtocolLimits.DEFAULT_MAX_PAYLOAD_SIZE_BYTES)
        assertThat(AppPayloadCodec.decode(wireBytes)).isEqualTo(chunk)
    }

    @Test
    fun `payload exceeding 4020 bytes throws IllegalArgumentException`() {
        val note = AppPayload.SharedNoteBroadcast(
            noteId = "n-1",
            category = "ISE / CS",
            title = "Huge Note",
            description = "Desc",
            content = "A".repeat(ProtocolLimits.DEFAULT_MAX_PAYLOAD_SIZE_BYTES),
            authorName = "Author",
            sizeBytes = 5000L,
            sentAtEpochMs = 1L
        )

        assertThrows(IllegalArgumentException::class.java) {
            AppPayloadCodec.encode(note)
        }
    }
}
