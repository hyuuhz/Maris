package com.example.ui.viewmodel

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.CompanionAiService
import com.example.data.model.ChatMessage
import com.example.data.model.MaleVoice
import com.example.data.model.MemoryCategory
import com.example.data.model.MemoryConfidence
import com.example.data.model.MemoryItem
import com.example.data.repository.CompanionRepository
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveServerGoAway
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.Transcription
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.sqrt

enum class LiveVoiceStatus {
    IDLE,
    CONNECTING,
    ACTIVE,
    ERROR
}

@OptIn(PublicPreviewAPI::class)
class LiveVoiceViewModel(
    private val repository: CompanionRepository,
    private val aiService: CompanionAiService,
    private val currentUserId: String,
    private val audioManager: AudioManager? = null
) : ViewModel() {

    private var liveSession: LiveSession? = null

    private var inputStreamJob: Job? = null
    private var receiveStreamJob: Job? = null
    private var playbackStreamJob: Job? = null
    private var liveAudioRecord: AudioRecord? = null
    private var liveAudioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private val playbackQueue = ConcurrentLinkedQueue<ByteArray>()

    private val _status = MutableStateFlow(LiveVoiceStatus.IDLE)
    val status: StateFlow<LiveVoiceStatus> = _status.asStateFlow()

    private val _userTranscript = MutableStateFlow("")
    val userTranscript: StateFlow<String> = _userTranscript.asStateFlow()

    private val _aiTranscript = MutableStateFlow("")
    val aiTranscript: StateFlow<String> = _aiTranscript.asStateFlow()

    private val _liveAudioLevel = MutableStateFlow(0f)
    val liveAudioLevel: StateFlow<Float> = _liveAudioLevel.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _quotaReached = MutableStateFlow(false)
    val quotaReached: StateFlow<Boolean> = _quotaReached.asStateFlow()

    private val bufferLock = Any()
    private val fullUserBuffer = StringBuilder()
    private val fullAiBuffer = StringBuilder()

    @Volatile
    private var isEndingSession = false

    @OptIn(PublicPreviewAPI::class)
    fun startSession(
        memories: List<MemoryItem>,
        recentHistory: List<ChatMessage>,
        voiceName: String
    ) {
        if (_status.value == LiveVoiceStatus.CONNECTING || _status.value == LiveVoiceStatus.ACTIVE) {
            return
        }

        viewModelScope.launch {
            isEndingSession = false
            _status.value = LiveVoiceStatus.CONNECTING
            _errorMessage.value = null
            _quotaReached.value = false
            _liveAudioLevel.value = 0f
            synchronized(bufferLock) {
                fullUserBuffer.clear()
                fullAiBuffer.clear()
            }
            _userTranscript.value = ""
            _aiTranscript.value = ""

            try {
                withContext(Dispatchers.IO) {
                    configureVoiceAudioRouting()
                }
                val safeVoice = MaleVoice.fromName(voiceName).apiName
                val session = aiService.connectLiveVoiceSession(
                    memories = memories,
                    recentHistory = recentHistory,
                    voiceName = safeVoice
                )
                if (isEndingSession) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        runCatching { session.stopReceiving() }
                        runCatching { session.close() }
                        restoreAudioRouting()
                    }
                    return@launch
                }
                liveSession = session
                withContext(Dispatchers.IO) {
                    startMobileAudioPipeline(session)
                }
                _status.value = LiveVoiceStatus.ACTIVE
            } catch (e: CancellationException) {
                withContext(NonCancellable + Dispatchers.IO) {
                    stopAudioPipelines()
                    restoreAudioRouting()
                }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start Live API voice session", e)
                withContext(NonCancellable + Dispatchers.IO) {
                    stopAudioPipelines()
                    closeSessionSuspend()
                    restoreAudioRouting()
                }
                _status.value = LiveVoiceStatus.ERROR
                _errorMessage.value = if (aiService.isQuotaExceededError(e)) {
                    "O serviço de voz ao vivo está ocupado no momento. Tente novamente em instantes."
                } else {
                    e.localizedMessage ?: "Não foi possível iniciar a conversa por voz."
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMobileAudioPipeline(session: LiveSession) {
        stopAudioPipelines()
        playbackQueue.clear()

        val record = createMobileAudioRecord()
            ?: throw IllegalStateException("Não foi possível inicializar o microfone do celular.")
        val track = createMobileAudioTrack()

        liveAudioRecord = record
        liveAudioTrack = track

        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(record.audioSessionId)?.apply {
                    enabled = true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "AcousticEchoCanceler unavailable", e)
        }
        try {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(record.audioSessionId)?.apply {
                    enabled = true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "NoiseSuppressor unavailable", e)
        }

        // 1. Capture microphone frames and stream directly to Gemini Live API
        inputStreamJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                record.startRecording()
                val chunkBytes = 1280 // 40ms @ 16kHz 16-bit mono
                val readBuffer = ByteArray(chunkBytes)
                var lastLevelEmitMs = 0L

                while (isActive) {
                    val read = record.read(readBuffer, 0, readBuffer.size)
                    if (read > 0) {
                        val payload = if (read == readBuffer.size) {
                            readBuffer.copyOf()
                        } else {
                            readBuffer.copyOf(read)
                        }
                        session.sendAudioRealtime(InlineData(payload, "audio/pcm"))

                        val now = System.currentTimeMillis()
                        if (now - lastLevelEmitMs >= 50L) {
                            _liveAudioLevel.value = computePcm16Rms(payload, read)
                            lastLevelEmitMs = now
                        }
                    } else if (read < 0) {
                        Log.w(TAG, "Live AudioRecord read error: $read")
                        break
                    } else {
                        delay(10L)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live mic streaming failed", e)
            }
        }

        // 2. Receive Gemini Live audio responses and transcriptions
        receiveStreamJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                session.receive().collect { message ->
                    when (message) {
                        is LiveServerContent -> {
                            handleTranscription(message.inputTranscription, message.outputTranscription)
                            if (message.interrupted) {
                                playbackQueue.clear()
                                try {
                                    liveAudioTrack?.let { t ->
                                        t.pause()
                                        t.flush()
                                        t.play()
                                    }
                                } catch (_: Exception) {
                                }
                            }
                            val parts = message.content?.parts.orEmpty()
                            for (part in parts) {
                                if (part is InlineDataPart && part.inlineData.isNotEmpty()) {
                                    playbackQueue.add(part.inlineData)
                                }
                            }
                        }
                        is LiveServerGoAway -> {
                            Log.w(TAG, "Live session goAway received")
                        }
                        else -> Unit
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live receive stream ended", e)
                if (_status.value == LiveVoiceStatus.ACTIVE) {
                    _errorMessage.value = if (aiService.isQuotaExceededError(e)) {
                        "Chamada pausada por limite temporário do servidor. Toque para reconectar."
                    } else {
                        "Conexão de voz encerrada."
                    }
                    _status.value = LiveVoiceStatus.ERROR
                }
                withContext(NonCancellable + Dispatchers.IO) {
                    stopAudioPipelines()
                    closeSessionSuspend()
                    restoreAudioRouting()
                }
            }
        }

        // 3. Play queued 24kHz PCM audio through the user's selected output device
        playbackStreamJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                track.play()
                var lastLevelEmitMs = 0L
                while (isActive) {
                    val chunk = playbackQueue.poll()
                    if (chunk != null) {
                        var offset = 0
                        while (isActive && offset < chunk.size) {
                            val written = track.write(chunk, offset, chunk.size - offset)
                            if (written > 0) {
                                offset += written
                            } else if (written < 0) {
                                Log.e(TAG, "Live AudioTrack write failed: $written")
                                break
                            } else {
                                delay(8L)
                            }
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastLevelEmitMs >= 50L) {
                            _liveAudioLevel.value = maxOf(_liveAudioLevel.value * 0.7f, computePcm16Rms(chunk, chunk.size))
                            lastLevelEmitMs = now
                        }
                    } else {
                        if (_liveAudioLevel.value > 0.02f) {
                            _liveAudioLevel.value = (_liveAudioLevel.value * 0.85f).let { if (it < 0.02f) 0f else it }
                        }
                        delay(12L)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live playback loop failed", e)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createMobileAudioRecord(): AudioRecord? {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val bufferSize = (minBuf * 3).coerceAtLeast(8192)

        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.DEFAULT
        )

        for (source in sources) {
            val candidate = try {
                AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            } catch (e: Exception) {
                Log.w(TAG, "AudioRecord init failed for source=$source", e)
                null
            }
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate
            } else {
                try {
                    candidate?.release()
                } catch (_: Exception) {
                }
            }
        }
        return null
    }

    private fun createMobileAudioTrack(): AudioTrack {
        val sampleRate = 24000
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        track.setVolume(1.0f)
        return track
    }

    private fun computePcm16Rms(bytes: ByteArray, length: Int): Float {
        val sampleCount = (length / 2).coerceAtMost(bytes.size / 2)
        if (sampleCount <= 0) return 0f
        var sumSquares = 0.0
        for (i in 0 until sampleCount) {
            val low = bytes[i * 2].toInt() and 0xFF
            val high = bytes[i * 2 + 1].toInt() shl 8
            val sample = (high or low).toShort().toDouble()
            sumSquares += sample * sample
        }
        return (sqrt(sumSquares / sampleCount).toFloat() / 11000f).coerceIn(0f, 1f)
    }

    private fun configureVoiceAudioRouting() {
        val am = audioManager ?: return
        try {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val commDevices = am.availableCommunicationDevices
                val hasExternalDevice = commDevices.any { device ->
                    device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        device.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                if (!hasExternalDevice) {
                    val speaker = commDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) {
                        am.setCommunicationDevice(speaker)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                if (!am.isWiredHeadsetOn && !am.isBluetoothScoOn) {
                    am.isSpeakerphoneOn = true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to configure mobile audio routing", e)
        }
    }

    private fun restoreAudioRouting() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
            am.mode = AudioManager.MODE_NORMAL
        } catch (e: Exception) {
            Log.w(TAG, "Unable to restore audio routing", e)
        }
    }

    private fun stopAudioPipelines() {
        inputStreamJob?.cancel()
        inputStreamJob = null
        receiveStreamJob?.cancel()
        receiveStreamJob = null
        playbackStreamJob?.cancel()
        playbackStreamJob = null
        playbackQueue.clear()
        _liveAudioLevel.value = 0f

        try {
            echoCanceler?.release()
        } catch (_: Exception) {
        }
        echoCanceler = null
        try {
            noiseSuppressor?.release()
        } catch (_: Exception) {
        }
        noiseSuppressor = null

        try {
            liveAudioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            liveAudioRecord?.release()
        } catch (_: Exception) {
        }
        liveAudioRecord = null

        try {
            liveAudioTrack?.pause()
            liveAudioTrack?.flush()
            liveAudioTrack?.stop()
        } catch (_: Exception) {
        }
        try {
            liveAudioTrack?.release()
        } catch (_: Exception) {
        }
        liveAudioTrack = null
    }

    fun clearQuotaFlag() {
        _quotaReached.value = false
        if (_status.value == LiveVoiceStatus.ERROR) {
            _status.value = LiveVoiceStatus.IDLE
            _errorMessage.value = null
        }
    }

    private fun handleTranscription(input: Transcription?, output: Transcription?) {
        input?.text?.let { chunk ->
            val clean = chunk.trim()
            if (clean.isNotEmpty()) {
                val preview = synchronized(bufferLock) {
                    if (fullUserBuffer.length < MAX_TRANSCRIPT_CHARS) {
                        if (fullUserBuffer.isNotEmpty() && !chunk.startsWith(" ")) {
                            fullUserBuffer.append(' ')
                        }
                        val remaining = MAX_TRANSCRIPT_CHARS - fullUserBuffer.length
                        if (remaining > 0) {
                            fullUserBuffer.append(clean.take(remaining))
                        }
                    }
                    fullUserBuffer.toString().takeLast(160)
                }
                _userTranscript.value = preview
            }
        }
        output?.text?.let { chunk ->
            val clean = chunk.trim()
            if (clean.isNotEmpty()) {
                val preview = synchronized(bufferLock) {
                    if (fullAiBuffer.length < MAX_TRANSCRIPT_CHARS) {
                        if (fullAiBuffer.isNotEmpty() && !chunk.startsWith(" ")) {
                            fullAiBuffer.append(' ')
                        }
                        val remaining = MAX_TRANSCRIPT_CHARS - fullAiBuffer.length
                        if (remaining > 0) {
                            fullAiBuffer.append(clean.take(remaining))
                        }
                    }
                    fullAiBuffer.toString().takeLast(180)
                }
                _aiTranscript.value = preview
            }
        }
    }

    fun endSession(onFinished: () -> Unit = {}) {
        if (isEndingSession) {
            onFinished()
            return
        }
        isEndingSession = true

        val (userSaid, aiSaid) = synchronized(bufferLock) {
            val u = fullUserBuffer.toString().trim()
            val a = fullAiBuffer.toString().trim()
            fullUserBuffer.clear()
            fullAiBuffer.clear()
            u to a
        }

        _userTranscript.value = ""
        _aiTranscript.value = ""
        _liveAudioLevel.value = 0f
        _status.value = LiveVoiceStatus.IDLE

        // Return to caller immediately so UI back navigation never freezes waiting on network memory saving
        onFinished()

        viewModelScope.launch(NonCancellable + Dispatchers.IO) {
            try {
                stopAudioPipelines()
                closeSessionSuspend()
                restoreAudioRouting()
                if (userSaid.isNotBlank() || aiSaid.isNotBlank()) {
                    persistSessionMemories(userSaid, aiSaid)
                }
            } finally {
                isEndingSession = false
            }
        }
    }

    private suspend fun persistSessionMemories(userSaid: String, aiSaid: String) {
        if (userSaid.isBlank() && aiSaid.isBlank()) return

        // Live voice conversations are saved ONLY in long-term AI memory, never posted to text chat
        val existingMemories = repository.getMemoriesOnce(currentUserId)
        val extracted = aiService.extractMemoriesForLiveCall(
            userTranscript = userSaid,
            aiTranscript = aiSaid,
            existingMemories = existingMemories
        )

        var savedCount = 0
        for (update in extracted.toUpdate) {
            val res = repository.updateMemory(
                userId = currentUserId,
                memoryId = update.memoryId,
                content = update.content,
                category = update.category,
                confidence = update.confidence
            )
            if (res.isSuccess) savedCount++
        }
        for (create in extracted.toCreate) {
            val res = repository.addMemory(
                userId = currentUserId,
                content = create.content,
                category = create.category,
                confidence = create.confidence,
                sourceSnippet = create.sourceSnippet
            )
            if (res.isSuccess) savedCount++
        }

        // Guarantee live call is remembered even if extraction returns empty or hits a transient hiccup
        if (savedCount == 0 && userSaid.length >= 12) {
            val fallbackSummary = "Conversa por voz: ${userSaid.take(320)}"
            repository.addMemory(
                userId = currentUserId,
                content = fallbackSummary,
                category = MemoryCategory.ACONTECIMENTO,
                confidence = MemoryConfidence.CONFIRMED,
                sourceSnippet = userSaid.take(200)
            )
        }
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun closeSessionSuspend() {
        val session = liveSession ?: return
        liveSession = null
        try {
            session.stopReceiving()
        } catch (_: Exception) {
        }
        try {
            session.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing live session", e)
        }
    }

    @OptIn(PublicPreviewAPI::class)
    override fun onCleared() {
        super.onCleared()
        stopAudioPipelines()
        try {
            liveSession?.stopReceiving()
        } catch (_: Exception) {
        }
        restoreAudioRouting()
        liveSession = null
    }

    private companion object {
        const val TAG = "LiveVoiceVM"
        const val MAX_TRANSCRIPT_CHARS = 12_000
    }
}
