package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ChatMessage
import com.example.data.model.MemoryItem
import com.example.ui.components.GlowingOrb
import com.example.ui.theme.AppTheme
import com.example.ui.viewmodel.LiveVoiceStatus
import com.example.ui.viewmodel.LiveVoiceViewModel

private enum class VoiceCaptionMode {
    ERROR,
    CONNECTING,
    AI_SPEAKING,
    USER_SPEAKING,
    LISTENING,
    IDLE
}

@Composable
fun VoiceChatScreen(
    liveViewModel: LiveVoiceViewModel,
    memories: List<MemoryItem>,
    recentHistory: List<ChatMessage>,
    preferredVoiceName: String,
    onNavigateBackToChat: () -> Unit
) {
    val palette = AppTheme.palette
    val context = LocalContext.current
    val status by liveViewModel.status.collectAsStateWithLifecycle()
    val userTranscript by liveViewModel.userTranscript.collectAsStateWithLifecycle()
    val aiTranscript by liveViewModel.aiTranscript.collectAsStateWithLifecycle()
    val liveAudioLevel by liveViewModel.liveAudioLevel.collectAsStateWithLifecycle()
    val errorMessage by liveViewModel.errorMessage.collectAsStateWithLifecycle()

    var permissionDeniedMsg by remember { mutableStateOf<String?>(null) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedMsg = null
            liveViewModel.startSession(memories, recentHistory, preferredVoiceName)
        } else {
            permissionDeniedMsg = "Preciso da permissão do microfone para conversar por voz com você."
        }
    }

    fun handleMicPress() {
        when (status) {
            LiveVoiceStatus.ACTIVE -> {
                liveViewModel.endSession()
            }
            LiveVoiceStatus.CONNECTING -> Unit
            LiveVoiceStatus.IDLE, LiveVoiceStatus.ERROR -> {
                val hasPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasPermission) {
                    permissionDeniedMsg = null
                    liveViewModel.startSession(memories, recentHistory, preferredVoiceName)
                } else {
                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    BackHandler {
        liveViewModel.endSession {
            onNavigateBackToChat()
        }
    }

    val latestStatus by rememberUpdatedState(status)
    DisposableEffect(Unit) {
        onDispose {
            if (latestStatus == LiveVoiceStatus.ACTIVE || latestStatus == LiveVoiceStatus.CONNECTING) {
                liveViewModel.endSession()
            }
        }
    }

    val isCallActive = status == LiveVoiceStatus.ACTIVE
    val isConnecting = status == LiveVoiceStatus.CONNECTING
    val orbScale by animateFloatAsState(
        targetValue = when {
            isCallActive -> 1.0f + (liveAudioLevel * 0.08f)
            isConnecting -> 0.96f
            else -> 0.94f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "orb_scale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "voice_ambient")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )
    val haloExpand by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_expand"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .drawBehind {
                val glowCenter = Offset(size.width * 0.5f, size.height * 0.42f)
                val primaryAlpha = if (isCallActive) 0.24f + liveAudioLevel * 0.14f else 0.14f
                val secondaryAlpha = if (isCallActive) 0.20f else 0.10f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            palette.orbPrimary.copy(alpha = primaryAlpha),
                            palette.orbSecondary.copy(alpha = secondaryAlpha),
                            Color.Transparent
                        ),
                        center = glowCenter,
                        radius = size.maxDimension * 0.52f
                    ),
                    center = glowCenter,
                    radius = size.maxDimension * 0.52f
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimalist top bar with ONLY the left back arrow
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(palette.surfaceElevated.copy(alpha = 0.85f))
                        .border(1.dp, palette.border, CircleShape)
                        .clickable {
                            liveViewModel.endSession {
                                onNavigateBackToChat()
                            }
                        }
                        .testTag("voice_back_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Voltar para o chat",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.75f))

            // Central responsive Luminous Aurora Orb
            Box(
                modifier = Modifier.size(310.dp),
                contentAlignment = Alignment.Center
            ) {
                GlowingOrb(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = orbScale
                            scaleY = orbScale
                        },
                    isActive = isCallActive || isConnecting,
                    audioLevel = if (isCallActive) maxOf(0.18f, liveAudioLevel) else 0f
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Subtle state badge
            Surface(
                color = palette.surfaceElevated.copy(alpha = 0.78f),
                shape = CircleShape,
                modifier = Modifier.border(
                    width = 1.dp,
                    color = if (isCallActive) palette.primary.copy(alpha = 0.45f) else palette.border,
                    shape = CircleShape
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .graphicsLayer {
                                alpha = if (isCallActive || isConnecting) pulseAlpha else 0.7f
                            }
                            .clip(CircleShape)
                            .background(
                                when {
                                    !permissionDeniedMsg.isNullOrBlank() || !errorMessage.isNullOrBlank() -> palette.danger
                                    isCallActive -> palette.primary
                                    isConnecting -> palette.secondary
                                    else -> palette.textMuted
                                }
                            )
                    )
                    Text(
                        text = when {
                            !permissionDeniedMsg.isNullOrBlank() || !errorMessage.isNullOrBlank() -> "Atenção"
                            isConnecting -> "Conectando..."
                            isCallActive -> "Ao vivo"
                            else -> "Pronto para falar"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = palette.textPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Clean, balanced centered caption block (keyed only by mode so live words never flicker)
            val captionMode = when {
                !permissionDeniedMsg.isNullOrBlank() || !errorMessage.isNullOrBlank() -> VoiceCaptionMode.ERROR
                status == LiveVoiceStatus.CONNECTING -> VoiceCaptionMode.CONNECTING
                status == LiveVoiceStatus.ACTIVE && aiTranscript.isNotBlank() -> VoiceCaptionMode.AI_SPEAKING
                status == LiveVoiceStatus.ACTIVE && userTranscript.isNotBlank() -> VoiceCaptionMode.USER_SPEAKING
                status == LiveVoiceStatus.ACTIVE -> VoiceCaptionMode.LISTENING
                else -> VoiceCaptionMode.IDLE
            }
            AnimatedContent(
                targetState = captionMode,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                label = "voice_caption"
            ) { mode ->
                val captionText: String
                val captionColor: Color

                when (mode) {
                    VoiceCaptionMode.ERROR -> {
                        captionText = permissionDeniedMsg ?: errorMessage.orEmpty()
                        captionColor = palette.danger
                    }
                    VoiceCaptionMode.CONNECTING -> {
                        captionText = "Preparando a ligação..."
                        captionColor = palette.textSecondary
                    }
                    VoiceCaptionMode.AI_SPEAKING -> {
                        captionText = aiTranscript
                        captionColor = palette.textPrimary
                    }
                    VoiceCaptionMode.USER_SPEAKING -> {
                        captionText = userTranscript
                        captionColor = palette.textSecondary
                    }
                    VoiceCaptionMode.LISTENING -> {
                        captionText = "Tô te ouvindo, Mari. Pode falar normalmente."
                        captionColor = palette.textSecondary
                    }
                    VoiceCaptionMode.IDLE -> {
                        captionText = "Toque no microfone abaixo\npra gente conversar por voz."
                        captionColor = palette.textSecondary
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = captionText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        color = captionColor,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.95f))

            // Centered single-focus bottom Call / Mic control
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 18.dp)
            ) {
                Box(
                    modifier = Modifier.size(110.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCallActive || isConnecting) {
                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .graphicsLayer {
                                    scaleX = haloExpand
                                    scaleY = haloExpand
                                    alpha = 0.16f * pulseAlpha
                                }
                                .clip(CircleShape)
                                .background(if (isCallActive) palette.danger else palette.primary)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(94.dp)
                                .clip(CircleShape)
                                .background(palette.primary.copy(alpha = 0.10f))
                                .border(1.dp, palette.primary.copy(alpha = 0.24f), CircleShape)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(
                                brush = when {
                                    isCallActive -> Brush.linearGradient(
                                        listOf(palette.danger, palette.danger.copy(alpha = 0.85f))
                                    )
                                    else -> Brush.linearGradient(listOf(palette.primary, palette.secondary))
                                }
                            )
                            .border(
                                width = 1.dp,
                                color = palette.onPrimary.copy(alpha = 0.22f),
                                shape = CircleShape
                            )
                            .clickable(enabled = !isConnecting) {
                                handleMicPress()
                            }
                            .testTag("voice_mic_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        when (status) {
                            LiveVoiceStatus.CONNECTING -> CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                color = palette.onPrimary,
                                strokeWidth = 2.4.dp
                            )
                            LiveVoiceStatus.ACTIVE -> Icon(
                                imageVector = Icons.Rounded.CallEnd,
                                contentDescription = "Encerrar conversa por voz",
                                tint = palette.onPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                            else -> Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Iniciar conversa por voz",
                                tint = palette.onPrimary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = when {
                        isCallActive -> "Toque para encerrar"
                        isConnecting -> "Conectando"
                        else -> "Toque para falar"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
