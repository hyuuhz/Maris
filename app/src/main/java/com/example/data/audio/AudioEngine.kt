package com.example.data.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

data class PlaybackUiState(
    val activeMessageId: String? = null,
    val isPlaying: Boolean = false,
    val progress: Float = 0f,
    val durationMs: Long = 0L
)

data class RecordedAudioResult(
    val file: File,
    val wavBytes: ByteArray,
    val durationMs: Long
)

data class ParsedPcmWav(
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val rawBytes: ByteArray,
    val dataOffset: Int,
    val dataSize: Int,
    val durationMs: Long
) {
    val pcmBytes: ByteArray
        get() = rawBytes.copyOfRange(dataOffset, (dataOffset + dataSize).coerceAtMost(rawBytes.size))
}

object WavCodec {
    fun isWavFormat(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        return bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'A'.code.toByte() &&
            bytes[10] == 'V'.code.toByte() &&
            bytes[11] == 'E'.code.toByte()
    }

    fun pcmToWav(pcmData: ByteArray, sampleRate: Int, channels: Int = 1, bitsPerSample: Int = 16): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val dataSize = pcmData.size
        val totalSize = 36 + dataSize

        val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(totalSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16) // PCM chunk size
        buffer.putShort(1.toShort()) // PCM format
        buffer.putShort(channels.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(byteRate)
        buffer.putShort(blockAlign.toShort())
        buffer.putShort(bitsPerSample.toShort())
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)
        buffer.put(pcmData)
        return buffer.array()
    }

    fun parsePcmWav(wavBytes: ByteArray): ParsedPcmWav? {
        if (!isWavFormat(wavBytes) || wavBytes.size < 44) return null
        val bb = ByteBuffer.wrap(wavBytes).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        var audioFormat = 0
        var channels = 1
        var sampleRate = 24000
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0

        while (offset + 8 <= wavBytes.size) {
            val chunkId = String(wavBytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = bb.getInt(offset + 4)
            val payloadStart = offset + 8
            if (chunkSize < 0 || payloadStart + chunkSize > wavBytes.size) {
                if (chunkId == "data" && payloadStart < wavBytes.size) {
                    dataOffset = payloadStart
                    dataSize = wavBytes.size - payloadStart
                }
                break
            }
            when (chunkId) {
                "fmt " -> if (chunkSize >= 16) {
                    audioFormat = bb.getShort(payloadStart).toInt() and 0xFFFF
                    channels = (bb.getShort(payloadStart + 2).toInt() and 0xFFFF).coerceIn(1, 2)
                    sampleRate = bb.getInt(payloadStart + 4).coerceIn(8000, 96000)
                    bitsPerSample = bb.getShort(payloadStart + 14).toInt() and 0xFFFF
                }
                "data" -> {
                    dataOffset = payloadStart
                    dataSize = chunkSize
                    break
                }
            }
            val paddedSize = if (chunkSize % 2 == 1) chunkSize + 1 else chunkSize
            offset = payloadStart + paddedSize
        }

        if (audioFormat != 1 || dataOffset < 0 || dataSize <= 0) return null
        if (bitsPerSample != 16 && bitsPerSample != 8) return null
        val boundedDataSize = dataSize.coerceAtMost((wavBytes.size - dataOffset).coerceAtLeast(0))
        if (boundedDataSize <= 0) return null
        val bytesPerSample = (bitsPerSample / 8) * channels
        val durationMs = estimatePcmDurationMs(boundedDataSize, sampleRate = sampleRate, bytesPerSample = bytesPerSample)
        return ParsedPcmWav(
            sampleRate = sampleRate,
            channels = channels,
            bitsPerSample = bitsPerSample,
            rawBytes = wavBytes,
            dataOffset = dataOffset,
            dataSize = boundedDataSize,
            durationMs = durationMs.coerceAtLeast(1L)
        )
    }

    fun estimatePcmDurationMs(pcmByteCount: Int, sampleRate: Int = 24000, bytesPerSample: Int = 2): Long {
        if (pcmByteCount <= 0 || sampleRate <= 0 || bytesPerSample <= 0) return 0L
        return (pcmByteCount.toLong() * 1000L) / (sampleRate.toLong() * bytesPerSample)
    }

    fun normalizeQuietPcm16IfNeeded(pcmBytes: ByteArray): ByteArray {
        val sampleCount = pcmBytes.size / 2
        if (sampleCount <= 0) return pcmBytes

        var peak = 0
        for (i in 0 until sampleCount) {
            val low = pcmBytes[i * 2].toInt() and 0xFF
            val high = pcmBytes[i * 2 + 1].toInt() shl 8
            val sample = (high or low).toShort().toInt()
            val absSample = kotlin.math.abs(sample)
            if (absSample > peak) peak = absSample
        }

        // Only boost genuinely quiet mobile voice recordings; leave silence or normal volume untouched
        if (peak < 100 || peak >= 7000) return pcmBytes

        val gain = (18000.0 / peak.toDouble()).coerceIn(1.0, 8.0)
        val out = ByteArray(pcmBytes.size)
        for (i in 0 until sampleCount) {
            val low = pcmBytes[i * 2].toInt() and 0xFF
            val high = pcmBytes[i * 2 + 1].toInt() shl 8
            val sample = (high or low).toShort().toInt()
            val scaled = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i * 2] = (scaled and 0xFF).toByte()
            out[i * 2 + 1] = ((scaled shr 8) and 0xFF).toByte()
        }
        return out
    }
}

