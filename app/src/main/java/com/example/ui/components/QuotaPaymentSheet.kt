package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.PlanTier
import com.example.data.model.UserProfile
import com.example.ui.theme.AppTheme

private enum class PaymentMethod {
    PIX,
    CARD
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotaPaymentSheet(
    profile: UserProfile?,
    isQuotaReached: Boolean,
    isProcessing: Boolean,
    successMessage: String?,
    onConfirmPlan: (PlanTier) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = AppTheme.palette
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { !isProcessing }
    )
    val clipboardManager = remember(context) {
        ContextCompat.getSystemService(context, ClipboardManager::class.java)
    }

    var selectedPlan by remember { mutableStateOf(PlanTier.UNLIMITED) }
    var paymentMethod by remember { mutableStateOf(PaymentMethod.PIX) }
    var pixCopied by remember { mutableStateOf(false) }

    var cardNumber by remember { mutableStateOf("") }
    var cardExpiry by remember { mutableStateOf("") }
    var cardCvv by remember { mutableStateOf("") }
    var cardError by remember { mutableStateOf<String?>(null) }

    val clearCardFields = {
        cardNumber = ""
        cardExpiry = ""
        cardCvv = ""
        cardError = null
    }
    val handleDismiss = {
        if (!isProcessing) {
            clearCardFields()
            onDismiss()
        }
    }

    val pixCode = remember(selectedPlan) {
        if (selectedPlan == PlanTier.PACK_100) {
            "00020126360014br.gov.bcb.pix0114hyu.ia@pix.app52040000530398654049.905802BR5909HYU IA6009SAO PAULO62070503***6304A1B2"
        } else {
            "00020126360014br.gov.bcb.pix0114hyu.ia@pix.app520400005303986540524.905802BR5909HYU IA6009SAO PAULO62070503***6304C3D4"
        }
    }

    ModalBottomSheet(
        onDismissRequest = handleDismiss,
        sheetState = sheetState,
        containerColor = palette.surfaceElevated,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Simple, concise header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isQuotaReached) "Limite de mensagens" else "Liberar mais mensagens",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val remaining = profile?.remainingReplies() ?: 0
                    val subtitle = if (isQuotaReached) {
                        "As vozes e chamadas continuam grátis • Escolha um plano para texto."
                    } else if (profile?.planTierEnum() == PlanTier.UNLIMITED) {
                        "Seu plano atual já é ilimitado • Vozes grátis."
                    } else {
                        "$remaining mensagens de texto restantes • Vozes grátis."
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }

