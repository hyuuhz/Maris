package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.ai.MariProfileSeed
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.AppThemeOption
import com.example.data.model.ChatMessage
import com.example.data.model.MaleVoice
import com.example.data.model.MemoryCategory
import com.example.data.model.MemoryConfidence
import com.example.data.model.MemoryItem
import com.example.data.model.MessageKind
import com.example.data.model.MessageSender
import com.example.data.model.PlanTier
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CompanionRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Usuário precisa estar autenticado com Google.")
    }

    private fun requireValidDocId(docId: String) {
        require(VALID_DOC_ID_REGEX.matches(docId)) { "Identificador de documento inválido." }
    }

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Usuário autenticado divergente." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureProfileExists(userId: String, displayName: String?): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            val docRef = db.collection("users").document(uid)
            val cached = runCatching { docRef.get(Source.CACHE).await() }.getOrNull()
            if (cached != null && cached.exists()) {
                return Result.success(Unit)
            }
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeName = displayName?.trim()?.take(80)?.ifBlank { "Mari" } ?: "Mari"
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "preferredVoice" to MaleVoice.UMBRIEL.apiName,
                    "autoPlayVoiceReplies" to true,
                    "deepThinkingDefault" to false,
                    "aiRepliesUsed" to 0,
                    "aiReplyLimit" to 200,
                    "planTier" to PlanTier.FREE.name,
                    "themeOption" to AppThemeOption.PURPLE_CUTE.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePreferences(
        userId: String,
        preferredVoice: MaleVoice? = null,
        autoPlayVoiceReplies: Boolean? = null,
        deepThinkingDefault: Boolean? = null,
        displayName: String? = null,
        themeOption: AppThemeOption? = null
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            preferredVoice?.let { updates["preferredVoice"] = it.apiName }
            autoPlayVoiceReplies?.let { updates["autoPlayVoiceReplies"] = it }
            deepThinkingDefault?.let { updates["deepThinkingDefault"] = it }
            themeOption?.let { updates["themeOption"] = it.name }
            displayName?.let {
                val trimmed = it.trim().take(80)
                if (trimmed.isNotEmpty()) updates["displayName"] = trimmed
            }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun incrementAiRepliesUsed(userId: String): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "aiRepliesUsed" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun applyQuotaUpgrade(
        userId: String,
        planTier: PlanTier,
        currentUsed: Int,
        currentLimit: Int
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            val nextLimit = when (planTier) {
                PlanTier.PACK_100 -> maxOf(currentLimit, currentUsed) + 100
                PlanTier.UNLIMITED -> maxOf(currentLimit, currentUsed) + 10000
                PlanTier.FREE -> currentLimit
            }.coerceAtMost(1_000_000)

            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "planTier" to planTier.name,
                        "aiReplyLimit" to nextLimit,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    fun observeMessages(userId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Usuário autenticado divergente." }
        val path = "users/$uid/messages"
        emitAll(
            db.collection("users").document(uid).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addMessage(
        userId: String,
        sender: MessageSender,
        text: String,
        kind: MessageKind,
        audioDurationMs: Long = 0L,
        usedDeepThinking: Boolean = false,
        voiceName: String = ""
    ): Result<String> {
        var docPath = "users/$userId/messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            val cleanText = text.trim().take(12000)
            require(cleanText.isNotEmpty()) { "A mensagem não pode ficar vazia." }
            val safeDuration = audioDurationMs.coerceIn(0L, 600_000L)
            val safeVoice = voiceName.trim().take(40)

            val docRef = db.collection("users").document(uid).collection("messages").document()
            docPath = docRef.path
            val payload = mapOf(
                "sender" to sender.name,
                "text" to cleanText,
                "kind" to kind.name,
                "audioDurationMs" to safeDuration,
                "usedDeepThinking" to usedDeepThinking,
                "voiceName" to safeVoice,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMessageAudioMetadata(
        userId: String,
        messageId: String,
        audioDurationMs: Long,
        voiceName: String
    ): Result<Unit> {
        val docPath = "users/$userId/messages/$messageId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            requireValidDocId(messageId)
            db.collection("users").document(uid).collection("messages").document(messageId)
                .update(
                    mapOf(
                        "audioDurationMs" to audioDurationMs.coerceIn(0L, 600_000L),
                        "voiceName" to voiceName.trim().take(40),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    fun observeMemories(userId: String): Flow<List<MemoryItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Usuário autenticado divergente." }
        val path = "users/$uid/memories"
        emitAll(
            db.collection("users").document(uid).collection("memories")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MemoryItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun seedMariBaselineMemoriesIfNeeded(userId: String): Result<Boolean> {
        val basePath = "users/$userId/memories"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            val memoriesRef = db.collection("users").document(uid).collection("memories")
            val cachedMarker = runCatching {
                memoriesRef.document("seed_mari_01").get(Source.CACHE).await()
            }.getOrNull()
            if (cachedMarker != null && cachedMarker.exists()) {
                return Result.success(false)
            }
            val markerDoc = memoriesRef.document("seed_mari_01").get().await()
            if (markerDoc.exists()) {
                return Result.success(false)
            }

            val batch = db.batch()
            for (item in MariProfileSeed.entries) {
                requireValidDocId(item.id)
                val payload = mapOf(
                    "content" to item.content.trim().take(500),
                    "category" to item.category.name,
                    "confidence" to item.confidence.name,
                    "sourceSnippet" to item.sourceSnippet.trim().take(300),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(memoriesRef.document(item.id), payload)
            }
            batch.commit().await()
            Result.success(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, basePath)
            Result.failure(e)
        }
    }

    suspend fun getMemoriesOnce(userId: String): List<MemoryItem> {
        val path = "users/$userId/memories"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            val snapshot = db.collection("users").document(uid).collection("memories")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(50)
                .get()
                .await()
            snapshot.toObjects(MemoryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            emptyList()
        }
    }

    suspend fun addMemory(
        userId: String,
        content: String,
        category: MemoryCategory,
        confidence: MemoryConfidence,
        sourceSnippet: String = ""
    ): Result<String> {
        var docPath = "users/$userId/memories"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            val cleanContent = content.trim().take(500)
            require(cleanContent.isNotEmpty()) { "A memória não pode ficar vazia." }
            val cleanSnippet = sourceSnippet.trim().take(300)

            val docRef = db.collection("users").document(uid).collection("memories").document()
            docPath = docRef.path
            val payload = mapOf(
                "content" to cleanContent,
                "category" to category.name,
                "confidence" to confidence.name,
                "sourceSnippet" to cleanSnippet,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMemory(
        userId: String,
        memoryId: String,
        content: String,
        category: MemoryCategory,
        confidence: MemoryConfidence,
        sourceSnippet: String = ""
    ): Result<Unit> {
        val docPath = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            requireValidDocId(memoryId)
            val cleanContent = content.trim().take(500)
            require(cleanContent.isNotEmpty()) { "A memória não pode ficar vazia." }

            db.collection("users").document(uid).collection("memories").document(memoryId)
                .update(
                    mapOf(
                        "content" to cleanContent,
                        "category" to category.name,
                        "confidence" to confidence.name,
                        "sourceSnippet" to sourceSnippet.trim().take(300),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val docPath = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            requireValidDocId(memoryId)
            db.collection("users").document(uid).collection("memories").document(memoryId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAllPrivateData(userId: String): Result<Unit> {
        val basePath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            val userDoc = db.collection("users").document(uid)

            val messages = userDoc.collection("messages").get().await()
            for (chunk in messages.documents.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            val memories = userDoc.collection("memories").get().await()
            for (chunk in memories.documents.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, basePath)
            Result.failure(e)
        }
    }

    private companion object {
        val VALID_DOC_ID_REGEX = Regex("^[a-zA-Z0-9_-]{1,128}$")
    }
}