class AudioCacheManager(context: Context) {
    private val cacheDir = File(context.applicationContext.filesDir, "voice_cache")
    private val canonicalCachePrefix: String by lazy {
        cacheDir.canonicalPath + File.separator
    }
    private val knownCachedIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val _cacheWarmTick = MutableStateFlow(0)
    val cacheWarmTick: StateFlow<Int> = _cacheWarmTick.asStateFlow()

    @Volatile
    private var indexWarmed = false

    private fun ensureCacheDir() {
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
        }
    }

    fun warmCacheIndexAndPrune() {
        ensureCacheDir()
        cacheDir.listFiles { file ->
            file.isFile && file.name.endsWith(".wav") && file.length() > 44
        }?.forEach { file ->
            knownCachedIds.add(file.nameWithoutExtension)
        }
        indexWarmed = true
        pruneOldFiles()
        _cacheWarmTick.value = _cacheWarmTick.value + 1
    }

    fun fileForMessage(messageId: String): File {
        ensureCacheDir()
        val sanitized = sanitizeMessageId(messageId)
        val target = File(cacheDir, "$sanitized.wav")
        val canonicalTarget = target.canonicalPath
        require(canonicalTarget.startsWith(canonicalCachePrefix)) {
            "Caminho de cache inválido fora do diretório permitido."
        }
        return target
    }

    fun hasAudio(messageId: String): Boolean {
        val sanitized = runCatching { sanitizeMessageId(messageId) }.getOrNull() ?: return false
        return knownCachedIds.contains(sanitized)
    }

    fun saveWav(messageId: String, wavBytes: ByteArray): File {
        ensureCacheDir()
        val sanitized = sanitizeMessageId(messageId)
        val target = fileForMessage(sanitized)
        FileOutputStream(target).use { it.write(wavBytes) }
        if (wavBytes.size > 44) {
            knownCachedIds.add(sanitized)
        }
        return target
    }

    fun pruneOldFiles(maxFiles: Int = 80, maxTotalBytes: Long = 40L * 1024 * 1024) {
        if (!cacheDir.exists()) return
        val files = cacheDir.listFiles { file ->
            file.isFile && file.name.endsWith(".wav") && !file.name.startsWith("voice_preview_")
        }?.sortedBy { it.lastModified() }?.toMutableList() ?: return

        var totalBytes = files.sumOf { it.length() }
        while (files.size > maxFiles || totalBytes > maxTotalBytes) {
            val oldest = files.removeFirstOrNull() ?: break
            val len = oldest.length()
            if (oldest.delete()) {
                totalBytes = (totalBytes - len).coerceAtLeast(0L)
                knownCachedIds.remove(oldest.nameWithoutExtension)
            }
        }
    }

    fun clearAll() {
        cacheDir.listFiles()?.forEach { it.delete() }
        knownCachedIds.clear()
        _cacheWarmTick.value = _cacheWarmTick.value + 1
    }

    companion object {
        fun sanitizeMessageId(rawId: String): String {
            val trimmed = rawId.trim()
            require(trimmed.isNotEmpty()) { "ID de áudio vazio." }
            val safe = trimmed.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(128)
            require(safe.isNotEmpty() && safe != "." && safe != "..") {
                "ID de áudio inválido."
            }
            return safe
        }
    }
}

