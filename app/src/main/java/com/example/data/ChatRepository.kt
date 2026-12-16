package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.model.BotPersona
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.MessageRole
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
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
import java.util.Locale

const val MAX_USER_PROMPT_CHARS = 30_000
const val MAX_MESSAGE_CHUNK_CHARS = 30_000
private const val MAX_CHUNKS_PER_REPLY = 20
private val MULTIPART_ID_REGEX = Regex("^(.+)_p(\\d{3})$")

data class CreatedThreadMessage(
    val threadId: String,
    val userMessageId: String,
)

class ChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) : ChatStore {
    override fun isCurrentUser(userId: String) = auth.currentUser?.uid == userId

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private fun requireMatchingUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId && uid.isNotBlank()) {
            "Signed-in user mismatch; refusing cross-user Firestore operation."
        }
        return uid
    }

    override fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireMatchingUserId(userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    logFlowErrorIfSignedIn(error, OperationType.GET, path, uid)
                    throw error
                },
        )
    }

    override suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireMatchingUserId(userId)
            val docRef = db.collection("users").document(uid)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val safeName = displayName.trim().ifBlank { "Explorer" }.take(80)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "defaultPersona" to BotPersona.WITTY.name,
                    "customInstructions" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateUserPreferences(
        userId: String,
        defaultPersona: BotPersona,
        customInstructions: String,
        displayName: String?,
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireMatchingUserId(userId)
            val safeInstructions = customInstructions.trim().take(600)
            val docRef = db.collection("users").document(uid)
            val updates = mutableMapOf<String, Any>(
                "defaultPersona" to defaultPersona.name,
                "customInstructions" to safeInstructions,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (!displayName.isNullOrBlank()) {
                updates["displayName"] = displayName.trim().take(80)
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override fun observeThreads(userId: String): Flow<List<ChatThread>> = flow {
        val uid = requireMatchingUserId(userId)
        val path = "users/$uid/threads"
        emitAll(
            db.collection("users").document(uid).collection("threads")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatThread::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).sortedWith(
                        compareByDescending<ChatThread> { it.pinned }
                            .thenByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) },
                    )
                }
                .catch { error ->
                    logFlowErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                },
        )
    }

    override fun observeMessages(userId: String, threadId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireMatchingUserId(userId)
        require(threadId.isNotBlank()) { "Thread ID cannot be blank" }
        val path = "users/$uid/threads/$threadId/messages"
        emitAll(
            db.collection("users").document(uid)
                .collection("threads").document(threadId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    val rawMessages = snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                    coalesceMultipartMessages(rawMessages)
                }
                .catch { error ->
                    logFlowErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                },
        )
    }

    override suspend fun fetchMessagesOnce(userId: String, threadId: String): Result<List<ChatMessage>> {
        val path = "users/$userId/threads/$threadId/messages"
        return try {
            val uid = requireMatchingUserId(userId)
            require(threadId.isNotBlank()) { "Thread ID cannot be blank" }
            val snapshot = db.collection("users").document(uid)
                .collection("threads").document(threadId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get()
                .await()
            val rawMessages = snapshot.toObjects(
                ChatMessage::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
            Result.success(coalesceMultipartMessages(rawMessages))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    override suspend fun createThreadWithUserMessage(
        userId: String,
        title: String,
        persona: BotPersona,
        messageContent: String,
        hasAttachment: Boolean,
        attachmentLabel: String?,
    ): Result<CreatedThreadMessage> {
        var docPath = "users/$userId/threads"
        return try {
            val uid = requireMatchingUserId(userId)
            val safeTitle = title.trim().ifBlank { "New Conversation" }.take(120)
            val trimmedContent = messageContent.trim().ifBlank { "Analyze this attachment." }
            require(trimmedContent.length <= MAX_USER_PROMPT_CHARS) {
                "Message exceeds the $MAX_USER_PROMPT_CHARS-character limit (${trimmedContent.length} characters)."
            }
            val preview = trimmedContent.replace("\n", " ").take(200)

            val threadRef = db.collection("users").document(uid).collection("threads").document()
            val messageRef = threadRef.collection("messages").document()
            docPath = threadRef.path

            val messagePayload = mutableMapOf<String, Any>(
                "userId" to uid,
                "threadId" to threadRef.id,
                "role" to MessageRole.USER.name,
                "content" to trimmedContent,
                "persona" to persona.name,
                "hasAttachment" to hasAttachment,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            val cleanLabel = attachmentLabel?.trim()?.take(120)
            if (!cleanLabel.isNullOrEmpty()) {
                messagePayload["attachmentLabel"] = cleanLabel
            }

            val batch = db.batch()
            batch.set(
                threadRef,
                mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "persona" to persona.name,
                    "pinned" to false,
                    "lastMessagePreview" to preview,
                    "messageCount" to 1,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.set(messageRef, messagePayload)
            batch.commit().await()
            Result.success(CreatedThreadMessage(threadId = threadRef.id, userMessageId = messageRef.id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun appendMessage(
        userId: String,
        threadId: String,
        role: MessageRole,
        content: String,
        persona: BotPersona,
        hasAttachment: Boolean,
        attachmentLabel: String?,
    ): Result<String> {
        val docPath = "users/$userId/threads/$threadId/messages"
        return try {
            val uid = requireMatchingUserId(userId)
            require(threadId.isNotBlank()) { "Thread ID cannot be blank" }
            val trimmedContent = content.trim()
            require(trimmedContent.isNotEmpty()) { "Message content cannot be blank" }

            val chunks = if (role == MessageRole.USER) {
                require(trimmedContent.length <= MAX_USER_PROMPT_CHARS) {
                    "Message exceeds the $MAX_USER_PROMPT_CHARS-character limit (${trimmedContent.length} characters)."
                }
                listOf(trimmedContent)
            } else {
                splitReplyIntoChunks(trimmedContent)
            }

            val preview = chunks.first().replace("\n", " ").take(200)
            val threadRef = db.collection("users").document(uid)
                .collection("threads").document(threadId)
            val messagesCollection = threadRef.collection("messages")
            val baseId = messagesCollection.document().id
            val cleanLabel = attachmentLabel?.trim()?.take(120)

            val batch = db.batch()
            val createdIds = mutableListOf<String>()
            chunks.forEachIndexed { index, chunkContent ->
                val docId = if (chunks.size == 1) {
                    baseId
                } else {
                    String.format(Locale.US, "%s_p%03d", baseId, index + 1)
                }
                createdIds.add(docId)
                val messageRef = messagesCollection.document(docId)
                val messagePayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "threadId" to threadId,
                    "role" to role.name,
                    "content" to chunkContent,
                    "persona" to persona.name,
                    "hasAttachment" to (hasAttachment && index == 0),
                    "createdAt" to FieldValue.serverTimestamp(),
                )
                if (index == 0 && !cleanLabel.isNullOrEmpty()) {
                    messagePayload["attachmentLabel"] = cleanLabel
                }
                batch.set(messageRef, messagePayload)
            }

            batch.update(
                threadRef,
                mapOf(
                    "lastMessagePreview" to preview,
                    "messageCount" to FieldValue.increment(chunks.size.toLong()),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(createdIds.first())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Atomically deletes the previous assistant message document(s) and writes the replacement
     * reply (splitting across ordered multi-part records if needed) in one Firestore WriteBatch.
     */
    override suspend fun replaceAssistantMessages(
        userId: String,
        threadId: String,
        messageIdsToDelete: List<String>,
        newContent: String,
        persona: BotPersona,
    ): Result<List<String>> {
        val docPath = "users/$userId/threads/$threadId/messages"
        return try {
            val uid = requireMatchingUserId(userId)
            require(threadId.isNotBlank()) { "Thread ID cannot be blank" }
            val trimmedContent = newContent.trim()
            require(trimmedContent.isNotEmpty()) { "Replacement reply cannot be blank" }

            val chunks = splitReplyIntoChunks(trimmedContent)
            val preview = chunks.first().replace("\n", " ").take(200)
            val validDeleteIds = messageIdsToDelete.filter { it.isNotBlank() }.distinct()

            val threadRef = db.collection("users").document(uid)
                .collection("threads").document(threadId)
            val messagesCollection = threadRef.collection("messages")
            val baseId = messagesCollection.document().id

            val batch = db.batch()
            validDeleteIds.forEach { oldId ->
                batch.delete(messagesCollection.document(oldId))
            }

            val createdIds = mutableListOf<String>()
            chunks.forEachIndexed { index, chunkContent ->
                val docId = if (chunks.size == 1) {
                    baseId
                } else {
                    String.format(Locale.US, "%s_p%03d", baseId, index + 1)
                }
                createdIds.add(docId)
                val messageRef = messagesCollection.document(docId)
                batch.set(
                    messageRef,
                    mapOf(
                        "userId" to uid,
                        "threadId" to threadId,
                        "role" to MessageRole.ASSISTANT.name,
                        "content" to chunkContent,
                        "persona" to persona.name,
                        "hasAttachment" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            val countDelta = (chunks.size - validDeleteIds.size).toLong()
            batch.update(
                threadRef,
                mapOf(
                    "lastMessagePreview" to preview,
                    "messageCount" to FieldValue.increment(countDelta),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(createdIds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun togglePinThread(userId: String, threadId: String, pinned: Boolean): Result<Unit> {
        val docPath = "users/$userId/threads/$threadId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(threadId.isNotBlank()) { "Thread ID cannot be blank" }
            db.collection("users").document(uid)
                .collection("threads").document(threadId)
                .update(
                    mapOf(
                        "pinned" to pinned,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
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

    override suspend fun renameThread(userId: String, threadId: String, newTitle: String): Result<Unit> {
        val docPath = "users/$userId/threads/$threadId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(threadId.isNotBlank()) { "Thread ID cannot be blank" }
            val safeTitle = newTitle.trim().take(120)
            require(safeTitle.isNotEmpty()) { "Thread title cannot be blank" }
            db.collection("users").document(uid)
                .collection("threads").document(threadId)
                .update(
                    mapOf(
                        "title" to safeTitle,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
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

    override suspend fun updateThreadPersona(
        userId: String,
        threadId: String,
        persona: BotPersona,
    ): Result<Unit> {
        val docPath = "users/$userId/threads/$threadId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(threadId.isNotBlank()) { "Thread ID cannot be blank" }
            db.collection("users").document(uid)
                .collection("threads").document(threadId)
                .update(
                    mapOf(
                        "persona" to persona.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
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

    suspend fun deleteMessage(userId: String, threadId: String, messageId: String): Result<Unit> {
        val docPath = "users/$userId/threads/$threadId/messages/$messageId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(threadId.isNotBlank() && messageId.isNotBlank()) { "IDs cannot be blank" }
            db.collection("users").document(uid)
                .collection("threads").document(threadId)
                .collection("messages").document(messageId)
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

    override suspend fun deleteThread(userId: String, threadId: String): Result<Unit> {
        val docPath = "users/$userId/threads/$threadId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(threadId.isNotBlank()) { "Thread ID cannot be blank" }
            val threadRef = db.collection("users").document(uid)
                .collection("threads").document(threadId)
            val messagesSnapshot = threadRef.collection("messages").get().await()
            for (chunk in messagesSnapshot.documents.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            threadRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun splitReplyIntoChunks(
        text: String,
        maxChunkChars: Int = MAX_MESSAGE_CHUNK_CHARS,
    ): List<String> {
        if (text.length <= maxChunkChars) return listOf(text)

        val chunks = mutableListOf<String>()
        var offset = 0
        while (offset < text.length && chunks.size < MAX_CHUNKS_PER_REPLY) {
            val remaining = text.length - offset
            if (remaining <= maxChunkChars) {
                chunks.add(text.substring(offset))
                offset = text.length
                break
            }

            val windowEnd = offset + maxChunkChars
            val searchStart = (windowEnd - 1_500).coerceAtLeast(offset + 1)
            val splitAt = text.lastIndexOf("\n\n", windowEnd - 1).takeIf { it >= searchStart }?.plus(2)
                ?: text.lastIndexOf('\n', windowEnd - 1).takeIf { it >= searchStart }?.plus(1)
                ?: text.lastIndexOf(' ', windowEnd - 1).takeIf { it >= searchStart }?.plus(1)
                ?: windowEnd

            chunks.add(text.substring(offset, splitAt))
            offset = splitAt
        }

        if (offset < text.length && chunks.isNotEmpty()) {
            val notice = "\n\n_(Reply truncated due to cloud storage limit)_"
            val last = chunks.last()
            val clippedLast = if (last.length + notice.length <= maxChunkChars) {
                last + notice
            } else {
                last.take((maxChunkChars - notice.length).coerceAtLeast(1)) + notice
            }
            chunks[chunks.lastIndex] = clippedLast
        }

        return chunks
    }

    private fun coalesceMultipartMessages(raw: List<ChatMessage>): List<ChatMessage> {
        if (raw.size <= 1) return raw
        val merged = mutableListOf<ChatMessage>()
        var i = 0
        while (i < raw.size) {
            val current = raw[i]
            val match = if (current.resolvedRole() == MessageRole.ASSISTANT) {
                MULTIPART_ID_REGEX.matchEntire(current.id)
            } else {
                null
            }
            if (match == null) {
                merged.add(current)
                i++
                continue
            }

            val basePrefix = match.groupValues[1]
            val parts = mutableListOf(current)
            var next = i + 1
            while (next < raw.size) {
                val candidate = raw[next]
                val candidateMatch = if (candidate.resolvedRole() == MessageRole.ASSISTANT) {
                    MULTIPART_ID_REGEX.matchEntire(candidate.id)
                } else {
                    null
                }
                if (candidateMatch != null && candidateMatch.groupValues[1] == basePrefix) {
                    parts.add(candidate)
                    next++
                } else {
                    break
                }
            }

            if (parts.size == 1) {
                merged.add(current)
            } else {
                val combinedContent = buildString {
                    parts.forEach { append(it.content) }
                }
                merged.add(
                    current.copy(
                        content = combinedContent,
                        partMessageIds = parts.map { it.id },
                    ),
                )
            }
            i = next
        }
        return merged
    }

    private fun logFlowErrorIfSignedIn(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
