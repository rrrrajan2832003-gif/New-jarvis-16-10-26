package com.example.data

import android.content.Context
import com.example.R
import com.example.model.ConversationMessage
import com.example.model.JarvisSettings
import com.example.model.JarvisVoice
import com.example.model.LanguagePreference
import com.example.model.MemoryCategory
import com.example.model.MessageModality
import com.example.model.MessageRole
import com.example.model.UserMemory
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

interface MemoryManager {
    fun observeProfile(userId: String): Flow<UserProfile?>
    fun observeMemories(userId: String): Flow<List<UserMemory>>
    fun observeConversationHistory(userId: String): Flow<List<ConversationMessage>>

    suspend fun ensureUserProfile(
        userId: String,
        displayName: String,
        email: String?,
        settings: JarvisSettings
    ): Result<Unit>

    suspend fun syncSettingsToProfile(userId: String, settings: JarvisSettings): Result<Unit>

    suspend fun saveApprovedMemory(
        userId: String,
        memoryKey: String,
        content: String,
        category: MemoryCategory
    ): Result<String>

    suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit>
    suspend fun clearAllMemories(userId: String): Result<Int>

    suspend fun saveConversationMessage(
        userId: String,
        sessionId: String,
        role: MessageRole,
        text: String,
        languageCode: String,
        modality: MessageModality
    ): Result<Unit>

    suspend fun clearConversationHistory(userId: String): Result<Int>

    fun buildMemoryContextPrompt(memories: List<UserMemory>): String
}

class FirestoreMemoryManager(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : MemoryManager {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing cloud memory.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user Firestore operation." }
        return uid
    }

    override fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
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

    override fun observeMemories(userId: String): Flow<List<UserMemory>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/memories"
        emitAll(
            db.collection("users").document(uid).collection("memories")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UserMemory::class.java,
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

    override fun observeConversationHistory(userId: String): Flow<List<ConversationMessage>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/messages"
        emitAll(
            db.collection("users").document(uid).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ConversationMessage::class.java,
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

    override suspend fun ensureUserProfile(
        userId: String,
        displayName: String,
        email: String?,
        settings: JarvisSettings
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            val sanitizedName = displayName.trim().ifBlank { "Commander" }.take(80)
            val sanitizedEmail = email?.trim()?.takeIf { it.isNotBlank() }?.take(160)

            if (!existing.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to sanitizedName,
                    "preferredLanguage" to settings.preferredLanguage.name,
                    "voiceName" to settings.voice.apiName,
                    "memoryEnabled" to settings.memoryEnabled,
                    "autoReconnect" to settings.autoReconnect,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (sanitizedEmail != null) {
                    payload["email"] = sanitizedEmail
                }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "displayName" to sanitizedName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (sanitizedEmail != null) {
                    updates["email"] = sanitizedEmail
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun syncSettingsToProfile(
        userId: String,
        settings: JarvisSettings
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "preferredLanguage" to settings.preferredLanguage.name,
                        "voiceName" to settings.voice.apiName,
                        "memoryEnabled" to settings.memoryEnabled,
                        "autoReconnect" to settings.autoReconnect,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ensureUserProfile(
                    userId = uid,
                    displayName = auth.currentUser?.displayName ?: "Commander",
                    email = auth.currentUser?.email,
                    settings = settings
                ).getOrThrow()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun saveApprovedMemory(
        userId: String,
        memoryKey: String,
        content: String,
        category: MemoryCategory
    ): Result<String> {
        val cleanKey = memoryKey.trim().ifBlank { "note" }.take(80)
        val cleanContent = content.trim().take(500)
        require(cleanContent.isNotEmpty()) { "Memory content must not be empty." }

        var docPath = "users/$userId/memories"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid).collection("memories").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "memoryKey" to cleanKey,
                "content" to cleanContent,
                "category" to category.name,
                "approvedByUser" to true,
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

    override suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val docPath = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireUserId(userId)
            require(memoryId.isNotBlank()) { "Memory ID must not be blank." }
            db.collection("users").document(uid)
                .collection("memories").document(memoryId)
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

    override suspend fun clearAllMemories(userId: String): Result<Int> {
        val colPath = "users/$userId/memories"
        return try {
            val uid = requireUserId(userId)
            val snapshot = db.collection("users").document(uid)
                .collection("memories")
                .get()
                .await()
            val docs = snapshot.documents
            docs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(docs.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }

    override suspend fun saveConversationMessage(
        userId: String,
        sessionId: String,
        role: MessageRole,
        text: String,
        languageCode: String,
        modality: MessageModality
    ): Result<Unit> {
        val cleanText = text.trim().take(4000)
        if (cleanText.isEmpty()) return Result.success(Unit)

        val cleanSessionId = sessionId.trim().ifBlank { "default" }.take(80)
        val cleanLang = languageCode.trim().ifBlank { "en" }.take(16)
        var docPath = "users/$userId/messages"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid).collection("messages").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "sessionId" to cleanSessionId,
                "role" to role.name,
                "text" to cleanText,
                "languageCode" to cleanLang,
                "modality" to modality.name,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun clearConversationHistory(userId: String): Result<Int> {
        val colPath = "users/$userId/messages"
        return try {
            val uid = requireUserId(userId)
            val snapshot = db.collection("users").document(uid)
                .collection("messages")
                .get()
                .await()
            val docs = snapshot.documents
            docs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(docs.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }

    override fun buildMemoryContextPrompt(memories: List<UserMemory>): String {
        if (memories.isEmpty()) return ""
        return memories
            .filter { it.approvedByUser }
            .take(15)
            .joinToString("\n") { mem ->
                "- [${mem.category}] ${mem.memoryKey}: ${mem.content}"
            }
    }
}