class VoiceRecorder(
    private val scope: CoroutineScope,
    private val audioManager: AudioManager? = null
) {
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT

    private var activeSampleRate = 16000
    private var audioRecord: AudioRecord? = null
    private var automaticGainControl: AutomaticGainControl? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var recordingJob: Job? = null
    private var pcmBuffer = ByteArrayOutputStream()
    private var startedAtMs: Long = 0L

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    private val lifecycleMutex = Mutex()

    @SuppressLint("MissingPermission")
    suspend fun startRecording(): Boolean = lifecycleMutex.withLock {
        if (_isRecording.value) return@withLock false

        withContext(Dispatchers.IO) {
            // Ensure mobile mic is not trapped in a previous communication/call mode
            try {
                val am = audioManager
                if (am != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        am.clearCommunicationDevice()
                    } else {
                        @Suppress("DEPRECATION")
                        am.isSpeakerphoneOn = false
                    }
                    if (am.mode != AudioManager.MODE_NORMAL) {
                        am.mode = AudioManager.MODE_NORMAL
                    }
                }
            } catch (e: Exception) {
                Log.w("VoiceRecorder", "Could not reset AudioManager mode before recording", e)
            }

            val candidateRates = listOf(16000, 44100, 48000)
            val candidateSources = listOf(
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.DEFAULT,
                MediaRecorder.AudioSource.VOICE_COMMUNICATION
            )

            var initializedRecorder: AudioRecord? = null
            var chosenRate = 16000

            for (rate in candidateRates) {
                val minBufSize = AudioRecord.getMinBufferSize(rate, channelConfig, audioFormat)
                if (minBufSize <= 0) continue
                val bufferBytes = (minBufSize * 3).coerceAtLeast(8192)
                for (source in candidateSources) {
                    val candidate = try {
                        AudioRecord(source, rate, channelConfig, audioFormat, bufferBytes)
                    } catch (e: Exception) {
                        Log.w("VoiceRecorder", "AudioRecord constructor failed for rate=$rate source=$source", e)
                        null
                    }
                    if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                        initializedRecorder = candidate
                        chosenRate = rate
                        break
                    } else {
                        try {
                            candidate?.release()
                        } catch (_: Exception) {
                        }
                    }
                }
                if (initializedRecorder != null) break
            }

            val recorder = initializedRecorder ?: run {
                Log.e("VoiceRecorder", "Could not initialize AudioRecord with any supported configuration.")
                return@withContext false
            }

            try {
                activeSampleRate = chosenRate
                synchronized(pcmBuffer) {
                    pcmBuffer = ByteArrayOutputStream()
                }
                startedAtMs = System.currentTimeMillis()
                recorder.startRecording()
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    Log.e("VoiceRecorder", "AudioRecord did not enter RECORDSTATE_RECORDING.")
                    recorder.release()
                    return@withContext false
                }

                try {
                    if (AutomaticGainControl.isAvailable()) {
                        automaticGainControl = AutomaticGainControl.create(recorder.audioSessionId)?.apply {
                            enabled = true
                        }
                    }
                } catch (_: Exception) {
                }
                try {
                    if (NoiseSuppressor.isAvailable()) {
                        noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply {
                            enabled = true
                        }
                    }
                } catch (_: Exception) {
                }

                audioRecord = recorder
                _isRecording.value = true

                val chunkBytes = ((chosenRate * 2) / 25).coerceIn(1024, 4096) and 0xFFFFFFFE.toInt()
                recordingJob = scope.launch(Dispatchers.IO) {
                    val byteBuffer = ByteArray(chunkBytes)
                    var totalBytesWritten = 0
                    var lastUiUpdateMs = 0L
                    val maxPcmBytes = MAX_RECORDING_PCM_BYTES

                    while (isActive && _isRecording.value) {
                        val read = recorder.read(byteBuffer, 0, byteBuffer.size, AudioRecord.READ_NON_BLOCKING)
                        if (read > 0) {
                            val evenBytes = read and 0xFFFFFFFE.toInt()
                            val bytesToAppend = evenBytes.coerceAtMost((maxPcmBytes - totalBytesWritten).coerceAtLeast(0))
                            if (bytesToAppend > 0) {
                                synchronized(pcmBuffer) {
                                    pcmBuffer.write(byteBuffer, 0, bytesToAppend)
                                }
                                totalBytesWritten += bytesToAppend
                            }

                            val now = System.currentTimeMillis()
                            if (now - lastUiUpdateMs >= 45L && bytesToAppend >= 2) {
                                val sampleCount = bytesToAppend / 2
                                var sumSquares = 0.0
                                for (i in 0 until sampleCount) {
                                    val low = byteBuffer[i * 2].toInt() and 0xFF
                                    val high = byteBuffer[i * 2 + 1].toInt() shl 8
                                    val sample = (high or low).toShort().toDouble()
                                    sumSquares += sample * sample
                                }
                                val rms = sqrt(sumSquares / sampleCount).toFloat() / 9000f
                                _amplitude.value = rms.coerceIn(0f, 1f)
                                _elapsedMs.value = now - startedAtMs
                                lastUiUpdateMs = now
                            }
                            if (totalBytesWritten >= maxPcmBytes) {
                                Log.w("VoiceRecorder", "Max recording buffer limit reached ($maxPcmBytes bytes)")
                                break
                            }
                        } else if (read < 0) {
                            Log.w("VoiceRecorder", "AudioRecord.read returned error code: $read")
                            break
                        } else {
                            val now = System.currentTimeMillis()
                            if (now - lastUiUpdateMs >= 90L) {
                                _elapsedMs.value = now - startedAtMs
                                lastUiUpdateMs = now
                            }
                            delay(15L)
                        }
                    }
                }
                true
            } catch (e: CancellationException) {
                try {
                    recorder.release()
                } catch (_: Exception) {
                }
                cleanup()
                throw e
            } catch (e: Exception) {
                Log.e("VoiceRecorder", "Failed to start recording", e)
                try {
                    recorder.release()
                } catch (_: Exception) {
                }
                cleanup()
                false
            }
        }
    }

    suspend fun stopAndSave(outputFile: File): RecordedAudioResult? = lifecycleMutex.withLock {
        if (!_isRecording.value) return@withLock null
        _isRecording.value = false
        withContext(Dispatchers.IO) {
            recordingJob?.join()
            recordingJob = null

            // Drain any remaining hardware-buffered frames right before stopping
            val recorder = audioRecord
            if (recorder != null) {
                val drainBuf = ByteArray(2048)
                var drainPasses = 0
                while (drainPasses < 6) {
                    val read = try {
                        recorder.read(drainBuf, 0, drainBuf.size, AudioRecord.READ_NON_BLOCKING)
                    } catch (_: Exception) {
                        0
                    }
                    if (read <= 0) break
                    val evenBytes = read and 0xFFFFFFFE.toInt()
                    if (evenBytes > 0) {
                        synchronized(pcmBuffer) {
                            if (pcmBuffer.size() < MAX_RECORDING_PCM_BYTES) {
                                pcmBuffer.write(drainBuf, 0, evenBytes)
                            }
                        }
                    }
                    drainPasses++
                }
            }

            val durationMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(300L)

            try {
                audioRecord?.stop()
            } catch (_: Exception) {
            }
            val sampleRateUsed = activeSampleRate
            val rawPcmBytes = synchronized(pcmBuffer) { pcmBuffer.toByteArray() }
            cleanup()

            if (rawPcmBytes.size < 320) {
                return@withContext null
            }

            val normalizedPcm = WavCodec.normalizeQuietPcm16IfNeeded(rawPcmBytes)
            val wavBytes = WavCodec.pcmToWav(normalizedPcm, sampleRate = sampleRateUsed)
            FileOutputStream(outputFile).use { it.write(wavBytes) }
            RecordedAudioResult(file = outputFile, wavBytes = wavBytes, durationMs = durationMs)
        }
    }

    fun cancelRecording() {
        _isRecording.value = false
        val jobToJoin = recordingJob
        recordingJob = null
        jobToJoin?.cancel()
        scope.launch(NonCancellable + Dispatchers.IO) {
            lifecycleMutex.withLock {
                try {
                    jobToJoin?.join()
                } catch (_: Exception) {
                }
                try {
                    audioRecord?.stop()
                } catch (_: Exception) {
                }
                cleanup()
            }
        }
    }

    private fun cleanup() {
        try {
            automaticGainControl?.release()
        } catch (_: Exception) {
        }
        automaticGainControl = null
        try {
            noiseSuppressor?.release()
        } catch (_: Exception) {
        }
        noiseSuppressor = null
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
        synchronized(pcmBuffer) {
            pcmBuffer = ByteArrayOutputStream()
        }
        _amplitude.value = 0f
        _elapsedMs.value = 0L
    }

    private companion object {
        const val MAX_RECORDING_PCM_BYTES = 10 * 1024 * 1024 // ~10MB cap to prevent OOM
    }
}

