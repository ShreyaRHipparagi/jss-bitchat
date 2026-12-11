package com.jss.bitchat.core.protocol

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class AdpcmVoiceCodecTest {

    @Test
    fun `adpcm 4-to-1 encode and decode preserves speech waveform`() {
        val sampleCount = 480
        val input = ShortArray(sampleCount) { i ->
            (12_000.0 * sin(2.0 * PI * 440.0 * i / 8000.0)).toInt().toShort()
        }

        val encoded = AdpcmVoiceCodec.encode(input)
        assertThat(encoded.data.size).isEqualTo(sampleCount / 2)

        val decoded = AdpcmVoiceCodec.decode(
            data = encoded.data,
            sampleCount = encoded.sampleCount,
            prevSample = encoded.initialPrevSample,
            stepIndex = encoded.initialStepIndex
        )
        assertThat(decoded.size).isEqualTo(sampleCount)

        val meanAbsError = (0 until sampleCount)
            .map { abs(input[it].toInt() - decoded[it].toInt()) }
            .average()
        assertThat(meanAbsError).isLessThan(700.0)
    }

    @Test
    fun `l2cap binary voice packet round-trips cleanly`() {
        val sampleCount = 640
        val pcm = ShortArray(sampleCount) { i -> ((i * 53) % 10_000 - 5_000).toShort() }
        val encoded = AdpcmVoiceCodec.encode(pcm)

        val wire = AdpcmVoiceCodec.encodeL2capPacket(
            AdpcmVoiceCodec.L2capAudioPacket(
                sequence = 42,
                sampleRateHz = 16_000,
                sampleCount = encoded.sampleCount,
                prevSample = encoded.initialPrevSample,
                stepIndex = encoded.initialStepIndex,
                adpcmBytes = encoded.data
            )
        )
        assertThat(wire.size).isEqualTo(AdpcmVoiceCodec.L2CAP_HEADER_BYTES + encoded.data.size)

        val header = AdpcmVoiceCodec.decodeL2capHeader(wire)!!
        assertThat(header.sequence).isEqualTo(42)
        assertThat(header.sampleRateHz).isEqualTo(16_000)
        assertThat(header.sampleCount).isEqualTo(sampleCount)
        assertThat(header.payloadSize).isEqualTo(encoded.data.size)
    }
}
