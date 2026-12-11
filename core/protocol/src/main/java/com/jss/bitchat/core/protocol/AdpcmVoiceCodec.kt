package com.jss.bitchat.core.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin 4:1 IMA-ADPCM voice codec and binary L2CAP voice packet framer.
 *
 * Carrying explicit ([prevSample], [stepIndex]) predictor state inside every packet
 * allows any single packet dropped over Bluetooth to never desynchronize later frames.
 */
object AdpcmVoiceCodec {

    private val INDEX_TABLE = intArrayOf(
        -1, -1, -1, -1, 2, 4, 6, 8,
        -1, -1, -1, -1, 2, 4, 6, 8
    )

    private val STEP_TABLE = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
        19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
        50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
        130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
        337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
        876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
        5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
        15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    )

    const val L2CAP_MAGIC_0: Byte = 0x4A.toByte() // 'J'
    const val L2CAP_MAGIC_1: Byte = 0x56.toByte() // 'V'
    const val L2CAP_HEADER_BYTES: Int = 15
    const val MAX_AUDIO_PAYLOAD_BYTES: Int = 4096

    data class AdpcmState(
        val prevSample: Int = 0,
        val stepIndex: Int = 0
    )

    data class EncodedFrame(
        val data: ByteArray,
        val sampleCount: Int,
        val initialPrevSample: Int,
        val initialStepIndex: Int,
        val nextState: AdpcmState
    )

    data class L2capAudioPacket(
        val sequence: Int,
        val sampleRateHz: Int,
        val sampleCount: Int,
        val prevSample: Int,
        val stepIndex: Int,
        val adpcmBytes: ByteArray
    )

    fun encode(
        pcm: ShortArray,
        sampleCount: Int = pcm.size,
        initialState: AdpcmState = AdpcmState()
    ): EncodedFrame {
        require(sampleCount in 0..pcm.size) { "Invalid sampleCount=$sampleCount for pcm size=${pcm.size}" }
        var predictor = initialState.prevSample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        var index = initialState.stepIndex.coerceIn(0, STEP_TABLE.lastIndex)
        val startPredictor = predictor
        val startIndex = index

        val out = ByteArray((sampleCount + 1) / 2)
        var outPos = 0
        var lowNibbleReady = false
        var currentByte = 0

        for (i in 0 until sampleCount) {
            val sample = pcm[i].toInt()
            var diff = sample - predictor
            var code = 0
            if (diff < 0) {
                code = 8
                diff = -diff
            }

            val step = STEP_TABLE[index]
            var delta = step shr 3
            if (diff >= step) {
                code = code or 4
                diff -= step
                delta += step
            }
            if (diff >= (step shr 1)) {
                code = code or 2
                diff -= (step shr 1)
                delta += (step shr 1)
            }
            if (diff >= (step shr 2)) {
                code = code or 1
                delta += (step shr 2)
            }

            predictor = if ((code and 8) != 0) predictor - delta else predictor + delta
            predictor = predictor.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            index = (index + INDEX_TABLE[code]).coerceIn(0, STEP_TABLE.lastIndex)

            if (!lowNibbleReady) {
                currentByte = code and 0x0F
                lowNibbleReady = true
            } else {
                out[outPos++] = (currentByte or ((code and 0x0F) shl 4)).toByte()
                lowNibbleReady = false
            }
        }
        if (lowNibbleReady) {
            out[outPos] = currentByte.toByte()
        }

        return EncodedFrame(
            data = out,
            sampleCount = sampleCount,
            initialPrevSample = startPredictor,
            initialStepIndex = startIndex,
            nextState = AdpcmState(prevSample = predictor, stepIndex = index)
        )
    }

    fun decode(
        data: ByteArray,
        sampleCount: Int,
        prevSample: Int,
        stepIndex: Int
    ): ShortArray {
        if (sampleCount <= 0 || data.isEmpty()) return ShortArray(0)
        val maxSamples = minOf(sampleCount, data.size * 2)
        val pcm = ShortArray(maxSamples)
        var predictor = prevSample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        var index = stepIndex.coerceIn(0, STEP_TABLE.lastIndex)

        for (i in 0 until maxSamples) {
            val packed = data[i ushr 1].toInt() and 0xFF
            val code = if ((i and 1) == 0) (packed and 0x0F) else (packed ushr 4)
            val step = STEP_TABLE[index]

            var delta = step shr 3
            if ((code and 4) != 0) delta += step
            if ((code and 2) != 0) delta += (step shr 1)
            if ((code and 1) != 0) delta += (step shr 2)

            predictor = if ((code and 8) != 0) predictor - delta else predictor + delta
            predictor = predictor.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            index = (index + INDEX_TABLE[code]).coerceIn(0, STEP_TABLE.lastIndex)

            pcm[i] = predictor.toShort()
        }
        return pcm
    }

    fun encodeL2capPacket(packet: L2capAudioPacket): ByteArray {
        require(packet.adpcmBytes.size <= MAX_AUDIO_PAYLOAD_BYTES) {
            "Audio payload too large: ${packet.adpcmBytes.size}"
        }
        val buf = ByteBuffer.allocate(L2CAP_HEADER_BYTES + packet.adpcmBytes.size)
            .order(ByteOrder.BIG_ENDIAN)
        buf.put(L2CAP_MAGIC_0)
        buf.put(L2CAP_MAGIC_1)
        buf.putInt(packet.sequence)
        buf.putShort(packet.sampleRateHz.toShort())
        buf.putShort(packet.sampleCount.toShort())
        buf.putShort(packet.prevSample.toShort())
        buf.put(packet.stepIndex.coerceIn(0, STEP_TABLE.lastIndex).toByte())
        buf.putShort(packet.adpcmBytes.size.toShort())
        buf.put(packet.adpcmBytes)
        return buf.array()
    }

    fun decodeL2capHeader(headerBytes: ByteArray): L2capHeader? {
        if (headerBytes.size < L2CAP_HEADER_BYTES) return null
        val buf = ByteBuffer.wrap(headerBytes, 0, L2CAP_HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
        if (buf.get() != L2CAP_MAGIC_0 || buf.get() != L2CAP_MAGIC_1) return null
        val sequence = buf.getInt()
        val sampleRateHz = buf.getShort().toInt() and 0xFFFF
        val sampleCount = buf.getShort().toInt() and 0xFFFF
        val prevSample = buf.getShort().toInt()
        val stepIndex = buf.get().toInt() and 0xFF
        val payloadSize = buf.getShort().toInt() and 0xFFFF
        if (payloadSize == 0 || payloadSize > MAX_AUDIO_PAYLOAD_BYTES) return null
        return L2capHeader(
            sequence = sequence,
            sampleRateHz = sampleRateHz,
            sampleCount = sampleCount,
            prevSample = prevSample,
            stepIndex = stepIndex,
            payloadSize = payloadSize
        )
    }

    data class L2capHeader(
        val sequence: Int,
        val sampleRateHz: Int,
        val sampleCount: Int,
        val prevSample: Int,
        val stepIndex: Int,
        val payloadSize: Int
    )
}