class VoicePlayer(
    private val scope: CoroutineScope,
    private val audioManager: AudioManager? = null
) {
    private val playbackMutex = Mutex()
    private val sessionCounter = AtomicLong(0L)
    private var focusRequest: AudioFocusRequest? = null
    private var mediaPlayer: MediaPlayer? = null
    private var audioTrack: AudioTrack? = null
    private var playbackJob: Job? = null
    @Volatile
    private var isPausedFlag = false

    private val _playbackState = MutableStateFlow(PlaybackUiState())
    val playbackState: StateFlow<PlaybackUiState> = _playbackState.asStateFlow()

    fun togglePlay(messageId: String, file: File) {
        val current = _playbackState.value
        if (current.activeMessageId == messageId && current.isPlaying) {
            pause()
            return
        }
        if (current.activeMessageId == messageId && !current.isPlaying && (audioTrack != null || mediaPlayer != null)) {
            resume()
            return
        }
        playFile(messageId, file)
    }

    fun playFile(messageId: String, file: File) {
        val token = sessionCounter.incrementAndGet()
        isPausedFlag = false
        playbackJob?.cancel()
        _playbackState.value = PlaybackUiState(
            activeMessageId = messageId,
            isPlaying = true,
            progress = 0f,
            durationMs = 0L
        )

        playbackJob = scope.launch(Dispatchers.IO) {
            playbackMutex.withLock {
                if (token != sessionCounter.get() || !isActive) return@withLock

                releaseCurrentOutputsOnIo()
                if (!file.exists() || file.length() <= 44L) {
                    if (_playbackState.value.activeMessageId == messageId) {
                        _playbackState.value = PlaybackUiState()
                    }
                    return@withLock
                }

                val wavBytes = try {
                    file.readBytes()
                } catch (e: Exception) {
                    Log.e("VoicePlayer", "Failed reading audio file", e)
                    if (_playbackState.value.activeMessageId == messageId) {
                        _playbackState.value = PlaybackUiState()
                    }
                    return@withLock
                }

                if (token != sessionCounter.get() || !isActive) return@withLock

                val parsedWav = WavCodec.parsePcmWav(wavBytes)
                if (parsedWav != null) {
                    runPcmPlaybackOnIo(messageId, parsedWav, token)
                } else {
                    runMediaPlayerOnIo(messageId, file, token)
                }
            }
        }
    }

    private suspend fun runPcmPlaybackOnIo(
        messageId: String,
        wav: ParsedPcmWav,
        token: Long
    ) {
        _playbackState.value = PlaybackUiState(
            activeMessageId = messageId,
            isPlaying = true,
            progress = 0f,
            durationMs = wav.durationMs
        )

        var track: AudioTrack? = null
        try {
            requestAudioFocus()
            prepareAudioManagerMode()

            val channelMask = if (wav.channels == 2) {
                AudioFormat.CHANNEL_OUT_STEREO
            } else {
                AudioFormat.CHANNEL_OUT_MONO
            }
            val encoding = if (wav.bitsPerSample == 8) {
                AudioFormat.ENCODING_PCM_8BIT
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
            val minBuf = AudioTrack.getMinBufferSize(wav.sampleRate, channelMask, encoding)
                .coerceAtLeast(4096)

            val activeTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(encoding)
                        .setSampleRate(wav.sampleRate)
                        .setChannelMask(channelMask)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            track = activeTrack
            activeTrack.setVolume(1.0f)
            activeTrack.play()
            audioTrack = activeTrack

            val raw = wav.rawBytes
            val startOffset = wav.dataOffset
            val endOffset = (wav.dataOffset + wav.dataSize).coerceAtMost(raw.size)
            val totalBytes = (endOffset - startOffset).coerceAtLeast(1)
            val bytesPerFrame = (wav.channels * (wav.bitsPerSample / 8)).coerceAtLeast(1)
            val totalFrames = (totalBytes / bytesPerFrame).coerceAtLeast(1)
            val chunkSize = minBuf.coerceAtLeast(2048)

            var cursor = startOffset
            var lastProgressEmitMs = 0L

            while (coroutineContext.isActive && token == sessionCounter.get() && cursor < endOffset) {
                if (isPausedFlag) {
                    delay(50L)
                    continue
                }
                val toWrite = (endOffset - cursor).coerceAtMost(chunkSize)
                val written = activeTrack.write(raw, cursor, toWrite)
                if (written > 0) {
                    cursor += written
                    val now = System.currentTimeMillis()
                    if (now - lastProgressEmitMs >= 60L || cursor >= endOffset) {
                        val frac = ((cursor - startOffset).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        if (token == sessionCounter.get()) {
                            _playbackState.value = PlaybackUiState(
                                activeMessageId = messageId,
                                isPlaying = !isPausedFlag,
                                progress = frac,
                                durationMs = wav.durationMs
                            )
                        }
                        lastProgressEmitMs = now
                    }
                } else if (written < 0) {
                    Log.e("VoicePlayer", "AudioTrack.write failed with code $written")
                    break
                } else {
                    delay(10L)
                }
            }

            // Drain buffered audio cleanly via playbackHeadPosition so final syllables aren't clipped
            var lastHead = -1
            var stalledMs = 0L
            var drainElapsedMs = 0L
            val maxDrainMs = (wav.durationMs + 1500L).coerceIn(1500L, 12000L)
            while (coroutineContext.isActive && token == sessionCounter.get() && drainElapsedMs < maxDrainMs) {
                if (isPausedFlag) {
                    delay(50L)
                    continue
                }
                val head = activeTrack.playbackHeadPosition
                if (head >= totalFrames) {
                    break
                }
                if (head == lastHead) {
                    stalledMs += 30L
                    if (stalledMs >= 300L) break
                } else {
                    lastHead = head
                    stalledMs = 0L
                }
                delay(30L)
                drainElapsedMs += 30L
            }
            if (coroutineContext.isActive && token == sessionCounter.get() && !isPausedFlag) {
                delay(45L)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("VoicePlayer", "AudioTrack playback failed", e)
        } finally {
            withContext(NonCancellable) {
                releaseAudioTrack(track)
                if (audioTrack === track) audioTrack = null
                abandonAudioFocus()
                if (token == sessionCounter.get() && _playbackState.value.activeMessageId == messageId) {
                    _playbackState.value = PlaybackUiState()
                }
            }
        }
    }

    private suspend fun runMediaPlayerOnIo(
        messageId: String,
        file: File,
        token: Long
    ) {
        var player: MediaPlayer? = null
        try {
            requestAudioFocus()
            prepareAudioManagerMode()

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val activePlayer = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(file.absolutePath)
                setVolume(1.0f, 1.0f)
                prepare()
            }
            player = activePlayer
            if (token != sessionCounter.get() || !coroutineContext.isActive) {
                return
            }

            var completed = false
            activePlayer.setOnErrorListener { _, what, extra ->
                Log.e("VoicePlayer", "MediaPlayer error what=$what extra=$extra")
                completed = true
                true
            }
            activePlayer.setOnCompletionListener {
                completed = true
            }

            activePlayer.start()
            mediaPlayer = activePlayer
            val totalDuration = activePlayer.duration.toLong().coerceAtLeast(1L)
            _playbackState.value = PlaybackUiState(
                activeMessageId = messageId,
                isPlaying = true,
                progress = 0f,
                durationMs = totalDuration
            )

            while (coroutineContext.isActive && token == sessionCounter.get() && !completed) {
                if (!isPausedFlag && activePlayer.isPlaying) {
                    val pos = activePlayer.currentPosition.toFloat()
                    val frac = (pos / totalDuration.toFloat()).coerceIn(0f, 1f)
                    _playbackState.value = _playbackState.value.copy(
                        activeMessageId = messageId,
                        isPlaying = true,
                        progress = frac
                    )
                }
                delay(60L)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("VoicePlayer", "Error playing audio file via MediaPlayer", e)
        } finally {
            withContext(NonCancellable) {
                try {
                    player?.stop()
                } catch (_: Exception) {
                }
                try {
                    player?.release()
                } catch (_: Exception) {
                }
                if (mediaPlayer === player) mediaPlayer = null
                abandonAudioFocus()
                if (token == sessionCounter.get() && _playbackState.value.activeMessageId == messageId) {
                    _playbackState.value = PlaybackUiState()
                }
            }
        }
    }

    private fun releaseCurrentOutputsOnIo() {
        releaseAudioTrack(audioTrack)
        audioTrack = null
        releaseMediaPlayer()
        abandonAudioFocus()
    }

    private fun prepareAudioManagerMode() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            }
            if (am.mode != AudioManager.MODE_NORMAL) {
                am.mode = AudioManager.MODE_NORMAL
            }
        } catch (e: Exception) {
            Log.w("VoicePlayer", "Could not reset AudioManager mode", e)
        }
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(null)
        }
    }

    private fun pause() {
        try {
            audioTrack?.let {
                isPausedFlag = true
                _playbackState.value = _playbackState.value.copy(isPlaying = false)
                scope.launch(Dispatchers.IO) {
                    runCatching { it.pause() }
                }
                return
            }
            mediaPlayer?.let { mp ->
                isPausedFlag = true
                _playbackState.value = _playbackState.value.copy(isPlaying = false)
                scope.launch(Dispatchers.IO) {
                    runCatching { mp.pause() }
                }
            }
        } catch (_: Exception) {
            stop()
        }
    }

    private fun resume() {
        val current = _playbackState.value
        if (current.activeMessageId == null) return
        try {
            audioTrack?.let {
                isPausedFlag = false
                _playbackState.value = current.copy(isPlaying = true)
                scope.launch(Dispatchers.IO) {
                    requestAudioFocus()
                    runCatching { it.play() }
                }
                return
            }
            mediaPlayer?.let { mp ->
                isPausedFlag = false
                _playbackState.value = current.copy(isPlaying = true)
                scope.launch(Dispatchers.IO) {
                    requestAudioFocus()
                    runCatching { mp.start() }
                }
            }
        } catch (_: Exception) {
            stop()
        }
    }

    fun stop() {
        sessionCounter.incrementAndGet()
        isPausedFlag = false
        val jobToCancel = playbackJob
        playbackJob = null
        jobToCancel?.cancel()
        _playbackState.value = PlaybackUiState()
        scope.launch(NonCancellable + Dispatchers.IO) {
            playbackMutex.withLock {
                releaseCurrentOutputsOnIo()
            }
        }
    }

    private fun releaseAudioTrack(track: AudioTrack?) {
        if (track == null) return
        try {
            track.pause()
            track.flush()
            track.stop()
        } catch (_: Exception) {
        }
        try {
            track.release()
        } catch (_: Exception) {
        }
    }

    private fun releaseMediaPlayer() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
    }
}
