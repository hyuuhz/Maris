package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class MessageSender {
    USER,
    AI
}

enum class MessageKind {
    TEXT,
    VOICE_NOTE,
    LIVE_VOICE
}

enum class MemoryCategory(val labelPt: String) {
    ACONTECIMENTO("Acontecimento"),
    PREFERENCIA("Preferência"),
    PESSOA("Pessoa"),
    ASSUNTO_RECORRENTE("Assunto recorrente")
}

enum class MemoryConfidence(val labelPt: String) {
    CONFIRMED("Confirmada"),
    ASSUMPTION("Suposição")
}

enum class MaleVoice(
    val apiName: String,
    val labelPt: String,
    val descriptionPt: String,
    val isMasculine: Boolean = true
) {
    // Vozes masculinas (16)
    UMBRIEL("Umbriel", "Umbriel", "Calmo, natural e bem humano", true),
    ENCELADUS("Enceladus", "Enceladus", "Suave, próximo e íntimo", true),
    IAPETUS("Iapetus", "Iapetus", "Limpo, espontâneo e conversa real", true),
    ALGENIB("Algenib", "Algenib", "Levemente rouco, marcante e realista", true),
    ACHIRD("Achird", "Achird", "Amigável, leve e acolhedor", true),
    ZUBENELGENUBI("Zubenelgenubi", "Zuben", "Informal, descontraído e natural", true),
    ALGIEBA("Algieba", "Algieba", "Macio, sereno e confortável", true),
    PUCK("Puck", "Puck", "Jovem, vivo e bem-humorado", true),
    ALNILAM("Alnilam", "Alnilam", "Confiante, protetor e sereno", true),
    CHARON("Charon", "Charon", "Grave, direto e presente", true),
    SCHEDAR("Schedar", "Schedar", "Equilibrado, estável e racional", true),
    ORUS("Orus", "Orus", "Firme, claro e expressivo", true),
    FENRIR("Fenrir", "Fenrir", "Intenso, caloroso e expressivo", true),
    RASALGETHI("Rasalgethi", "Rasalgethi", "Articulado, pausado e claro", true),
    SADACHBIA("Sadachbia", "Sadachbia", "Espontâneo, animado e próximo", true),
    SADALTAGER("Sadaltager", "Sadaltager", "Sensato, tranquilo e ponderado", true),

    // Vozes femininas e suaves (14)
    AOEDE("Aoede", "Aoede", "Leve, natural e conversacional", false),
    SULAFAT("Sulafat", "Sulafat", "Calorosa, doce e acolhedora", false),
    VINDEMIATRIX("Vindemiatrix", "Vindemiatrix", "Gentil, calma e delicada", false),
    KORE("Kore", "Kore", "Firme, clara e expressiva", false),
    ZEPHYR("Zephyr", "Zephyr", "Brilhante, nítida e animada", false),
    LEDA("Leda", "Leda", "Jovem, leve e expressiva", false),
    CALLIRHOE("Callirhoe", "Callirhoe", "Tranquila, fluida e relaxada", false),
    DESPINA("Despina", "Despina", "Suave, macia e agradável", false),
    ACHERNAR("Achernar", "Achernar", "Delicada, serena e macia", false),
    ERINOME("Erinome", "Erinome", "Clara, natural e equilibrada", false),
    GACRUX("Gacrux", "Gacrux", "Madura, calma e segura", false),
    AUTONOE("Autonoe", "Autonoe", "Luminosa, aberta e simpática", false),
    LAOMEDEIA("Laomedeia", "Laomedeia", "Descontraída, alegre e leve", false),
    PULCHERRIMA("Pulcherrima", "Pulcherrima", "Direta, presente e envolvente", false);

    companion object {
        fun fromName(raw: String): MaleVoice =
            entries.firstOrNull { it.apiName.equals(raw, ignoreCase = true) } ?: UMBRIEL
    }
}

enum class AppThemeOption(
    val labelPt: String,
    val descriptionPt: String,
    val isDark: Boolean
) {
    PINK_CUTE("Rosa bonitinho", "Pastel doce e acolhedor", false),
    PURPLE_CUTE("Roxo fofinho", "Lavanda suave com brilho", true),
    BLUE_SERENE("Azul", "Azul noturno tranquilo", true),
    ALL_BLACK("All Black", "Preto puro minimalista", true),
    PURE_WHITE("Branco", "Claro limpo e elegante", false),
    PINK_WHITE("Rosa com branco", "Branco fofo com detalhes rosa", false);

    companion object {
        fun fromName(raw: String?): AppThemeOption =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PURPLE_CUTE
    }
}

enum class PlanTier(val titlePt: String, val pricePt: String, val subtitlePt: String) {
    FREE("Gratuito Econômico", "R$ 0,00", "200 mensagens • vozes grátis"),
    PACK_100("+100 mensagens", "R$ 9,90", "Recarga de texto • vozes grátis"),
    UNLIMITED("Mensal Ilimitado", "R$ 24,90/mês", "Mensagens sem limite • vozes grátis");

    companion object {
        fun fromName(raw: String): PlanTier =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FREE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Mari",
    val preferredVoice: String = MaleVoice.UMBRIEL.apiName,
    val autoPlayVoiceReplies: Boolean = true,
    val deepThinkingDefault: Boolean = false,
    val aiRepliesUsed: Int = 0,
    val aiReplyLimit: Int = 200,
    val planTier: String = PlanTier.FREE.name,
    val themeOption: String = AppThemeOption.PURPLE_CUTE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun planTierEnum(): PlanTier = PlanTier.fromName(planTier)

    fun themeEnum(): AppThemeOption = AppThemeOption.fromName(themeOption)

    fun remainingReplies(): Int =
        if (planTierEnum() == PlanTier.UNLIMITED) Int.MAX_VALUE
        else (aiReplyLimit - aiRepliesUsed).coerceAtLeast(0)

    fun isQuotaReached(): Boolean =
        planTierEnum() != PlanTier.UNLIMITED && aiRepliesUsed >= aiReplyLimit
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val sender: String = MessageSender.USER.name,
    val text: String = "",
    val kind: String = MessageKind.TEXT.name,
    val audioDurationMs: Long = 0L,
    val usedDeepThinking: Boolean = false,
    val voiceName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun senderEnum(): MessageSender =
        MessageSender.entries.firstOrNull { it.name == sender } ?: MessageSender.USER

    fun kindEnum(): MessageKind =
        MessageKind.entries.firstOrNull { it.name == kind } ?: MessageKind.TEXT
}

@Keep
@IgnoreExtraProperties
data class MemoryItem(
    @DocumentId val id: String = "",
    val content: String = "",
    val category: String = MemoryCategory.ASSUNTO_RECORRENTE.name,
    val confidence: String = MemoryConfidence.CONFIRMED.name,
    val sourceSnippet: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun categoryEnum(): MemoryCategory =
        MemoryCategory.entries.firstOrNull { it.name == category } ?: MemoryCategory.ASSUNTO_RECORRENTE

    fun confidenceEnum(): MemoryConfidence =
        MemoryConfidence.entries.firstOrNull { it.name == confidence } ?: MemoryConfidence.CONFIRMED
}
