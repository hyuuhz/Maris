package com.example.data.ai

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.example.data.audio.WavCodec
import com.example.data.model.ChatMessage
import com.example.data.model.MemoryCategory
import com.example.data.model.MemoryConfidence
import com.example.data.model.MemoryItem
import com.example.data.model.MessageSender
import com.google.firebase.Firebase
import com.google.firebase.ai.LiveGenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.liveGenerationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class MemoryExtractionCreate(
    val content: String,
    val category: MemoryCategory,
    val confidence: MemoryConfidence,
    val sourceSnippet: String
)

data class MemoryExtractionUpdate(
    val memoryId: String,
    val content: String,
    val category: MemoryCategory,
    val confidence: MemoryConfidence
)

data class MemoryExtractionResult(
    val toCreate: List<MemoryExtractionCreate>,
    val toUpdate: List<MemoryExtractionUpdate>
)

data class SynthesizedAudio(
    val wavBytes: ByteArray,
    val durationMs: Long
)

object AiEconomyPreferences {
    private const val PREFS_NAME = "para_mari_ai_prefs"
    private const val KEY_ECONOMY_MODE = "economy_mode_enabled"

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): Boolean = load(prefs(context))

    fun load(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_ECONOMY_MODE, true)

    fun save(context: Context, enabled: Boolean) = save(prefs(context), enabled)

    fun save(prefs: SharedPreferences, enabled: Boolean) {
        prefs.edit { putBoolean(KEY_ECONOMY_MODE, enabled) }
    }
}

class CompanionAiService {

