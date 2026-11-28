package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.MemoryCategory
import com.example.data.model.MemoryConfidence
import com.example.data.model.MemoryItem
import com.example.data.model.UiState
import com.example.ui.theme.AppTheme
import com.example.ui.viewmodel.CompanionViewModel

@Composable
fun MemoriesScreen(
    viewModel: CompanionViewModel,
    onBack: () -> Unit
) {
    val palette = AppTheme.palette
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    var selectedFilter by remember { mutableStateOf<MemoryConfidence?>(null) }
    var editingMemory by remember { mutableStateOf<MemoryItem?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = palette.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = palette.primary,
                contentColor = palette.onPrimary,
                shape = CircleShape,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("add_memory_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Adicionar lembrança")
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 580.dp)
                    .padding(horizontal = 20.dp)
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
                            .testTag("memories_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Voltar",
                            tint = palette.textPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Memórias",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.textPrimary
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Lembranças que você compartilhou. Fatos confirmados e suposições ficam separados para nada ser inventado.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    FilterChip(
                        selected = selectedFilter == null,
                        onClick = { selectedFilter = null },
                        label = { Text("Todas") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primary.copy(alpha = 0.2f),
                            selectedLabelColor = palette.primary,
                            labelColor = palette.textSecondary
                        )
                    )
                    FilterChip(
                        selected = selectedFilter == MemoryConfidence.CONFIRMED,
                        onClick = { selectedFilter = MemoryConfidence.CONFIRMED },
                        label = { Text("Confirmadas") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.confirmed.copy(alpha = 0.16f),
                            selectedLabelColor = palette.confirmed,
                            labelColor = palette.textSecondary
                        )
                    )
                    FilterChip(
                        selected = selectedFilter == MemoryConfidence.ASSUMPTION,
                        onClick = { selectedFilter = MemoryConfidence.ASSUMPTION },
                        label = { Text("Suposições") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.assumption.copy(alpha = 0.16f),
                            selectedLabelColor = palette.assumption,
                            labelColor = palette.textSecondary
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                when (val state = memoriesState) {
                    is UiState.Loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = palette.primary, strokeWidth = 2.dp)
                        }
                    }
                    is UiState.Error -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(state.message, color = palette.danger)
                        }
                    }
                    is UiState.Success -> {
                        val filtered = remember(state.data, selectedFilter) {
                            if (selectedFilter == null) {
                                state.data
                            } else {
                                state.data.filter { it.confidenceEnum() == selectedFilter }
                            }
                        }

                        if (filtered.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Nenhuma lembrança nessa lista ainda.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textSecondary
                                )
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(bottom = 88.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(filtered, key = { it.id }) { item ->
                                    MemoryCard(
                                        item = item,
                                        modifier = Modifier.animateItem(),
                                        onConfirm = {
                                            viewModel.addOrUpdateMemory(
                                                memoryId = item.id,
                                                content = item.content,
                                                category = item.categoryEnum(),
                                                confidence = MemoryConfidence.CONFIRMED
                                            )
                                        },
                                        onEdit = { editingMemory = item },
                                        onDelete = { viewModel.deleteMemory(item.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog || editingMemory != null) {
        MemoryEditorDialog(
            initial = editingMemory,
            onDismiss = {
                showCreateDialog = false
                editingMemory = null
            },
            onSave = { content, category, confidence ->
                viewModel.addOrUpdateMemory(
                    memoryId = editingMemory?.id,
                    content = content,
                    category = category,
                    confidence = confidence
                )
                showCreateDialog = false
                editingMemory = null
            }
        )
    }
}

@Composable
private fun MemoryCard(
    item: MemoryItem,
    onConfirm: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AppTheme.palette
    val isConfirmed = item.confidenceEnum() == MemoryConfidence.CONFIRMED
    val badgeColor = if (isConfirmed) palette.confirmed else palette.assumption

    Surface(
        color = palette.surfaceElevated,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.primary.copy(alpha = 0.14f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = item.categoryEnum().labelPt,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.primary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(badgeColor.copy(alpha = 0.14f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = item.confidenceEnum().labelPt,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor
                        )
                    }
                }

                Row {
                    if (!isConfirmed) {
                        IconButton(
                            onClick = onConfirm,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Confirmar suposição",
                                tint = palette.confirmed,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Editar lembrança",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Apagar lembrança",
                            tint = palette.danger,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = item.content,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textPrimary
            )
        }
    }
}

@Composable
private fun MemoryEditorDialog(
    initial: MemoryItem?,
    onDismiss: () -> Unit,
    onSave: (String, MemoryCategory, MemoryConfidence) -> Unit
) {
    val palette = AppTheme.palette
    var content by remember { mutableStateOf(initial?.content ?: "") }
    var category by remember { mutableStateOf(initial?.categoryEnum() ?: MemoryCategory.PREFERENCIA) }
    var confidence by remember { mutableStateOf(initial?.confidenceEnum() ?: MemoryConfidence.CONFIRMED) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        title = {
            Text(
                text = if (initial == null) "Nova lembrança" else "Editar lembrança",
                color = palette.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = content,
                    onValueChange = { if (it.length <= 500) content = it },
                    label = { Text("O que lembrar") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.primary,
                        unfocusedBorderColor = palette.border,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Categoria", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MemoryCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.labelPt) }
                        )
                    }
                }

                Text("Status", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MemoryConfidence.entries.forEach { conf ->
                        FilterChip(
                            selected = confidence == conf,
                            onClick = { confidence = conf },
                            label = { Text(conf.labelPt) }
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = palette.textSecondary)
            }
        },
        confirmButton = {
            TextButton(
                enabled = content.isNotBlank(),
                onClick = { onSave(content, category, confidence) }
            ) {
                Text("Salvar", color = palette.primary)
            }
        }
    )
}
