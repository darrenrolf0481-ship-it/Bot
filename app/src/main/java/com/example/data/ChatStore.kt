package com.example.data

import com.example.model.*
import kotlinx.coroutines.flow.Flow

interface ChatStore {
    fun isCurrentUser(userId: String): Boolean
    fun observeUserProfile(userId: String): Flow<UserProfile?>
    fun observeThreads(userId: String): Flow<List<ChatThread>>
    fun observeMessages(userId: String, threadId: String): Flow<List<ChatMessage>>
    suspend fun fetchMessagesOnce(userId: String, threadId: String): Result<List<ChatMessage>>
    suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit>
    suspend fun updateUserPreferences(
        userId: String, defaultPersona: BotPersona, customInstructions: String, displayName: String? = null,
    ): Result<Unit>
    suspend fun createThreadWithUserMessage(
        userId: String, title: String, persona: BotPersona, messageContent: String,
        hasAttachment: Boolean, attachmentLabel: String? = null,
    ): Result<CreatedThreadMessage>
    suspend fun appendMessage(
        userId: String, threadId: String, role: MessageRole, content: String, persona: BotPersona,
        hasAttachment: Boolean, attachmentLabel: String? = null,
    ): Result<String>
    suspend fun replaceAssistantMessages(
        userId: String, threadId: String, messageIdsToDelete: List<String>, newContent: String, persona: BotPersona,
    ): Result<List<String>>
    suspend fun togglePinThread(userId: String, threadId: String, pinned: Boolean): Result<Unit>
    suspend fun renameThread(userId: String, threadId: String, newTitle: String): Result<Unit>
    suspend fun updateThreadPersona(userId: String, threadId: String, persona: BotPersona): Result<Unit>
    suspend fun deleteThread(userId: String, threadId: String): Result<Unit>
}
