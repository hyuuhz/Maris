package com.example.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppThemeOption
import com.example.data.model.MaleVoice
import com.example.data.model.PlanTier
import com.example.ui.auth.signOut
import com.example.ui.theme.AppTheme
import com.example.ui.theme.paletteForTheme
import com.example.ui.viewmodel.CompanionViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

private enum class SettingsDialog {
    ACCOUNT,
    THEME,
    VOICE,
    ECONOMY_AI,
    THINKING,
    ABOUT_AI,
    PRIVACY_SECURITY,
    CONFIRM_CLEAR_DATA
}

@Composable
fun SettingsScreen(
    viewModel: CompanionViewModel,
    selectedTheme: AppThemeOption,
    onThemeSelected: (AppThemeOption) -> Unit,
    onBack: () -> Unit,
    onOpenMemories: () -> Unit
) {
    val palette = AppTheme.palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val profile by viewModel.profileState.collectAsStateWithLifecycle()
    val economyMode by viewModel.economyMode.collectAsStateWithLifecycle()
    val previewingVoiceName by viewModel.previewingVoiceName.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    var activeDialog by remember { mutableStateOf<SettingsDialog?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .padding(horizontal = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Voltar",
                        tint = palette.textPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Configurações",
                style = MaterialTheme.typography.headlineLarge,
                color = palette.textPrimary
            )

            Spacer(modifier = Modifier.height(28.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Geral",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                SettingsRow(
                    icon = Icons.Outlined.Person,
                    title = "Conta",
                    testTag = "settings_account_row",
                    onClick = { activeDialog = SettingsDialog.ACCOUNT }
                )

                SettingsRow(
                    icon = Icons.Outlined.Palette,
                    title = "Tema • ${selectedTheme.labelPt}",
                    testTag = "settings_theme_row",
                    onClick = { activeDialog = SettingsDialog.THEME }
                )

                SettingsRow(
                    icon = Icons.Outlined.AutoAwesome,
                    title = "Memórias de longo prazo",
                    testTag = "settings_memories_row",
                    onClick = onOpenMemories
                )

                val currentVoiceLabel = MaleVoice.fromName(profile?.preferredVoice ?: MaleVoice.UMBRIEL.apiName).labelPt
                SettingsRow(
                    icon = Icons.Outlined.GraphicEq,
                    title = "Voz e áudio • $currentVoiceLabel",
                    testTag = "settings_voice_row",
                    onClick = { activeDialog = SettingsDialog.VOICE }
                )

                SettingsRow(
                    icon = Icons.Outlined.Bolt,
                    title = "IA econômica • ${if (economyMode) "Ativada (Flash-Lite)" else "Padrão"}",
                    testTag = "settings_economy_ai_row",
                    onClick = { activeDialog = SettingsDialog.ECONOMY_AI }
                )

                SettingsRow(
                    icon = Icons.Outlined.Psychology,
                    title = "Reflexão profunda",
                    testTag = "settings_thinking_row",
                    onClick = { activeDialog = SettingsDialog.THINKING }
                )

                val planSubtitle = if (profile?.planTierEnum() == PlanTier.UNLIMITED) {
                    "Plano e cota • Ilimitado"
                } else {
                    val remaining = profile?.remainingReplies() ?: 200
                    "Plano e cota • $remaining restantes"
                }
                SettingsRow(
                    icon = Icons.Outlined.StarOutline,
                    title = planSubtitle,
                    testTag = "settings_quota_row",
                    onClick = { viewModel.openPaymentSheet() }
                )

                Spacer(modifier = Modifier.height(28.dp))

                Text(
                    text = "Privacidade e Transparência",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                SettingsRow(
                    icon = Icons.Outlined.Info,
                    title = "Sobre esta IA",
                    testTag = "settings_about_row",
                    onClick = { activeDialog = SettingsDialog.ABOUT_AI }
                )

                SettingsRow(
                    icon = Icons.Outlined.Shield,
                    title = "Privacidade e segurança",
                    testTag = "settings_privacy_row",
                    onClick = { activeDialog = SettingsDialog.PRIVACY_SECURITY }
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                TextButton(
                    onClick = {
                        viewModel.stopAudioForSignOut()
                        signOut(credentialManager, scope, context)
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("settings_logout_button")
                ) {
                    Text(
                        text = "Sair",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary
                    )
                }
            }
        }
    }

    when (activeDialog) {
        SettingsDialog.ACCOUNT -> {
            val user = Firebase.auth.currentUser
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surfaceElevated,
                title = { Text("Conta conectada", color = palette.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Nome: ${profile?.displayName ?: user?.displayName ?: "Mari"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Email: ${user?.email ?: "Conta autenticada"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Text(
                            text = "Seu histórico de conversas e memórias é salvo de forma privada apenas nesta conta.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { activeDialog = null }) {
                        Text("Fechar", color = palette.primary)
                    }
                }
            )
        }

        SettingsDialog.THEME -> {
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surfaceElevated,
                title = { Text("Escolha o tema", color = palette.textPrimary) },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 390.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppThemeOption.entries.forEach { option ->
                            val preview = paletteForTheme(option)
                            val isSelected = selectedTheme == option
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isSelected) palette.primary.copy(alpha = 0.14f)
                                        else palette.surface
                                    )
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) palette.primary else palette.border,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        onThemeSelected(option)
                                        viewModel.updateThemeOption(option)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("theme_option_${option.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Dual-color swatch preview
                                Box(modifier = Modifier.size(width = 40.dp, height = 28.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(preview.background)
                                            .border(1.dp, preview.border, CircleShape)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .align(Alignment.CenterEnd)
                                            .offset(x = (-2).dp)
                                            .clip(CircleShape)
                                            .background(preview.primary)
                                            .border(1.dp, preview.surfaceElevated, CircleShape)
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = option.labelPt,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                        color = palette.textPrimary
                                    )
                                    Text(
                                        text = option.descriptionPt,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.textSecondary
                                    )
                                }

                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(palette.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selecionado",
                                            tint = palette.onPrimary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { activeDialog = null }) {
                        Text("Pronto", color = palette.primary)
                    }
                }
            )
        }

        SettingsDialog.VOICE -> {
            val currentVoice = MaleVoice.fromName(profile?.preferredVoice ?: MaleVoice.UMBRIEL.apiName)
            val autoPlay = profile?.autoPlayVoiceReplies ?: true
            var voiceFilter by remember { mutableStateOf(0) } // 0=Todas, 1=Masculinas, 2=Femininas
            val filteredVoices = remember(voiceFilter) {
                when (voiceFilter) {
                    1 -> MaleVoice.entries.filter { it.isMasculine }
                    2 -> MaleVoice.entries.filter { !it.isMasculine }
                    else -> MaleVoice.entries
                }
            }
            val closeVoiceDialog = {
                viewModel.stopAudioPlayback()
                activeDialog = null
            }
            AlertDialog(
                onDismissRequest = closeVoiceDialog,
                containerColor = palette.surfaceElevated,
                title = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Vozes da IA (${MaleVoice.entries.size})", color = palette.textPrimary)
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(palette.primary.copy(alpha = 0.16f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Todas grátis",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.primary
                            )
                        }
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Todas as ${MaleVoice.entries.size} vozes naturais são gratuitas. Toque no alto-falante para ouvir.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val filterTabs = listOf(
                                0 to "Todas (${MaleVoice.entries.size})",
                                1 to "Masc. (${MaleVoice.entries.count { it.isMasculine }})",
                                2 to "Fem. (${MaleVoice.entries.count { !it.isMasculine }})"
                            )
                            filterTabs.forEach { (idx, label) ->
                                val selectedTab = voiceFilter == idx
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .background(
                                            if (selectedTab) palette.primary else palette.surface
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (selectedTab) palette.primary else palette.border,
                                            shape = CircleShape
                                        )
                                        .clickable { voiceFilter = idx }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selectedTab) FontWeight.SemiBold else FontWeight.Medium
                                        ),
                                        color = if (selectedTab) palette.onPrimary else palette.textSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(
                                items = filteredVoices,
                                key = { it.apiName }
                            ) { voice ->
                                val previewId = "voice_preview_${voice.apiName}"
                                val isLoadingSample = previewingVoiceName == voice.apiName
                                val isPlayingSample = playbackState.activeMessageId == previewId && playbackState.isPlaying
                                val isSelected = currentVoice == voice

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isSelected) palette.primary.copy(alpha = 0.14f)
                                            else palette.surface
                                        )
                                        .border(
                                            width = if (isSelected) 1.3.dp else 1.dp,
                                            color = if (isSelected) palette.primary else palette.border,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable { viewModel.updateVoicePreference(voice) }
                                        .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                                        .testTag("voice_option_${voice.apiName.lowercase()}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { viewModel.updateVoicePreference(voice) },
                                        colors = RadioButtonDefaults.colors(selectedColor = palette.primary)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = voice.labelPt,
                                                color = palette.textPrimary,
                                                style = MaterialTheme.typography.bodyLarge.copy(
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                                )
                                            )
                                            Text(
                                                text = "Grátis",
                                                color = palette.primary,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium)
                                            )
                                        }
                                        Text(
                                            text = voice.descriptionPt,
                                            color = palette.textSecondary,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.previewVoiceSample(voice) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        when {
                                            isLoadingSample -> CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                color = palette.primary,
                                                strokeWidth = 2.dp
                                            )
                                            isPlayingSample -> Icon(
                                                imageVector = Icons.Rounded.Stop,
                                                contentDescription = "Parar exemplo de ${voice.labelPt}",
                                                tint = palette.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            else -> Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                                contentDescription = "Ouvir exemplo de ${voice.labelPt}",
                                                tint = palette.mutedAccent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = palette.divider)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Reproduzir respostas por áudio automaticamente",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Switch(
                                checked = autoPlay,
                                onCheckedChange = { viewModel.updateAutoPlayPreference(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.onPrimary,
                                    checkedTrackColor = palette.primary
                                )
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = closeVoiceDialog) {
                        Text("Pronto", color = palette.primary)
                    }
                }
            )
        }

        SettingsDialog.ECONOMY_AI -> {
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surfaceElevated,
                title = { Text("IA ultra-econômica", color = palette.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Usa o Gemini 3.5 Flash-Lite com instrução compacta, seleção inteligente das 12 memórias mais relevantes, histórico enxuto (6 turnos), raciocínio mínimo e filtro de extração — reduzindo drasticamente o consumo de tokens em cada conversa.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Modo econômico ativo",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textPrimary
                            )
                            Switch(
                                checked = economyMode,
                                onCheckedChange = { viewModel.updateEconomyMode(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.onPrimary,
                                    checkedTrackColor = palette.primary
                                )
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { activeDialog = null }) {
                        Text("Fechar", color = palette.primary)
                    }
                }
            )
        }

        SettingsDialog.THINKING -> {
            val defaultDeep = profile?.deepThinkingDefault ?: false
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surfaceElevated,
                title = { Text("Reflexão profunda", color = palette.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Quando ativada, questões mais complexas ou emocionais usam raciocínio aprofundado antes de responder, mantendo a mesma personalidade.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Ativar como padrão no chat",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textPrimary
                            )
                            Switch(
                                checked = defaultDeep,
                                onCheckedChange = { viewModel.updateDeepThinkingDefault(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.onPrimary,
                                    checkedTrackColor = palette.primary
                                )
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { activeDialog = null }) {
                        Text("Fechar", color = palette.primary)
                    }
                }
            )
        }

        SettingsDialog.ABOUT_AI -> {
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surfaceElevated,
                title = { Text("Sobre esta IA", color = palette.textPrimary) },
                text = {
                    Text(
                        text = "Esta interlocutora é uma IA criada por Hyu — inspirada na personalidade, no humor e no cuidado dele, mas não é a pessoa real.\n\nEla conversa em português informal, lembra do que você compartilha ao longo do tempo (separando fatos confirmados de suposições) e nunca inventa lembranças.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                },
                confirmButton = {
                    TextButton(onClick = { activeDialog = null }) {
                        Text("Entendi", color = palette.primary)
                    }
                }
            )
        }

        SettingsDialog.PRIVACY_SECURITY -> {
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surfaceElevated,
                title = { Text("Privacidade e segurança", color = palette.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Suas conversas, áudios em cache e memórias de longo prazo são protegidos e vinculados exclusivamente à sua conta. Não existe nenhum painel para o criador ler ou monitorar o que você conversa aqui.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Button(
                            onClick = { activeDialog = SettingsDialog.CONFIRM_CLEAR_DATA },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.danger.copy(alpha = 0.16f),
                                contentColor = palette.danger
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Apagar histórico e memórias")
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { activeDialog = null }) {
                        Text("Fechar", color = palette.primary)
                    }
                }
            )
        }

        SettingsDialog.CONFIRM_CLEAR_DATA -> {
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surfaceElevated,
                title = { Text("Apagar tudo?", color = palette.textPrimary) },
                text = {
                    Text(
                        text = "Isso apaga permanentemente todas as mensagens, áudios salvos e memórias da sua conta.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                },
                dismissButton = {
                    TextButton(onClick = { activeDialog = null }) {
                        Text("Cancelar", color = palette.textSecondary)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.clearAllData()
                            activeDialog = null
                        }
                    ) {
                        Text("Apagar tudo", color = palette.danger)
                    }
                }
            )
        }

        null -> Unit
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    testTag: String,
    onClick: () -> Unit
) {
    val palette = AppTheme.palette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.mutedAccent,
                modifier = Modifier.size(21.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.textPrimary.copy(alpha = 0.78f),
                modifier = Modifier.size(20.dp)
            )
        }
        HorizontalDivider(
            thickness = 0.6.dp,
            color = palette.divider
        )
    }
}
