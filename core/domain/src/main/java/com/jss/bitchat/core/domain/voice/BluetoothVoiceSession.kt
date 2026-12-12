package com.jss.bitchat.core.domain.voice

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import androidx.core.content.ContextCompat
import com.jss.bitchat.core.bluetooth.BleL2capVoiceSocket
import com.jss.bitchat.core.domain.model.VoiceTransportMode
import com.jss.bitchat.core.protocol.AdpcmVoiceCodec
import com.jss.bitchat.core.protocol.AppPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Owns live duplex Android Bluetooth voice capture, IMA-ADPCM compression/playback,
 * acoustic echo cancellation, and dual-path transport:
 * 1. Primary streaming BLE L2CAP CoC socket when connected,
 * 2. Automatic low-latency fallback over BLE GATT CONTROL frames (`CallAudioFrame`).
 */
class BluetoothVoiceSession(
    private val context: Context,
    val callId: String,
    private val sendGattAudio: suspend (AppPayload.CallAudioFrame) -> Unit,
    private val onTransportChanged: (VoiceTransportMode) -> Unit,
    private val onTxPacket: () -> Unit,
    private val onRxPacket: (VoiceTransportMode) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val closed = AtomicBoolean(false)
    private val muted = AtomicBoolean(false)
    private val speakerOn = AtomicBoolean(true)
    private val audioStarted = AtomicBoolean(false)
    private val txSequence = AtomicInteger(0)

    private val gattTxQueue = Channel<AppPayload.CallAudioFrame>(
        capacity = 3,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private var toneJob: Job? = null
    @Volatile
    private var ringtone: Ringtone? = null
    private var captureJob: Job? = null
    private var gattDrainJob: Job? = null
    private var l2capReadJob: Job? = null

    @Volatile
    private var l2capServer: BleL2capVoiceSocket.ServerHandle? = null

    @Volatile
    private var l2capSocket: BluetoothSocket? = null

    @Volatile
    private var l2capOut: BufferedOutputStream? = null

    private var audioTrack: AudioTrack? = null
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var savedAudioMode: Int? = null
    private val playbackLock = Any()

    fun hasRecordAudioPermission(): Boolean {
        return runCatching {
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun startRingingTone(incoming: Boolean) {
        if (closed.get() || audioStarted.get()) return
        stopRingingTone()
        if (incoming) {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val systemRingtone = uri?.let { runCatching { RingtoneManager.getRingtone(context, it) }.getOrNull() }
            if (systemRingtone != null) {
                systemRingtone.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                ringtone = systemRingtone
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    systemRingtone.isLooping = true
                }
                runCatching { systemRingtone.play() }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                    toneJob = scope.launch {
                        while (isActive && !closed.get() && !audioStarted.get()) {
                            delay(1_000L)
                            if (ringtone === systemRingtone && !systemRingtone.isPlaying) {
                                runCatching { systemRingtone.play() }
                            }
                        }
                    }
                }
                return
            }
        }
        toneJob = scope.launch {
            val stream = if (incoming) AudioManager.STREAM_RING else AudioManager.STREAM_VOICE_CALL
            val tone = runCatching { ToneGenerator(stream, 45) }.getOrNull() ?: return@launch
            try {
                while (isActive && !closed.get() && !audioStarted.get()) {
                    runCatching { tone.startTone(ToneGenerator.TONE_SUP_RINGTONE, 450) }
                    delay(2_400L)
                }
            } finally {
                runCatching {
                    tone.stopTone()
                    tone.release()
                }
            }
        }
    }

    fun stopRingingTone() {
        toneJob?.cancel()
        toneJob = null
        runCatching { ringtone?.stop() }
        ringtone = null
    }

    fun setMuted(isMuted: Boolean) {
        muted.set(isMuted)
    }

    fun setSpeakerphone(enabled: Boolean) {
        speakerOn.set(enabled)
        applySpeakerRouting(enabled)
    }

    fun setL2capServer(handle: BleL2capVoiceSocket.ServerHandle?) {
        l2capServer = handle
    }

    fun attachL2capSocket(socket: BluetoothSocket) {
        if (closed.get()) {
            runCatching { socket.close() }
            return
        }
        val prev = l2capSocket
        if (prev != null && prev !== socket) {
            runCatching { prev.close() }
        }
        val stream = runCatching { BufferedOutputStream(socket.outputStream, 2048) }.getOrNull()
        if (stream == null) {
            runCatching { socket.close() }
            return
        }
        l2capSocket = socket
        l2capOut = stream
        onTransportChanged(VoiceTransportMode.L2CAP_HD)
        startL2capReader(socket)
    }

    fun startVoiceAudio(): Boolean {
        if (closed.get()) return false
        if (!audioStarted.compareAndSet(false, true)) return hasRecordAudioPermission()

        stopRingingTone()
        configureAudioManager()
        initAudioTrack()

        if (l2capSocket == null) {
            onTransportChanged(VoiceTransportMode.GATT_MESH)
        }

        gattDrainJob = scope.launch {
            for (frame in gattTxQueue) {
                if (closed.get()) break
                if (l2capSocket != null) continue
                runCatching {
                    sendGattAudio(frame)
                    onTxPacket()
                }
            }
        }

        val micOk = hasRecordAudioPermission()
        if (micOk) {
            startMicCapture()
        }
        return micOk
    }

    fun retryMicCaptureIfPermitted(): Boolean {
        if (closed.get() || !hasRecordAudioPermission()) return false
        if (captureJob?.isActive == true) return true
        startMicCapture()
        return true
    }

    fun onIncomingGattAudio(frame: AppPayload.CallAudioFrame) {
        if (closed.get() || frame.callId != callId) return
        val compressed = runCatching { Base64.getDecoder().decode(frame.dataBase64) }.getOrNull() ?: return
        val pcm = AdpcmVoiceCodec.decode(
            data = compressed,
            sampleCount = frame.sampleCount,
            prevSample = frame.prevSample,
            stepIndex = frame.stepIndex
        )
        playPcm(pcm)
        if (l2capSocket == null) {
            onRxPacket(VoiceTransportMode.GATT_MESH)
        } else {
            onRxPacket(VoiceTransportMode.L2CAP_HD)
        }
    }

    private fun startL2capReader(socket: BluetoothSocket) {
        l2capReadJob?.cancel()
        l2capReadJob = scope.launch {
            val header = ByteArray(AdpcmVoiceCodec.L2CAP_HEADER_BYTES)
            runCatching {
                val input = DataInputStream(BufferedInputStream(socket.inputStream, 2048))
                while (isActive && !closed.get()) {
                    input.readFully(header)
                    val parsed = AdpcmVoiceCodec.decodeL2capHeader(header) ?: break
                    val payload = ByteArray(parsed.payloadSize)
                    input.readFully(payload)
                    val pcm = AdpcmVoiceCodec.decode(
                        data = payload,
                        sampleCount = parsed.sampleCount,
                        prevSample = parsed.prevSample,
                        stepIndex = parsed.stepIndex
                    )
                    playPcm(pcm)
                    onRxPacket(VoiceTransportMode.L2CAP_HD)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMicCapture() {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES * 2)

        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, FRAME_SAMPLES * 4)
            )
        }.getOrNull() ?: return

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            return
        }

        audioRecord = record
        runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true }
            }
        }

        captureJob = scope.launch {
            val pcm = ShortArray(FRAME_SAMPLES)
            try {
                record.startRecording()
                while (isActive && !closed.get()) {
                    val read = record.read(pcm, 0, FRAME_SAMPLES)
                    if (read <= 0) {
                        delay(15L)
                        continue
                    }
                    if (muted.get()) continue

                    val encoded = AdpcmVoiceCodec.encode(pcm, sampleCount = read)
                    val seq = txSequence.getAndIncrement()
                    val socketStream = l2capOut
                    if (socketStream != null) {
                        val wire = AdpcmVoiceCodec.encodeL2capPacket(
                            AdpcmVoiceCodec.L2capAudioPacket(
                                sequence = seq,
                                sampleRateHz = SAMPLE_RATE_HZ,
                                sampleCount = encoded.sampleCount,
                                prevSample = encoded.initialPrevSample,
                                stepIndex = encoded.initialStepIndex,
                                adpcmBytes = encoded.data
                            )
                        )
                        try {
                            socketStream.write(wire)
                            socketStream.flush()
                            onTxPacket()
                        } catch (_: IOException) {
                            l2capOut = null
                            runCatching { l2capSocket?.close() }
                            l2capSocket = null
                            onTransportChanged(VoiceTransportMode.GATT_MESH)
                        }
                    } else {
                        val b64 = Base64.getEncoder().encodeToString(encoded.data)
                        gattTxQueue.trySend(
                            AppPayload.CallAudioFrame(
                                callId = callId,
                                seq = seq,
                                sampleRateHz = SAMPLE_RATE_HZ,
                                sampleCount = encoded.sampleCount,
                                prevSample = encoded.initialPrevSample,
                                stepIndex = encoded.initialStepIndex,
                                dataBase64 = b64
                            )
                        )
                    }
                }
            } catch (_: CancellationException) {
                // Expected on call teardown.
            } catch (_: Exception) {
                // Keep call safe if audio device stops unexpectedly.
            }
        }
    }

    private fun configureAudioManager() {
        runCatching {
            val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            savedAudioMode = manager.mode
            manager.mode = AudioManager.MODE_IN_COMMUNICATION
            applySpeakerRouting(speakerOn.get())
        }
    }

    private fun applySpeakerRouting(enabled: Boolean) {
        runCatching {
            val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (enabled) {
                    val speaker = manager.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) {
                        manager.setCommunicationDevice(speaker)
                    }
                } else {
                    val earpiece = manager.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                    if (earpiece != null) {
                        manager.setCommunicationDevice(earpiece)
                    } else {
                        manager.clearCommunicationDevice()
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                manager.isSpeakerphoneOn = enabled
            }
        }
    }

    private fun initAudioTrack() {
        synchronized(playbackLock) {
            if (audioTrack != null) return
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(FRAME_SAMPLES * 2)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE_HZ)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(maxOf(minBuf, FRAME_SAMPLES * 8))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return

            if (track.state == AudioTrack.STATE_INITIALIZED) {
                runCatching { track.play() }
                audioTrack = track
            } else {
                runCatching { track.release() }
            }
        }
    }

    private fun playPcm(pcm: ShortArray) {
        if (pcm.isEmpty() || closed.get()) return
        synchronized(playbackLock) {
            val track = audioTrack ?: return
            runCatching {
                track.write(pcm, 0, pcm.size)
            }
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        stopRingingTone()
        gattTxQueue.close()
        captureJob?.cancel()
        gattDrainJob?.cancel()
        l2capReadJob?.cancel()

        runCatching { l2capOut?.close() }
        l2capOut = null
        runCatching { l2capSocket?.close() }
        l2capSocket = null
        runCatching { l2capServer?.close() }
        l2capServer = null

        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null

        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null

        synchronized(playbackLock) {
            runCatching {
                audioTrack?.pause()
                audioTrack?.flush()
                audioTrack?.stop()
                audioTrack?.release()
            }
            audioTrack = null
        }

        runCatching {
            val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                manager.clearCommunicationDevice()
            }
            savedAudioMode?.let { manager.mode = it }
        }
        scope.cancel()
    }

    companion object {
        const val SAMPLE_RATE_HZ = 8_000
        const val FRAME_SAMPLES = 480 // 60 ms per frame = 240 ADPCM bytes
    }
}
