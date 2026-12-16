package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class BotPersona(
    val label: String,
    val shortLabel: String,
    val tagline: String,
    val systemPrompt: String,
) {
    REGULAR(
        label = "Regular",
        shortLabel = "Regular",
        tagline = "Direct, candid, and razor-sharp answers",
        systemPrompt = "You are GrokBot in Regular mode: a sharp, candid, highly knowledgeable AI assistant. Be clear, direct, and practical. Skip filler pleasantries and get straight to accurate, well-structured answers using clean Markdown.",
    ),
    WITTY(
        label = "Witty Mode",
        shortLabel = "Witty",
        tagline = "Bold humor, playful cosmic edge, still factual",
        systemPrompt = "You are GrokBot in Witty mode: clever, playfully irreverent, and infused with sharp sci-fi wit while remaining genuinely helpful and factually accurate. Keep banter crisp and entertaining without sacrificing substance.",
    ),
    DEEP(
        label = "Deep Think",
        shortLabel = "Deep",
        tagline = "First-principles breakdowns & trade-offs",
        systemPrompt = "You are GrokBot in Deep Think mode: reason from first principles. Break complex topics into clear mental models, key assumptions, pros/cons, and actionable conclusions using clean Markdown sections and bullets.",
    ),
    CODER(
        label = "Code Engine",
        shortLabel = "Coder",
        tagline = "Production-ready code, architecture & debugging",
        systemPrompt = "You are GrokBot in Code Engine mode: a principal software engineer. Provide clean, idiomatic, runnable code inside fenced markdown blocks with language tags, highlight edge cases concisely, and explain architectural trade-offs.",
    ),
    ;

    companion object {
        fun fromRaw(raw: String?): BotPersona =
            entries.firstOrNull { it.name == raw } ?: WITTY
    }
}

enum class MessageRole {
    USER,
    ASSISTANT,
    ;

    companion object {
        fun fromRaw(raw: String?): MessageRole =
            entries.firstOrNull { it.name == raw } ?: ASSISTANT
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    val userId: String = "",
    val displayName: String = "",
    val defaultPersona: String = BotPersona.WITTY.name,
    val customInstructions: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun resolvedPersona(): BotPersona = BotPersona.fromRaw(defaultPersona)
}

@Keep
@IgnoreExtraProperties
data class ChatThread(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val persona: String = BotPersona.WITTY.name,
    val pinned: Boolean = false,
    val lastMessagePreview: String = "",
    val messageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun resolvedPersona(): BotPersona = BotPersona.fromRaw(persona)
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val threadId: String = "",
    val role: String = MessageRole.USER.name,
    val content: String = "",
    val persona: String = BotPersona.WITTY.name,
    val hasAttachment: Boolean = false,
    val attachmentLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @get:Exclude val partMessageIds: List<String> = emptyList(),
) {
    fun resolvedRole(): MessageRole = MessageRole.fromRaw(role)
    fun resolvedPersona(): BotPersona = BotPersona.fromRaw(persona)

    @Exclude
    fun allDocumentIds(): List<String> =
        if (partMessageIds.isNotEmpty()) {
            partMessageIds
        } else {
            listOfNotNull(id.takeIf { it.isNotBlank() })
        }
}

data class QuickPrompt(
    val title: String,
    val subtitle: String,
    val prompt: String,
    val persona: BotPersona,
)

val DefaultQuickPrompts = listOf(
    QuickPrompt(
        title = "Roast my procrastination",
        subtitle = "Witty cosmic pep talk",
        prompt = "Give me a hilariously sharp, cosmic pep talk to stop procrastinating and ship my weekend project.",
        persona = BotPersona.WITTY,
    ),
    QuickPrompt(
        title = "First-principles breakdown",
        subtitle = "How rockets reach orbit",
        prompt = "Explain orbital mechanics from first principles — why going sideways fast matters more than going straight up.",
        persona = BotPersona.DEEP,
    ),
    QuickPrompt(
        title = "Clean Kotlin coroutine pattern",
        subtitle = "Retry with exponential backoff",
        prompt = "Write a clean, reusable Kotlin coroutine helper for retrying suspend calls with exponential backoff and jitter.",
        persona = BotPersona.CODER,
    ),
    QuickPrompt(
        title = "Rapid decision matrix",
        subtitle = "Compare two ideas fast",
        prompt = "Build a crisp 5-point framework for deciding whether to build a side project as a mobile app or a web app.",
        persona = BotPersona.REGULAR,
    ),
)