    // Lazy initialization ensures Firebase.ai is only evaluated upon first AI call
    private val ai by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI())
    }

    private val memoryExtractionSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "toCreate" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "content" to Schema.string(description = "Fato ou suposição curta sobre Mari (max 150 chars)"),
                            "category" to Schema.enumeration(
                                values = MemoryCategory.entries.map { it.name },
                                description = "Categoria"
                            ),
                            "confidence" to Schema.enumeration(
                                values = MemoryConfidence.entries.map { it.name },
                                description = "CONFIRMED se dito claro; ASSUMPTION se inferido"
                            ),
                            "sourceSnippet" to Schema.string(description = "Trecho curto de Mari")
                        )
                    ),
                    description = "Novas memórias"
                ),
                "toUpdate" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "memoryId" to Schema.string(description = "ID exato existente"),
                            "content" to Schema.string(description = "Texto atualizado"),
                            "category" to Schema.enumeration(
                                values = MemoryCategory.entries.map { it.name },
                                description = "Categoria"
                            ),
                            "confidence" to Schema.enumeration(
                                values = MemoryConfidence.entries.map { it.name },
                                description = "CONFIRMED ou ASSUMPTION"
                            )
                        )
                    ),
                    description = "Memórias atualizadas"
                )
            )
        )
    }

    fun shouldUseDeepThinking(
        userText: String,
        forceDeepThinking: Boolean,
        economyMode: Boolean = true
    ): Boolean {
        if (forceDeepThinking) return true
        if (economyMode) return false
        val lower = userText.lowercase()
        if (userText.length >= 220) return true
        val deepMarkers = listOf(
            "por que", "oq vc acha", "o que vc acha", "me ajuda a pensar",
            "tô mal", "to mal", "triste", "ansios", "culpa", "relacionamento",
            "decisão", "decisao", "conselho", "não sei o que fazer", "nn sei oq fazer",
            "explica", "código", "codigo", "arquitetura", "erro", "problema"
        )
        return deepMarkers.any { lower.contains(it) }
    }

    fun shouldExtractMemories(userMessage: String): Boolean {
        val normalized = userMessage
            .removePrefix("[Mensagem de voz de Mari transcrita]:")
            .trim()
        val lower = normalized.lowercase()
        val memoryMarkers = listOf(
            "amo", "odeio", "prefiro", "gosto", "trabalho", "moro",
            "mãe", "mae", "pai", "irmã", "irma", "amigo", "amiga",
            "nome", "aniversário", "aniversario", "faculdade", "prova",
            "médico", "medico", "viagem", "namor", "cachorro", "gato",
            "comida", "filme", "música", "musica", "sonho", "meta",
            "medo", "hoje", "ontem", "amanhã", "amanha", "aconteceu",
            "sinto", "tô mal", "to mal", "feliz", "ansios", "triste"
        )
        if (memoryMarkers.any { lower.contains(it) }) return true
        if (normalized.length < 28) return false
        // Skip trivial greetings/small-talk even if slightly longer
        val trivialOnly = listOf("tudo bem", "bom dia", "boa tarde", "boa noite", "como vai", "tá aí", "ta ai")
        if (normalized.length < 48 && trivialOnly.any { lower.contains(it) }) return false
        return true
    }

    internal fun buildNormalizedChatHistory(
        recentHistory: List<ChatMessage>,
        excludeMessageId: String? = null,
        pendingUserPrompt: String = "",
        historyCount: Int = 6,
        economyMode: Boolean = true
    ): List<Content> {
        val cleanPending = pendingUserPrompt
            .removePrefix("[Mensagem de voz de Mari transcrita]:")
            .trim()

        val filtered = recentHistory
            .filter { it.text.isNotBlank() && (excludeMessageId == null || it.id != excludeMessageId) }
            .takeLast(historyCount + 2)

        val merged = mutableListOf<Pair<String, String>>()
        for (idx in filtered.indices) {
            val msg = filtered[idx]
            val role = if (msg.senderEnum() == MessageSender.USER) "user" else "model"
            val isVeryRecent = idx >= filtered.size - 2
            val charLimit = when {
                !economyMode -> 900
                isVeryRecent -> 400
                else -> 200
            }
            val compactText = msg.text
                .removePrefix("[Mensagem de voz de Mari transcrita]:")
                .trim()
                .take(charLimit)
            if (compactText.isEmpty()) continue

            val last = merged.lastOrNull()
            if (last != null && last.first == role) {
                merged[merged.lastIndex] = role to "${last.second}\n$compactText"
            } else {
                merged.add(role to compactText)
            }
        }

        if (cleanPending.isNotEmpty() && merged.lastOrNull()?.first == "user") {
            val lastUser = merged.last().second
            if (lastUser == cleanPending.take(lastUser.length) || cleanPending == lastUser) {
                merged.removeAt(merged.lastIndex)
            }
        }

        while (merged.isNotEmpty() && merged.first().first != "user") {
            merged.removeAt(0)
        }
        while (merged.isNotEmpty() && merged.last().first != "model") {
            merged.removeAt(merged.lastIndex)
        }

        val capped = merged.takeLast(historyCount)
        val aligned = if (capped.firstOrNull()?.first == "model") capped.drop(1) else capped
        return aligned.map { (role, text) -> content(role) { text(text) } }
    }

    fun streamCompanionReply(
        userMessage: String,
        recentHistory: List<ChatMessage>,
        memories: List<MemoryItem>,
        useDeepThinking: Boolean,
        economyMode: Boolean = true,
        excludeMessageId: String? = null
    ): Flow<String> = flow {
        val maxMemories = if (economyMode) 12 else 28
        val maxMemoryChars = if (economyMode) 160 else 220
        val historyCount = if (economyMode) 6 else 14

        val systemText = CompanionPersona.buildSystemInstruction(
            memories = memories,
            maxMemories = maxMemories,
            queryHint = userMessage,
            maxMemoryChars = maxMemoryChars
        )
        val model = if (useDeepThinking) {
            ai.generativeModel(
                modelName = MODEL_CHAT_THINKING,
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = ThinkingLevel.HIGH
                    }
                    // Do NOT set maxOutputTokens when ThinkingLevel.HIGH is active
                },
                systemInstruction = content { text(systemText) }
            )
        } else {
            ai.generativeModel(
                modelName = MODEL_CHAT_STANDARD,
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = ThinkingLevel.MINIMAL
                    }
                    maxOutputTokens = if (economyMode) 220 else 440
                    temperature = 0.85f
                },
                systemInstruction = content { text(systemText) }
            )
        }

        val cleanUserPrompt = userMessage
            .removePrefix("[Mensagem de voz de Mari transcrita]:")
            .trim()
            .take(if (economyMode) 1600 else 4000)

        val chatHistory = buildNormalizedChatHistory(
            recentHistory = recentHistory,
            excludeMessageId = excludeMessageId,
            pendingUserPrompt = cleanUserPrompt,
            historyCount = historyCount,
            economyMode = economyMode
        )

        val chat = model.startChat(history = chatHistory)
        val accumulated = StringBuilder()

        withTimeout(60_000L) {
            chat.sendMessageStream(cleanUserPrompt).collect { chunk ->
                val piece = chunk.text.orEmpty()
                if (piece.isNotEmpty()) {
                    accumulated.append(piece)
                    emit(accumulated.toString())
                }
            }
        }

        if (accumulated.isBlank()) {
            throw IllegalStateException("O modelo retornou uma resposta vazia.")
        }
    }

    suspend fun transcribeVoiceNote(wavBytes: ByteArray): String {
        val model = ai.generativeModel(
            modelName = MODEL_FLASH_LITE,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
                maxOutputTokens = 160
            }
        )
        val prompt = content {
            inlineData(wavBytes, "audio/wav")
            text("Transcreva exatamente em PT-BR informal; se sem fala, retorne: [Áudio sem fala identificável].")
        }
        val response = withTimeout(60_000L) {
            model.generateContent(prompt)
        }
        val transcript = response.text?.trim().orEmpty()
        if (transcript.isBlank()) {
            throw IllegalStateException("Não consegui entender o áudio. Pode tentar gravar de novo?")
        }
        return transcript
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun synthesizeMaleSpeech(text: String, voiceName: String): SynthesizedAudio {
        val cleaned = sanitizeForSpeech(text)
        require(cleaned.isNotBlank()) { "Texto vazio para síntese de voz." }

        val config = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(
                voice = Voice(voiceName),
                languageCode = "pt-BR"
            )
        }
        val ttsModel = ai.generativeModel(
            modelName = MODEL_FLASH_TTS,
            generationConfig = config
        )

        val response = withTimeout(60_000L) {
            ttsModel.generateContent(cleaned)
        }

        val parts = response.candidates.firstOrNull()?.content?.parts.orEmpty()
        val audioParts = parts.filterIsInstance<InlineDataPart>()
        if (audioParts.isEmpty()) {
            throw IllegalStateException("Não foi possível gerar o áudio da resposta.")
        }

        val firstMime = audioParts.first().mimeType.orEmpty()
        val combinedBytes = if (audioParts.size == 1) {
            audioParts.first().inlineData
        } else {
            val totalSize = audioParts.sumOf { it.inlineData.size }
            ByteArray(totalSize).also { out ->
                var offset = 0
                for (part in audioParts) {
                    part.inlineData.copyInto(out, offset)
                    offset += part.inlineData.size
                }
            }
        }

        val sampleRate = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE)
            .find(firstMime)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?: 24000

        val wavBytes = if (WavCodec.isWavFormat(combinedBytes) || firstMime.contains("wav", ignoreCase = true)) {
            combinedBytes
        } else {
            WavCodec.pcmToWav(combinedBytes, sampleRate = sampleRate, channels = 1, bitsPerSample = 16)
        }
        val durationMs = WavCodec.parsePcmWav(wavBytes)?.durationMs
            ?: WavCodec.estimatePcmDurationMs(combinedBytes.size, sampleRate = sampleRate)
        return SynthesizedAudio(wavBytes = wavBytes, durationMs = durationMs)
    }

    fun isQuotaExceededError(throwable: Throwable): Boolean {
        val combined = generateSequence(throwable) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" | ")
            .lowercase()
        val classNames = generateSequence(throwable) { it.cause }
            .map { it::class.java.simpleName.lowercase() }
            .joinToString(" ")
        return combined.contains("429") ||
            combined.contains("resource_exhausted") ||
            combined.contains("quota") ||
            combined.contains("rate limit") ||
            combined.contains("too many requests") ||
            classNames.contains("quota")
    }

    suspend fun extractMemories(
        userMessage: String,
        aiReply: String,
        existingMemories: List<MemoryItem>
    ): MemoryExtractionResult {
        return try {
            val config = generationConfig {
                responseMimeType = "application/json"
                responseSchema = memoryExtractionSchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
                maxOutputTokens = 192
            }
            val extractorModel = ai.generativeModel(
                modelName = MODEL_FLASH_LITE,
                generationConfig = config
            )

            val relevantExisting = CompanionPersona.selectRelevantMemories(existingMemories, userMessage, 10)
            val validExistingIds = existingMemories.mapTo(HashSet()) { it.id }
            val existingJson = relevantExisting.joinToString("\n") { mem ->
                val safeContent = CompanionPersona.sanitizeMemoryText(mem.content).take(140)
                "- ${mem.id}|${mem.category}|${mem.confidence}:$safeContent"
            }.ifBlank { "(nenhuma)" }

            val safeUserMsg = userMessage.replace("<", "(").replace(">", ")").take(600)
            val safeAiReply = aiReply.replace("<", "(").replace(">", ")").take(400)

            val prompt = """
Extraia/atualize apenas fatos duráveis sobre Mari (eventos, gostos, pessoas, temas recorrentes). Sem duplicar, sem inventar.
<existentes>$existingJson</existentes>
<mari>$safeUserMsg</mari>
<ia>$safeAiReply</ia>
            """.trimIndent()

            val response = withTimeout(30_000L) {
                extractorModel.generateContent(prompt)
            }
            val jsonStr = response.text ?: return MemoryExtractionResult(emptyList(), emptyList())
            val root = JSONObject(jsonStr)

            val creates = mutableListOf<MemoryExtractionCreate>()
            val createArr = root.optJSONArray("toCreate")
            if (createArr != null) {
                for (i in 0 until createArr.length()) {
                    val obj = createArr.optJSONObject(i) ?: continue
                    val content = obj.optString("content").trim().take(500)
                    if (content.isBlank()) continue
                    val category = MemoryCategory.entries.firstOrNull {
                        it.name == obj.optString("category")
                    } ?: MemoryCategory.ASSUNTO_RECORRENTE
                    val confidence = MemoryConfidence.entries.firstOrNull {
                        it.name == obj.optString("confidence")
                    } ?: MemoryConfidence.ASSUMPTION
                    val snippet = obj.optString("sourceSnippet").trim().take(300)
                    creates.add(MemoryExtractionCreate(content, category, confidence, snippet))
                }
            }

            val updates = mutableListOf<MemoryExtractionUpdate>()
            val updateArr = root.optJSONArray("toUpdate")
            if (updateArr != null) {
                for (i in 0 until updateArr.length()) {
                    val obj = updateArr.optJSONObject(i) ?: continue
                    val id = obj.optString("memoryId").trim()
                    val content = obj.optString("content").trim().take(500)
                    if (id.isBlank() || id !in validExistingIds || content.isBlank()) continue
                    val category = MemoryCategory.entries.firstOrNull {
                        it.name == obj.optString("category")
                    } ?: MemoryCategory.ASSUNTO_RECORRENTE
                    val confidence = MemoryConfidence.entries.firstOrNull {
                        it.name == obj.optString("confidence")
                    } ?: MemoryConfidence.CONFIRMED
                    updates.add(MemoryExtractionUpdate(id, content, category, confidence))
                }
            }

            MemoryExtractionResult(toCreate = creates, toUpdate = updates)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Background memory extraction failed gracefully", e)
            MemoryExtractionResult(emptyList(), emptyList())
        }
    }

    suspend fun extractMemoriesForLiveCall(
        userTranscript: String,
        aiTranscript: String,
        existingMemories: List<MemoryItem>
    ): MemoryExtractionResult {
        return try {
            val config = generationConfig {
                responseMimeType = "application/json"
                responseSchema = memoryExtractionSchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
                maxOutputTokens = 256
            }
            val extractorModel = ai.generativeModel(
                modelName = MODEL_FLASH_LITE,
                generationConfig = config
            )

            val relevantExisting = CompanionPersona.selectRelevantMemories(existingMemories, userTranscript, 12)
            val validExistingIds = existingMemories.mapTo(HashSet()) { it.id }
            val existingJson = relevantExisting.joinToString("\n") { mem ->
                val safeContent = CompanionPersona.sanitizeMemoryText(mem.content).take(140)
                "- ${mem.id}|${mem.category}|${mem.confidence}:$safeContent"
            }.ifBlank { "(nenhuma)" }

            val safeUserSpeech = userTranscript.replace("<", "(").replace(">", ")").take(2000)
            val safeAiSpeech = aiTranscript.replace("<", "(").replace(">", ")").take(1500)

            val prompt = """
Chamada ao vivo (não vai pro chat de texto). Salve tudo de importante na memória: fatos, sentimentos, pessoas, eventos e ao menos 1 resumo curto se houver assunto relevante. Sem duplicar ou inventar.
<existentes>$existingJson</existentes>
<fala_mari>$safeUserSpeech</fala_mari>
<fala_ia>$safeAiSpeech</fala_ia>
            """.trimIndent()

            val response = withTimeout(30_000L) {
                extractorModel.generateContent(prompt)
            }
            val jsonStr = response.text ?: return MemoryExtractionResult(emptyList(), emptyList())
            val root = JSONObject(jsonStr)

            val creates = mutableListOf<MemoryExtractionCreate>()
            val createArr = root.optJSONArray("toCreate")
            if (createArr != null) {
                for (i in 0 until createArr.length()) {
                    val obj = createArr.optJSONObject(i) ?: continue
                    val content = obj.optString("content").trim().take(500)
                    if (content.isBlank()) continue
                    val category = MemoryCategory.entries.firstOrNull {
                        it.name == obj.optString("category")
                    } ?: MemoryCategory.ACONTECIMENTO
                    val confidence = MemoryConfidence.entries.firstOrNull {
                        it.name == obj.optString("confidence")
                    } ?: MemoryConfidence.CONFIRMED
                    val snippet = obj.optString("sourceSnippet").trim().take(300)
                    creates.add(MemoryExtractionCreate(content, category, confidence, snippet))
                }
            }

            val updates = mutableListOf<MemoryExtractionUpdate>()
            val updateArr = root.optJSONArray("toUpdate")
            if (updateArr != null) {
                for (i in 0 until updateArr.length()) {
                    val obj = updateArr.optJSONObject(i) ?: continue
                    val id = obj.optString("memoryId").trim()
                    val content = obj.optString("content").trim().take(500)
                    if (id.isBlank() || id !in validExistingIds || content.isBlank()) continue
                    val category = MemoryCategory.entries.firstOrNull {
                        it.name == obj.optString("category")
                    } ?: MemoryCategory.ACONTECIMENTO
                    val confidence = MemoryConfidence.entries.firstOrNull {
                        it.name == obj.optString("confidence")
                    } ?: MemoryConfidence.CONFIRMED
                    updates.add(MemoryExtractionUpdate(id, content, category, confidence))
                }
            }

            MemoryExtractionResult(toCreate = creates, toUpdate = updates)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Live voice memory extraction failed gracefully", e)
            MemoryExtractionResult(emptyList(), emptyList())
        }
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun connectLiveVoiceSession(
        memories: List<MemoryItem>,
        recentHistory: List<ChatMessage>,
        voiceName: String
    ): LiveSession {
        val recentContext = recentHistory.takeLast(3).joinToString("\n") { msg ->
            val who = if (msg.senderEnum() == MessageSender.USER) "Mari" else "Você"
            "$who: ${msg.text.take(180)}"
        }
        val liveInstruction = buildString {
            append(
                CompanionPersona.buildSystemInstruction(
                    memories = memories,
                    maxMemories = 12,
                    queryHint = recentContext,
                    maxMemoryChars = 160
                )
            )
            append("\nVOZ AO VIVO: frases curtas em PT-BR natural; fale 'vc'/'nn' por extenso.")
            if (recentContext.isNotBlank()) {
                append("\nRecente:\n")
                append(recentContext)
            }
        }

        val liveModel: LiveGenerativeModel = ai.liveModel(
            modelName = MODEL_LIVE_VOICE,
            generationConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                speechConfig = SpeechConfig(voice = Voice(voiceName))
                inputAudioTranscription = AudioTranscriptionConfig()
                outputAudioTranscription = AudioTranscriptionConfig()
            },
            systemInstruction = content { text(liveInstruction) }
        )

        return withTimeout(30_000L) {
            liveModel.connect()
        }
    }

    private fun sanitizeForSpeech(raw: String): String {
        return raw
            .replace("*", "")
            .replace("_", "")
            .replace("`", "")
            .replace("#", "")
            .replace(Regex("\\bvc\\b", RegexOption.IGNORE_CASE), "você")
            .replace(Regex("\\bvcs\\b", RegexOption.IGNORE_CASE), "vocês")
            .replace(Regex("\\bnn\\b", RegexOption.IGNORE_CASE), "não")
            .replace(Regex("\\boq\\b", RegexOption.IGNORE_CASE), "o que")
            .replace(Regex("\\bagr\\b", RegexOption.IGNORE_CASE), "agora")
            .replace(Regex("\\baq\\b", RegexOption.IGNORE_CASE), "aqui")
            .replace(Regex("\\btd\\b", RegexOption.IGNORE_CASE), "tudo")
            .replace(Regex("\\bpq\\b", RegexOption.IGNORE_CASE), "porque")
            .replace(Regex("\\bmds\\b", RegexOption.IGNORE_CASE), "meu deus")
            .trim()
    }

    companion object {
        private const val TAG = "CompanionAiService"
        const val MODEL_CHAT_STANDARD = "gemini-3.5-flash-lite"
        const val MODEL_CHAT_THINKING = "gemini-3.8-flash"
        const val MODEL_FLASH_LITE = "gemini-3.5-flash-lite"
        const val MODEL_FLASH_TTS = "gemini-3.1-flash-tts-preview"
        const val MODEL_LIVE_VOICE = "gemini-3.1-flash-live-preview"
    }
}
