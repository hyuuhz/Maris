package com.example.ui.viewmodel

import android.content.SharedPreferences
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiEconomyPreferences
import com.example.data.ai.CompanionAiService
import com.example.data.ai.MariSeedPreferences
import com.example.data.audio.AudioCacheManager
import com.example.data.audio.PlaybackUiState
import com.example.data.audio.VoicePlayer
import com.example.data.audio.VoiceRecorder
import com.example.data.model.AppThemeOption
import com.example.data.model.ChatMessage
import com.example.data.model.MaleVoice
import com.example.data.model.MemoryCategory
import com.example.data.model.MemoryConfidence
import com.example.data.model.MemoryItem
import com.example.data.model.MessageKind
import com.example.data.model.MessageSender
import com.example.data.model.PlanTier
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.repository.CompanionRepository
import com.example.ui.theme.ThemePreferences
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class CompanionViewModel(
    private val repository: CompanionRepository,
    private val aiService: CompanionAiService,
    private val audioCache: AudioCacheManager,
    val currentUserId: String,
    audioManager: AudioManager? = null,
    private val connectivityManager: ConnectivityManager? = null,
    private val tempCacheDir: File? = null,
    private val themePrefs: SharedPreferences? = null,
    private val economyPrefs: SharedPreferences? = null,
    private val seedPrefs: SharedPreferences? = null
) : ViewModel() {

    private val voiceRecorder = VoiceRecorder(viewModelScope, audioManager)
    private val voicePlayer = VoicePlayer(viewModelScope, audioManager)

    val isRecording: StateFlow<Boolean> = voiceRecorder.isRecording
    val recordingAmplitude: StateFlow<Float> = voiceRecorder.amplitude
    val recordingElapsedMs: StateFlow<Long> = voiceRecorder.elapsedMs
    val playbackState: StateFlow<PlaybackUiState> = voicePlayer.playbackState
    val cacheWarmTick: StateFlow<Int> = audioCache.cacheWarmTick

    private var previewJob: Job? = null
    private var synthesisJob: Job? = null
    private var isSendingLock = false
    private var isStartingMicLock = false

    val profileState: StateFlow<UserProfile?> = repository.observeProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing profile", firestoreError ?: error)
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null
        )

    val messagesState: StateFlow<UiState<List<ChatMessage>>> = repository.observeMessages(currentUserId)
        .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing messages", rootError)
            emit(UiState.Error(rootError.message ?: "Erro ao carregar histórico de conversas."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val memoriesState: StateFlow<UiState<List<MemoryItem>>> = repository.observeMemories(currentUserId)
        .map<List<MemoryItem>, UiState<List<MemoryItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing memories", rootError)
            emit(UiState.Error(rootError.message ?: "Erro ao carregar memórias."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    private val _isAiTyping = MutableStateFlow(false)
    val isAiTyping: StateFlow<Boolean> = _isAiTyping.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _synthesizingMessageId = MutableStateFlow<String?>(null)
    val synthesizingMessageId: StateFlow<String?> = _synthesizingMessageId.asStateFlow()

    private val _previewingVoiceName = MutableStateFlow<String?>(null)
    val previewingVoiceName: StateFlow<String?> = _previewingVoiceName.asStateFlow()

    private val _isTranscribingVoice = MutableStateFlow(false)
    val isTranscribingVoice: StateFlow<Boolean> = _isTranscribingVoice.asStateFlow()

    private val _deepThinkingOverride = MutableStateFlow<Boolean?>(null)
    val deepThinkingOverride: StateFlow<Boolean?> = _deepThinkingOverride.asStateFlow()

    private val _economyMode = MutableStateFlow(
        economyPrefs?.let { AiEconomyPreferences.load(it) } ?: true
    )
    val economyMode: StateFlow<Boolean> = _economyMode.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _lastFailedUserText = MutableStateFlow<String?>(null)
    val lastFailedUserText: StateFlow<String?> = _lastFailedUserText.asStateFlow()

    private val _apiQuotaHit = MutableStateFlow(false)
    val isQuotaReached: StateFlow<Boolean> = combine(profileState, _apiQuotaHit) { profile, apiHit ->
        apiHit || (profile?.isQuotaReached() == true)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = false
    )

    private val _showPaymentSheet = MutableStateFlow(false)
    val showPaymentSheet: StateFlow<Boolean> = _showPaymentSheet.asStateFlow()

    private val _isProcessingPayment = MutableStateFlow(false)
    val isProcessingPayment: StateFlow<Boolean> = _isProcessingPayment.asStateFlow()

    private val _paymentSuccessMessage = MutableStateFlow<String?>(null)
    val paymentSuccessMessage: StateFlow<String?> = _paymentSuccessMessage.asStateFlow()

    init {
        viewModelScope.launch {
            val displayName = Firebase.auth.currentUser?.displayName ?: "Mari"
            repository.ensureProfileExists(currentUserId, displayName)
            if (seedPrefs == null || !MariSeedPreferences.isSeeded(seedPrefs, currentUserId)) {
                val seedResult = repository.seedMariBaselineMemoriesIfNeeded(currentUserId)
                if (seedResult.isSuccess && seedPrefs != null) {
                    MariSeedPreferences.markSeeded(seedPrefs, currentUserId)
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { audioCache.warmCacheIndexAndPrune() }
        }
    }

    fun isDeepThinkingEnabled(): Boolean {
        return _deepThinkingOverride.value ?: profileState.value?.deepThinkingDefault ?: false
    }

    fun toggleDeepThinkingForSession() {
        val next = !isDeepThinkingEnabled()
        _deepThinkingOverride.value = next
    }

    fun clearError() {
        _actionError.value = null
    }

    fun openPaymentSheet() {
        _paymentSuccessMessage.value = null
        _showPaymentSheet.value = true
    }

    fun dismissPaymentSheet() {
        if (_isProcessingPayment.value) return
        _showPaymentSheet.value = false
        _paymentSuccessMessage.value = null
    }

    fun completeQuotaPayment(planTier: PlanTier) {
        if (_isProcessingPayment.value) return
        viewModelScope.launch {
            _isProcessingPayment.value = true
            _actionError.value = null
            delay(450L)

            val profile = profileState.value
            val currentUsed = profile?.aiRepliesUsed ?: 0
            val currentLimit = profile?.aiReplyLimit ?: 200

            val result = repository.applyQuotaUpgrade(
                userId = currentUserId,
                planTier = planTier,
                currentUsed = currentUsed,
                currentLimit = currentLimit
            )
            _isProcessingPayment.value = false

            if (result.isSuccess) {
                _apiQuotaHit.value = false
                _paymentSuccessMessage.value = when (planTier) {
                    PlanTier.PACK_100 -> "+100 mensagens liberadas!"
                    PlanTier.UNLIMITED -> "Plano ilimitado ativado!"
                    PlanTier.FREE -> "Cota atualizada!"
                }
                delay(900L)
                _showPaymentSheet.value = false
                _paymentSuccessMessage.value = null

                // Retry pending message if Mari had tried sending right before hitting limit
                val pending = _lastFailedUserText.value
                if (!pending.isNullOrBlank() && !_isAiTyping.value) {
                    _lastFailedUserText.value = null
                    generateAndPersistAiReply(
                        userPrompt = pending,
                        forceAutoPlayAudio = profileState.value?.autoPlayVoiceReplies ?: true
                    )
                }
            } else {
                _actionError.value = "Não foi possível confirmar o plano agora. Tenta novamente."
            }
        }
    }

    fun hasCachedAudio(messageId: String): Boolean = audioCache.hasAudio(messageId)

    fun sendTextMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || isSendingLock || _isAiTyping.value || _isTranscribingVoice.value) return

        if (isQuotaReached.value) {
            _lastFailedUserText.value = text
            _showPaymentSheet.value = true
            return
        }

        if (!isDeviceOnline()) {
            _actionError.value = "Sem conexão com a internet. O chat por texto funciona apenas online."
            return
        }

        isSendingLock = true
        viewModelScope.launch {
            try {
                _actionError.value = null
                _lastFailedUserText.value = null

                val saveUserResult = repository.addMessage(
                    userId = currentUserId,
                    sender = MessageSender.USER,
                    text = text,
                    kind = MessageKind.TEXT
                )
                if (saveUserResult.isFailure) {
                    _actionError.value = "Não consegui salvar sua mensagem. Verifica sua conexão e tenta de novo."
                    return@launch
                }

                generateAndPersistAiReply(
                    userPrompt = text,
                    forceAutoPlayAudio = profileState.value?.autoPlayVoiceReplies ?: true,
                    excludeMessageId = saveUserResult.getOrNull()
                )
            } finally {
                isSendingLock = false
            }
        }
    }

    fun retryLastFailedReply() {
        val text = _lastFailedUserText.value ?: return
        if (_isAiTyping.value || isSendingLock) return
        if (isQuotaReached.value) {
            _showPaymentSheet.value = true
            return
        }
        viewModelScope.launch {
            _actionError.value = null
            _lastFailedUserText.value = null
            generateAndPersistAiReply(
                userPrompt = text,
                forceAutoPlayAudio = profileState.value?.autoPlayVoiceReplies ?: true
            )
        }
    }

    private fun isDeviceOnline(): Boolean {
        val cm = connectivityManager ?: return true
        return runCatching {
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    private fun isNetworkFailure(throwable: Throwable): Boolean {
        val chain = generateSequence(throwable) { it.cause }
        return chain.any { t ->
            t is java.net.UnknownHostException ||
                t is java.net.ConnectException ||
                t is java.net.SocketException ||
                (t.message?.contains("unable to resolve host", ignoreCase = true) == true) ||
                (t.message?.contains("network", ignoreCase = true) == true)
        }
    }

    fun startVoiceNoteRecording() {
        if (isStartingMicLock || _isAiTyping.value || _isTranscribingVoice.value || isRecording.value) return
        if (isQuotaReached.value) {
            _showPaymentSheet.value = true
            return
        }
        isStartingMicLock = true
        voicePlayer.stop()
        _actionError.value = null
        viewModelScope.launch {
            try {
                val started = voiceRecorder.startRecording()
                if (!started) {
                    _actionError.value = "Não foi possível acessar o microfone do celular. Verifica a permissão de áudio e tenta de novo."
                }
            } finally {
                isStartingMicLock = false
            }
        }
    }

    fun cancelVoiceNoteRecording() {
        voiceRecorder.cancelRecording()
    }

    fun finishAndSendVoiceNote() {
        if (_isTranscribingVoice.value) return
        viewModelScope.launch {
            val tempFile = withContext(Dispatchers.IO) {
                File.createTempFile("mari_voice_", ".wav", tempCacheDir)
            }
            val recorded = voiceRecorder.stopAndSave(tempFile)
            if (recorded == null) {
                withContext(Dispatchers.IO) { tempFile.delete() }
                _actionError.value = "Não captei áudio do microfone. Segure um pouco mais ou fale perto do celular e tente de novo."
                return@launch
            }

            if (!isDeviceOnline()) {
                withContext(Dispatchers.IO) { tempFile.delete() }
                _actionError.value = "Você está sem internet. A transcrição para texto e o chat funcionam apenas online."
                return@launch
            }

            _isTranscribingVoice.value = true
            _actionError.value = null
            try {
                val transcript = aiService.transcribeVoiceNote(recorded.wavBytes)
                if (transcript.contains("Áudio sem fala identificável", ignoreCase = true)) {
                    withContext(Dispatchers.IO) { tempFile.delete() }
                    _isTranscribingVoice.value = false
                    _actionError.value = "Não deu pra ouvir fala clara no áudio. Tenta gravar falando um pouco mais perto do celular."
                    return@launch
                }

                val saveResult = repository.addMessage(
                    userId = currentUserId,
                    sender = MessageSender.USER,
                    text = transcript,
                    kind = MessageKind.VOICE_NOTE,
                    audioDurationMs = recorded.durationMs
                )
                val userMsgId = saveResult.getOrNull()
                if (userMsgId != null) {
                    withContext(Dispatchers.IO) {
                        audioCache.saveWav(userMsgId, recorded.wavBytes)
                    }
                }
                withContext(Dispatchers.IO) { tempFile.delete() }
                _isTranscribingVoice.value = false

                if (saveResult.isFailure) {
                    _actionError.value = "Não consegui salvar sua mensagem de voz."
                    return@launch
                }

                // When Mari sends a voice note, always respond with voice audio too
                generateAndPersistAiReply(
                    userPrompt = "[Mensagem de voz de Mari transcrita]: $transcript",
                    forceAutoPlayAudio = true,
                    excludeMessageId = userMsgId
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Voice transcription timed out", e)
                withContext(Dispatchers.IO) { tempFile.delete() }
                _isTranscribingVoice.value = false
                _actionError.value = "O processamento do áudio demorou demais. Verifica sua conexão e tenta mandar de novo."
            } catch (e: CancellationException) {
                withContext(Dispatchers.IO) { tempFile.delete() }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice note processing failed", e)
                withContext(Dispatchers.IO) { tempFile.delete() }
                _isTranscribingVoice.value = false
                when {
                    aiService.isQuotaExceededError(e) -> {
                        _apiQuotaHit.value = true
                        _showPaymentSheet.value = true
                    }
                    isNetworkFailure(e) -> {
                        _actionError.value = "Sem conexão com a internet. A transcrição para texto funciona apenas online."
                    }
                    else -> {
                        _actionError.value = e.localizedMessage ?: "Erro ao transcrever o áudio."
                    }
                }
            }
        }
    }

    private suspend fun generateAndPersistAiReply(
        userPrompt: String,
        forceAutoPlayAudio: Boolean,
        excludeMessageId: String? = null
    ) {
        if (isQuotaReached.value) {
            _lastFailedUserText.value = userPrompt
            _showPaymentSheet.value = true
            return
        }

        _isAiTyping.value = true
        _streamingReply.value = ""

        val currentMessages = (messagesState.value as? UiState.Success)?.data.orEmpty()
        val currentMemories = (memoriesState.value as? UiState.Success)?.data.orEmpty()
        val isEconomy = _economyMode.value
        val useDeepThinking = aiService.shouldUseDeepThinking(
            userText = userPrompt,
            forceDeepThinking = isDeepThinkingEnabled(),
            economyMode = isEconomy
        )
        val selectedVoice = profileState.value?.preferredVoice ?: MaleVoice.UMBRIEL.apiName

        try {
            var finalReply = ""
            aiService.streamCompanionReply(
                userMessage = userPrompt,
                recentHistory = currentMessages,
                memories = currentMemories,
                useDeepThinking = useDeepThinking,
                economyMode = isEconomy,
                excludeMessageId = excludeMessageId
            ).collect { partial ->
                finalReply = partial
                _streamingReply.value = partial
            }

            val cleanReply = finalReply.trim()
            if (cleanReply.isEmpty()) {
                _actionError.value = "A resposta veio vazia. Tenta de novo."
                _lastFailedUserText.value = userPrompt
                return
            }

            val saveAiResult = repository.addMessage(
                userId = currentUserId,
                sender = MessageSender.AI,
                text = cleanReply,
                kind = MessageKind.VOICE_NOTE,
                audioDurationMs = 0L,
                usedDeepThinking = useDeepThinking,
                voiceName = selectedVoice
            )

            repository.incrementAiRepliesUsed(currentUserId)

            _streamingReply.value = null
            _isAiTyping.value = false

            val aiMessageId = saveAiResult.getOrNull()
            if (aiMessageId != null) {
                launchSpeechSynthesis(
                    messageId = aiMessageId,
                    text = cleanReply,
                    voiceName = selectedVoice,
                    autoPlay = forceAutoPlayAudio
                )
            }

            // Update long-term memory in background without blocking chat flow (skip trivial turns in economy mode)
            if (!isEconomy || aiService.shouldExtractMemories(userPrompt)) {
                launchMemoryExtraction(userPrompt, cleanReply, currentMemories)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI reply timed out", e)
            _streamingReply.value = null
            _isAiTyping.value = false
            _lastFailedUserText.value = userPrompt
            _actionError.value = "Demorou um pouco mais que o normal pra responder. Quer tentar de novo?"
        } catch (e: CancellationException) {
            _streamingReply.value = null
            _isAiTyping.value = false
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI reply generation failed", e)
            _streamingReply.value = null
            _isAiTyping.value = false
            _lastFailedUserText.value = userPrompt
            when {
                aiService.isQuotaExceededError(e) -> {
                    _apiQuotaHit.value = true
                    _showPaymentSheet.value = true
                }
                isNetworkFailure(e) -> {
                    _actionError.value = "Sem conexão com a internet. O chat funciona apenas online."
                }
                else -> {
                    _actionError.value = e.localizedMessage ?: "Falha de conexão ao gerar resposta."
                }
            }
        }
    }

    private fun launchSpeechSynthesis(
        messageId: String,
        text: String,
        voiceName: String,
        autoPlay: Boolean
    ) {
        synthesisJob?.cancel()
        synthesisJob = viewModelScope.launch {
            _synthesizingMessageId.value = messageId
            try {
                val audio = aiService.synthesizeMaleSpeech(text, voiceName)
                val savedFile = withContext(Dispatchers.IO) {
                    audioCache.saveWav(messageId, audio.wavBytes)
                }
                repository.updateMessageAudioMetadata(
                    userId = currentUserId,
                    messageId = messageId,
                    audioDurationMs = audio.durationMs,
                    voiceName = voiceName
                )
                if (autoPlay) {
                    voicePlayer.playFile(messageId, savedFile)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "TTS generation failed for $messageId", e)
                if (aiService.isQuotaExceededError(e)) {
                    _actionError.value = "O serviço de voz está temporariamente ocupado. Toque no play em instantes para ouvir."
                } else {
                    _actionError.value = "Não consegui gerar o áudio agora. Toque no play da mensagem para tentar ouvir."
                }
            } finally {
                if (_synthesizingMessageId.value == messageId) {
                    _synthesizingMessageId.value = null
                }
            }
        }
    }

    fun toggleAudioPlayback(message: ChatMessage) {
        if (message.id.isBlank()) return
        if (audioCache.hasAudio(message.id)) {
            voicePlayer.togglePlay(message.id, audioCache.fileForMessage(message.id))
            return
        }
        // If AI message audio isn't cached locally yet, generate it on demand via Gemini TTS
        if (message.senderEnum() == MessageSender.AI && _synthesizingMessageId.value == null) {
            val voice = message.voiceName.ifBlank {
                profileState.value?.preferredVoice ?: MaleVoice.UMBRIEL.apiName
            }
            launchSpeechSynthesis(
                messageId = message.id,
                text = message.text,
                voiceName = voice,
                autoPlay = true
            )
        }
    }

    private fun launchMemoryExtraction(
        userMessage: String,
        aiReply: String,
        existingMemories: List<MemoryItem>
    ) {
        viewModelScope.launch {
            val result = aiService.extractMemories(userMessage, aiReply, existingMemories)
            for (update in result.toUpdate) {
                repository.updateMemory(
                    userId = currentUserId,
                    memoryId = update.memoryId,
                    content = update.content,
                    category = update.category,
                    confidence = update.confidence
                )
            }
            for (create in result.toCreate) {
                repository.addMemory(
                    userId = currentUserId,
                    content = create.content,
                    category = create.category,
                    confidence = create.confidence,
                    sourceSnippet = create.sourceSnippet
                )
            }
        }
    }

    fun previewVoiceSample(voice: MaleVoice) {
        val previewId = "voice_preview_${voice.apiName}"
        val currentPlayback = playbackState.value
        if (currentPlayback.activeMessageId == previewId && currentPlayback.isPlaying) {
            voicePlayer.stop()
            return
        }
        previewJob?.cancel()
        if (audioCache.hasAudio(previewId)) {
            _previewingVoiceName.value = null
            voicePlayer.playFile(previewId, audioCache.fileForMessage(previewId))
            return
        }

        previewJob = viewModelScope.launch {
            _previewingVoiceName.value = voice.apiName
            try {
                val sampleText = "Oi Mari, tudo bem? Tô aqui com você."
                val audio = aiService.synthesizeMaleSpeech(sampleText, voice.apiName)
                val savedFile = withContext(Dispatchers.IO) {
                    audioCache.saveWav(previewId, audio.wavBytes)
                }
                voicePlayer.playFile(previewId, savedFile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice preview failed for ${voice.apiName}", e)
                _actionError.value = if (aiService.isQuotaExceededError(e)) {
                    "O serviço de voz está temporariamente ocupado. Tente ouvir a prévia em alguns segundos."
                } else {
                    "Não foi possível reproduzir o exemplo dessa voz agora."
                }
            } finally {
                if (_previewingVoiceName.value == voice.apiName) {
                    _previewingVoiceName.value = null
                }
            }
        }
    }

    fun stopAudioPlayback() {
        previewJob?.cancel()
        _previewingVoiceName.value = null
        voicePlayer.stop()
    }

    fun updateVoicePreference(voice: MaleVoice) {
        viewModelScope.launch {
            repository.updatePreferences(currentUserId, preferredVoice = voice)
        }
    }

    fun updateThemeOption(theme: AppThemeOption) {
        themePrefs?.let { ThemePreferences.save(it, theme) }
        viewModelScope.launch {
            repository.updatePreferences(currentUserId, themeOption = theme)
        }
    }

    fun updateAutoPlayPreference(enabled: Boolean) {
        viewModelScope.launch {
            repository.updatePreferences(currentUserId, autoPlayVoiceReplies = enabled)
        }
    }

    fun updateDeepThinkingDefault(enabled: Boolean) {
        _deepThinkingOverride.value = enabled
        viewModelScope.launch {
            repository.updatePreferences(currentUserId, deepThinkingDefault = enabled)
        }
    }

    fun updateEconomyMode(enabled: Boolean) {
        _economyMode.value = enabled
        economyPrefs?.let { AiEconomyPreferences.save(it, enabled) }
    }

    fun addOrUpdateMemory(
        memoryId: String?,
        content: String,
        category: MemoryCategory,
        confidence: MemoryConfidence
    ) {
        val clean = content.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val result = if (memoryId.isNullOrBlank()) {
                repository.addMemory(currentUserId, clean, category, confidence)
            } else {
                repository.updateMemory(currentUserId, memoryId, clean, category, confidence)
            }
            if (result.isFailure) {
                _actionError.value = "Não foi possível salvar a lembrança."
            }
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            val result = repository.deleteMemory(currentUserId, memoryId)
            if (result.isFailure) {
                _actionError.value = "Não foi possível apagar a lembrança."
            }
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            synthesisJob?.cancel()
            previewJob?.cancel()
            voicePlayer.stop()
            withContext(Dispatchers.IO) {
                audioCache.clearAll()
            }
            val result = repository.clearAllPrivateData(currentUserId)
            if (result.isFailure) {
                _actionError.value = "Erro ao apagar histórico e memórias."
            }
        }
    }

    fun stopAudioForSignOut() {
        synthesisJob?.cancel()
        previewJob?.cancel()
        _synthesizingMessageId.value = null
        _previewingVoiceName.value = null
        voicePlayer.stop()
        voiceRecorder.cancelRecording()
    }

    override fun onCleared() {
        super.onCleared()
        stopAudioForSignOut()
    }

    private companion object {
        const val TAG = "CompanionVM"
    }
}