                IconButton(
                    onClick = handleDismiss,
                    enabled = !isProcessing,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Fechar",
                        tint = palette.textSecondary
                    )
                }
            }

            if (successMessage != null) {
                Surface(
                    color = palette.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, palette.primary.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(palette.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = palette.onPrimary
                            )
                        }
                        Text(
                            text = successMessage,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.textPrimary
                        )
                    }
                }
            } else {
                // Step 1: Simple 2-option plan selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PlanOptionCard(
                        plan = PlanTier.PACK_100,
                        selected = selectedPlan == PlanTier.PACK_100,
                        badge = null,
                        onClick = {
                            selectedPlan = PlanTier.PACK_100
                            pixCopied = false
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("plan_pack_100")
                    )
                    PlanOptionCard(
                        plan = PlanTier.UNLIMITED,
                        selected = selectedPlan == PlanTier.UNLIMITED,
                        badge = "Mais fácil",
                        onClick = {
                            selectedPlan = PlanTier.UNLIMITED
                            pixCopied = false
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("plan_unlimited")
                    )
                }

                // Step 2: Simple payment method toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PaymentMethodTab(
                        label = "Pix",
                        icon = Icons.Rounded.QrCode2,
                        selected = paymentMethod == PaymentMethod.PIX,
                        onClick = {
                            paymentMethod = PaymentMethod.PIX
                            clearCardFields()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PaymentMethodTab(
                        label = "Cartão",
                        icon = Icons.Rounded.CreditCard,
                        selected = paymentMethod == PaymentMethod.CARD,
                        onClick = {
                            paymentMethod = PaymentMethod.CARD
                            cardError = null
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Step 3: Payment details
                if (paymentMethod == PaymentMethod.PIX) {
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Pix copia e cola",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = selectedPlan.pricePt,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = palette.primary
                                )
                            }

                            Text(
                                text = pixCode,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.background.copy(alpha = 0.7f))
                                    .padding(horizontal = 10.dp, vertical = 9.dp)
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.primary.copy(alpha = 0.14f))
                                    .border(1.dp, palette.primary.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                    .clickable {
                                        clipboardManager?.setPrimaryClip(ClipData.newPlainText("Pix", pixCode))
                                        pixCopied = true
                                    }
                                    .testTag("copy_pix_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (pixCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    tint = palette.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (pixCopied) "Código Pix copiado" else "Copiar código Pix",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.primary
                                )
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = cardNumber,
                            onValueChange = { raw ->
                                cardNumber = raw.filter { it.isDigit() }.take(16)
                                cardError = null
                            },
                            label = { Text("Número do cartão") },
                            placeholder = { Text("0000 0000 0000 0000") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.primary,
                                unfocusedBorderColor = palette.border,
                                focusedTextColor = palette.textPrimary,
                                unfocusedTextColor = palette.textPrimary,
                                focusedLabelColor = palette.primary,
                                unfocusedLabelColor = palette.textSecondary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = cardExpiry,
                                onValueChange = { raw ->
                                    cardExpiry = raw.filter { it.isDigit() || it == '/' }.take(5)
                                    cardError = null
                                },
                                label = { Text("Validade") },
                                placeholder = { Text("MM/AA") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = palette.primary,
                                    unfocusedBorderColor = palette.border,
                                    focusedTextColor = palette.textPrimary,
                                    unfocusedTextColor = palette.textPrimary,
                                    focusedLabelColor = palette.primary,
                                    unfocusedLabelColor = palette.textSecondary
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = cardCvv,
                                onValueChange = { raw ->
                                    cardCvv = raw.filter { it.isDigit() }.take(4)
                                    cardError = null
                                },
                                label = { Text("CVV") },
                                placeholder = { Text("123") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = palette.primary,
                                    unfocusedBorderColor = palette.border,
                                    focusedTextColor = palette.textPrimary,
                                    unfocusedTextColor = palette.textPrimary,
                                    focusedLabelColor = palette.primary,
                                    unfocusedLabelColor = palette.textSecondary
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (!cardError.isNullOrBlank()) {
                            Text(
                                text = cardError!!,
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.danger
                            )
                        }
                    }
                }

                // Step 4: Single prominent CTA button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(palette.primary, palette.secondary)))
                        .clickable(enabled = !isProcessing) {
                            if (paymentMethod == PaymentMethod.CARD) {
                                if (cardNumber.length < 12 || cardExpiry.length < 4 || cardCvv.length < 3) {
                                    cardError = "Preencha os dados do cartão para continuar."
                                    return@clickable
                                }
                            }
                            onConfirmPlan(selectedPlan)
                        }
                        .testTag("confirm_payment_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = palette.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = if (paymentMethod == PaymentMethod.PIX) {
                                "Já paguei • Liberar ${selectedPlan.titlePt}"
                            } else {
                                "Pagar ${selectedPlan.pricePt}"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.onPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanOptionCard(
    plan: PlanTier,
    selected: Boolean,
    badge: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AppTheme.palette
    val borderColor = if (selected) palette.primary else palette.border
    val bgColor = if (selected) palette.primary.copy(alpha = 0.12f) else palette.surface

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (badge != null) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = palette.primary
            )
        } else {
            Spacer(modifier = Modifier.height(14.dp))
        }
        Text(
            text = plan.titlePt,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = plan.pricePt,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = if (selected) palette.primary else palette.textPrimary
        )
        Text(
            text = plan.subtitlePt,
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PaymentMethodTab(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AppTheme.palette
    Row(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) palette.surfaceElevated else Color.Transparent)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) palette.primary.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) palette.primary else palette.textSecondary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) palette.textPrimary else palette.textSecondary
        )
    }
}
