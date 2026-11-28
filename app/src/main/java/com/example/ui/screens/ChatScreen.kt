package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ChatMessage
import com.example.data.model.MessageKind
import com.example.data.model.MessageSender
import com.example.data.model.UiState
import com.example.ui.components.GlowingOrb
import com.example.ui.theme.AppTheme
import com.example.ui.viewmodel.CompanionViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    viewModel: CompanionViewModel,
    onOpenVoiceChat: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMemories: () -> Unit
) {
    val palette = AppTheme.palette
    val context = LocalContext.current
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val isAiTyping by viewModel.isAiTyping.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecording.collectAsStateWithLifecycle()
    val recordingElapsedMs by viewModel.recordingElapsedMs.collectAsStateWithLifecycle()
    val isTranscribingVoice by viewModel.isTranscribingVoice.collectAsStateWithLifecycle()
    val synthesizingMessageId by viewModel.synthesizingMessageId.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val cacheWarmTick by viewModel.cacheWarmTick.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val lastFailedUserText by viewModel.lastFailedUserText.collectAsStateWithLifecycle()
    val deepThinkingOverride by viewModel.deepThinkingOverride.collectAsStateWithLifecycle()
    val recordingAmplitude by viewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val isQuotaReached by viewModel.isQuotaReached.collectAsStateWithLifecycle()

    val isDeepThinkingActive = deepThinkingOverride ?: profileState?.deepThinkingDefault ?: false

    var messageDraft by rememberSaveable { mutableStateOf("") }
    var micPermissionError by remember { mutableStateOf<String?>(null) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionError = null
            viewModel.startVoiceNoteRecording()
        } else {
            micPermissionError = "Permissão de microfone necessária para enviar áudio."
        }
    }

    fun startRecordingWithPermission() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            micPermissionError = null
            viewModel.startVoiceNoteRecording()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val listState = rememberLazyListState()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val totalCount = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalCount == 0 || lastVisible >= totalCount - 3
        }
    }

    var didInitialScroll by remember { mutableStateOf(false) }
    LaunchedEffect(messages.size, isAiTyping) {
        val total = messages.size + if (isAiTyping) 1 else 0
        if (total > 0) {
            if (!didInitialScroll) {
                didInitialScroll = true
                listState.scrollToItem(total - 1)
            } else if (isNearBottom) {
                listState.animateScrollToItem(total - 1)
            }
        }
    }

    LaunchedEffect(streamingReply) {
        val total = messages.size + if (isAiTyping) 1 else 0
        if (total > 0 && isAiTyping && !streamingReply.isNullOrEmpty() && isNearBottom) {
            listState.scrollToItem(total - 1)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
        ) {
            // Minimalist Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlowingOrb(
                    modifier = Modifier.size(42.dp),
                    isActive = isAiTyping || playbackState.isPlaying
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hyu",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            isTranscribingVoice -> "ouvindo seu áudio..."
                            isAiTyping -> "digitando..."
                            else -> "IA criada por Hyu"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isAiTyping || isTranscribingVoice) palette.primary else palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Live Voice Call button
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceElevated)
                        .border(
                            width = 1.2.dp,
                            brush = Brush.linearGradient(listOf(palette.secondary, palette.primary)),
                            shape = CircleShape
                        )
                        .clickable { onOpenVoiceChat() }
                        .testTag("open_voice_chat_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Conversar por voz em tempo real",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Memories quick icon
                IconButton(
                    onClick = onOpenMemories,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("open_memories_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Memórias de longo prazo",
                        tint = palette.mutedAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Settings button
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("open_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Configurações",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(palette.divider)
            )

            // Discreet AI transparency reminder
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "IA criada por Hyu (não é a pessoa real) • Privado para Mari",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Simple quota reached bar
            AnimatedVisibility(visible = isQuotaReached) {
                Surface(
                    color = palette.primary.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .border(1.dp, palette.primary.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Limite de mensagens atingido",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(palette.primary, palette.secondary)))
                                .clickable { viewModel.openPaymentSheet() }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("open_payment_button")
                        ) {
                            Text(
                                text = "Liberar",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.onPrimary
                            )
                        }
                    }
                }
            }

            // Error / Retry banner
            AnimatedVisibility(visible = !actionError.isNullOrBlank() || !micPermissionError.isNullOrBlank()) {
                val msg = micPermissionError ?: actionError.orEmpty()
                Surface(
                    color = palette.danger.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .border(1.dp, palette.danger.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (lastFailedUserText != null) {
                            IconButton(
                                onClick = { viewModel.retryLastFailedReply() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Tentar novamente",
                                    tint = palette.primary
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                micPermissionError = null
                                viewModel.clearError()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Fechar aviso",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Messages area
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (val state = messagesState) {
                    is UiState.Loading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = palette.primary, strokeWidth = 2.dp)
                        }
                    }
                    is UiState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.danger
                            )
                        }
                    }
                    is UiState.Success -> {
                        if (state.data.isEmpty() && !isAiTyping) {
                            EmptyConversationState(
                                onStartVoiceChat = onOpenVoiceChat,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(
                                    items = state.data,
                                    key = { it.id.ifBlank { "${it.sender}_${it.hashCode()}" } }
                                ) { msg ->
                                    val isActiveAudio = playbackState.activeMessageId == msg.id
                                    val isPlayingAudio = isActiveAudio && playbackState.isPlaying
                                    val audioProgress = if (isActiveAudio) playbackState.progress else 0f
                                    val cachedAudio = remember(
                                        msg.id,
                                        msg.audioDurationMs,
                                        synthesizingMessageId,
                                        cacheWarmTick
                                    ) {
                                        viewModel.hasCachedAudio(msg.id)
                                    }
                                    ChatMessageBubble(
                                        message = msg,
                                        isActiveAudio = isActiveAudio,
                                        isPlayingAudio = isPlayingAudio,
                                        audioProgress = audioProgress,
                                        isSynthesizing = synthesizingMessageId == msg.id,
                                        hasCachedAudio = cachedAudio,
                                        onToggleAudio = { viewModel.toggleAudioPlayback(msg) }
                                    )
                                }

                                if (isAiTyping) {
                                    item(key = "ai_typing_indicator") {
                                        TypingOrStreamingBubble(streamingText = streamingReply)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom composer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.background)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (isRecording) {
                    RecordingComposerBar(
                        elapsedMs = recordingElapsedMs,
                        amplitude = recordingAmplitude,
                        onCancel = { viewModel.cancelVoiceNoteRecording() },
                        onSend = { viewModel.finishAndSendVoiceNote() }
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .background(palette.surfaceElevated)
                            .border(1.dp, palette.border, RoundedCornerShape(28.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { viewModel.toggleDeepThinkingForSession() },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("deep_thinking_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = if (isDeepThinkingActive) {
                                    "Modo reflexão profunda ativado"
                                } else {
                                    "Ativar reflexão profunda"
                                },
                                tint = if (isDeepThinkingActive) palette.primary else palette.textMuted,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (messageDraft.isEmpty()) {
                                Text(
                                    text = if (isDeepThinkingActive) {
                                        "Manda algo pra pensar com calma..."
                                    } else {
                                        "Manda uma mensagem..."
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = palette.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = messageDraft,
                                onValueChange = { messageDraft = it },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
                                cursorBrush = SolidColor(palette.primary),
                                maxLines = 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("chat_message_input")
                            )
                        }

                        if (messageDraft.isBlank()) {
                            IconButton(
                                onClick = { startRecordingWithPermission() },
                                enabled = !isAiTyping && !isTranscribingVoice,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .testTag("record_voice_note_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Gravar mensagem de voz",
                                    tint = palette.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .padding(4.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(listOf(palette.primary, palette.secondary))
                                    )
                                    .clickable(enabled = !isAiTyping && !isTranscribingVoice) {
                                        val toSend = messageDraft
                                        messageDraft = ""
                                        viewModel.sendTextMessage(toSend)
                                    }
                                    .testTag("send_message_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Enviar mensagem",
                                    tint = palette.onPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyConversationState(
    onStartVoiceChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AppTheme.palette
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        GlowingOrb(modifier = Modifier.size(170.dp), isActive = false)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Oi, Mari",
            style = MaterialTheme.typography.headlineMedium,
            color = palette.textPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Pode mandar mensagem de texto, gravar um áudio ou abrir uma conversa por voz quando quiser.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        Surface(
            color = palette.surfaceElevated,
            shape = CircleShape,
            modifier = Modifier
                .border(
                    1.dp,
                    Brush.linearGradient(listOf(palette.primary, palette.secondary)),
                    CircleShape
                )
                .clip(CircleShape)
                .clickable { onStartVoiceChat() }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = palette.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Abrir conversa por voz",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textPrimary
                )
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    isActiveAudio: Boolean,
    isPlayingAudio: Boolean,
    audioProgress: Float,
    isSynthesizing: Boolean,
    hasCachedAudio: Boolean,
    onToggleAudio: () -> Unit
) {
    val palette = AppTheme.palette
    val isUser = message.senderEnum() == MessageSender.USER
    val showAudioBar = (!isUser && message.senderEnum() == MessageSender.AI) ||
        (isUser && message.kindEnum() == MessageKind.VOICE_NOTE && hasCachedAudio)

    val bubbleBg = if (isUser) palette.bubbleUser else palette.bubbleAi
    val bubbleText = if (isUser) palette.bubbleUserText else palette.bubbleAiText
    val bubbleSubText = if (isUser) palette.bubbleUserText.copy(alpha = 0.78f) else palette.textSecondary
    val bubbleTimeText = if (isUser) palette.bubbleUserText.copy(alpha = 0.65f) else palette.textMuted
    val audioAccent = if (isUser) palette.bubbleUserText else palette.primary

    val bubbleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (isUser) 20.dp else 6.dp,
        bottomEnd = if (isUser) 6.dp else 20.dp
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(bubbleShape)
                .background(bubbleBg)
                .border(
                    width = 1.dp,
                    color = if (isUser) palette.mutedAccent.copy(alpha = 0.35f) else palette.border,
                    shape = bubbleShape
                )
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            if (message.kindEnum() == MessageKind.LIVE_VOICE) {
                Text(
                    text = "conversa por voz",
                    style = MaterialTheme.typography.labelSmall,
                    color = audioAccent,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            if (showAudioBar) {
                val smoothProgress by animateFloatAsState(
                    targetValue = if (isActiveAudio) audioProgress else 0f,
                    animationSpec = tween(durationMillis = 75),
                    label = "audio_progress"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isUser) palette.bubbleUserText.copy(alpha = 0.14f)
                            else palette.surface.copy(alpha = 0.75f)
                        )
                        .clickable(enabled = !isSynthesizing) { onToggleAudio() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(audioAccent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSynthesizing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = audioAccent,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlayingAudio) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlayingAudio) "Pausar áudio" else "Ouvir áudio",
                                tint = audioAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        LinearProgressIndicator(
                            progress = { smoothProgress },
                            color = audioAccent,
                            trackColor = if (isUser) palette.bubbleUserText.copy(alpha = 0.25f) else palette.border,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val label = when {
                            isSynthesizing -> "gerando voz..."
                            message.audioDurationMs > 0L -> formatDuration(message.audioDurationMs)
                            isUser -> "seu áudio"
                            else -> "ouvir resposta"
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = bubbleSubText
                        )
                    }
                }
            }

            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = bubbleText
            )

            Spacer(modifier = Modifier.height(5.dp))

            Row(
                modifier = Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (message.usedDeepThinking) {
                    Text(
                        text = "reflexão",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) palette.bubbleUserText.copy(alpha = 0.8f) else palette.mutedAccent
                    )
                }
                val timeText = remember(message.createdAt) {
                    val date = message.createdAt?.toDate() ?: Date()
                    formatMessageTime(date)
                }
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = bubbleTimeText
                )
            }
        }
    }
}

@Composable
private fun TypingOrStreamingBubble(streamingText: String?) {
    val palette = AppTheme.palette
    val infiniteTransition = rememberInfiniteTransition(label = "typing")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .animateContentSize(animationSpec = tween(140))
                .clip(RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp))
                .background(palette.bubbleAi)
                .border(1.dp, palette.border, RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            if (!streamingText.isNullOrBlank()) {
                Text(
                    text = streamingText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.bubbleAiText
                )
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(3) { idx ->
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .graphicsLayer {
                                    alpha = if (idx % 2 == 0) dotAlpha else 1.25f - dotAlpha
                                }
                                .clip(CircleShape)
                                .background(palette.primary)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordingComposerBar(
    elapsedMs: Long,
    amplitude: Float,
    onCancel: () -> Unit,
    onSend: () -> Unit
) {
    val palette = AppTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.secondary.copy(alpha = 0.55f), RoundedCornerShape(28.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onCancel,
            modifier = Modifier
                .size(48.dp)
                .testTag("cancel_recording_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Cancelar gravação",
                tint = palette.danger
            )
        }

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val factors = remember { listOf(0.45f, 0.85f, 1f, 0.7f) }
                factors.forEach { factor ->
                    val barHeight by animateDpAsState(
                        targetValue = (6f + amplitude * 16f * factor).dp,
                        animationSpec = tween(durationMillis = 65),
                        label = "rec_bar"
                    )
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(barHeight)
                            .clip(CircleShape)
                            .background(palette.secondary)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Ouvindo • ${formatDuration(elapsedMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textPrimary
            )
        }

        Box(
            modifier = Modifier
                .size(48.dp)
                .padding(4.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(palette.primary, palette.secondary)))
                .clickable { onSend() }
                .testTag("send_recording_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Send,
                contentDescription = "Enviar áudio",
                tint = palette.onPrimary,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

private val timeFormatter = ThreadLocal.withInitial {
    SimpleDateFormat("HH:mm", Locale.getDefault())
}

private fun formatMessageTime(date: Date): String {
    return timeFormatter.get()?.format(date) ?: ""
}

private fun formatDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.getDefault(), "%d:%02d", min, sec)
}
