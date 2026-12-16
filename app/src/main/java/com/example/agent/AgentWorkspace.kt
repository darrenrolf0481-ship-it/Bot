package com.example.agent

import android.content.Context
import com.example.core.ThemePreferences
import com.example.data.*
import com.example.model.*
import com.example.ui.chat.ChatViewModel
import com.example.ui.chat.FeedState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import org.json.JSONObject

internal class AgentWorkspace(context: Context, private val vm: ChatViewModel) {
    private val db = vm.repository
    private val user = vm.currentUserId
    private val state get() = vm.uiState.value
    private val lock = Mutex()
    private val tools = AgentTools().apply {
        registerChat()
        registerPreferences(vm, ThemePreferences(context.applicationContext))
        registerIntegrations(vm)
    }

    // Keep the same feeds as Compose active while the user switches to an on-device agent.
    fun subscribe(scope: CoroutineScope) {
        listOf(vm.threadsState, vm.messagesState, vm.providerConfig, vm.neuralMemoryConfig,
            vm.agentSkillState, vm.avatarConfig).forEach { it.launchIn(scope) }
    }

    suspend fun dispatch(request: JSONObject): JSONObject = withContext(Dispatchers.Main.immediate) {
        checkSession()
        val exclusive = request.optString("name") !in setOf("discover", "status", "stop")
        if (exclusive && !lock.tryLock()) throw AgentError("busy", "Another command is running.")
        try {
            tools.dispatch(request).also { checkSession() }
        } finally {
            if (exclusive) lock.unlock()
        }
    }

    private fun checkSession() {
        if (!db.isCurrentUser(user)) throw AgentError("signed_out", "The workspace has changed.")
    }

    private fun idle() {
        if (state.isStreaming) throw AgentError("busy", "Stop the current turn or wait for it to finish.")
    }

    private fun status() = json(
        "workspace" to if (vm.local) "local" else "firebase",
        "threadId" to state.activeThreadId, "persona" to state.selectedPersona.name,
        "provider" to vm.providerConfig.value.provider.name, "providerProblem" to vm.providerProblem(),
        "turnId" to state.turnId, "turnStatus" to state.turnStatus, "replyId" to state.replyId,
        "streamingText" to state.streamingText, "canRetry" to state.canRetryFailedTurn,
        "hasError" to (state.errorMessage != null), "search" to state.searchQuery,
    )

    private suspend fun threads(): List<ChatThread> =
        when (val feed = vm.threadsState.first { it !is FeedState.Loading }) {
            is FeedState.Success -> feed.data
            else -> throw AgentError("unavailable", "Unable to load threads.")
        }

    private suspend fun JSONObject.thread(): ChatThread {
        val id = getString("threadId")
        return threads().firstOrNull { it.id == id && it.userId == user }
            ?: throw AgentError("not_found", "Unknown thread.")
    }

    private suspend fun select(thread: ChatThread?) {
        idle()
        if (thread == null) vm.startNewChat() else vm.selectThread(thread)
        val id = thread?.id
        val feed = vm.messagesState.first {
            it is FeedState.Error || (it is FeedState.Success && it.data.threadId == id)
        }
        if (feed is FeedState.Error || state.activeThreadId != id) {
            throw AgentError("unavailable", "Conversation changed or could not load.")
        }
    }

    private suspend fun ready() {
        idle()
        val provider = vm.providerPreferences.configFlow.first()
        vm.providerConfig.first { it == provider }
        vm.providerProblem()?.let { throw AgentError("configuration", it) }
        val skills = vm.agentSkillPreferences.stateFlow.first()
        vm.agentSkillState.first { it == skills }
        val memory = vm.neuralMemoryPreferences.configFlow.first()
        vm.neuralMemoryConfig.first { it == memory }
        checkSession()
        idle()
    }

    private fun AgentTools.registerChat() {
        val id = string("threadId", max = 128)
        val persona = choice<BotPersona>("persona", false)
        tool("status", "Get current workspace, latest turn ID, status, partial text and saved reply ID.") { status() }
        tool("threads", "List saved conversations, most recent and pinned first.") {
            json("threads" to JSONArray(threads().map {
                json("threadId" to it.id, "title" to it.title, "pinned" to it.pinned,
                    "persona" to it.persona, "preview" to it.lastMessagePreview,
                    "messageCount" to it.messageCount, "updatedAt" to it.updatedAt?.toDate()?.time)
            }))
        }
        tool("messages", "Read a page in chronological order. Default limit 50.", id,
            count("offset"), count("limit", 1, 100)) {
            val target = thread()
            val rows = db.fetchMessagesOnce(user, target.id).getOrThrow()
            val page = rows.drop(optInt("offset")).take(optInt("limit", 50))
            json("total" to rows.size, "messages" to JSONArray(page.map {
                json("id" to it.id, "role" to it.role, "content" to it.content,
                    "persona" to it.persona, "attachment" to it.attachmentLabel,
                    "createdAt" to it.createdAt?.toDate()?.time)
            }))
        }
        tool("select", "Open a saved thread. Use threadId=new for a blank chat.", id) {
            select(if (getString("threadId") == "new") null else thread())
            status()
        }
        tool("search", "Set the drawer's search text. Empty clears it.", string("query", allowEmpty = true)) {
            vm.updateSearchQuery(getString("query"))
            status()
        }
        tool("persona", "Set the persona on the selected conversation or draft.", choice<BotPersona>("persona")) {
            idle()
            val value = enumValueOf<BotPersona>(getString("persona"))
            val target = state.activeThreadId
            if (target != null) db.updateThreadPersona(user, target, value).getOrThrow()
            if (state.activeThreadId == target) vm.setSelectedPersona(value)
            status()
        }
        tool("pin", "Pin or unpin a conversation.", id, flag("pinned")) {
            db.togglePinThread(user, thread().id, getBoolean("pinned")).getOrThrow()
            JSONObject()
        }
        tool("rename", "Change a saved conversation title.", id, string("title", max = 120)) {
            db.renameThread(user, thread().id, getString("title")).getOrThrow()
            JSONObject()
        }
        tool("delete", "Permanently delete a thread and its messages. Requires confirm=true.", id, flag("confirm")) {
            if (!getBoolean("confirm")) invalid("Deletion requires confirm=true.")
            val target = thread()
            idle()
            db.deleteThread(user, target.id).getOrThrow()
            if (state.activeThreadId == target.id) vm.startNewChat()
            json("deleted" to target.id)
        }
        tool("append", "Save a USER or ASSISTANT message without calling AI. Start with threadId=new and USER.",
            id, choice<MessageRole>("role"), string("content"), persona) {
            idle()
            val text = getString("content").trim()
            val role = enumValueOf<MessageRole>(getString("role"))
            val result = if (getString("threadId") == "new") {
                if (role != MessageRole.USER) invalid("Start a conversation with USER.")
                db.createThreadWithUserMessage(user, text.replace('\n', ' ').take(44),
                    choice("persona", state.selectedPersona), text, false).getOrThrow().let {
                    it.threadId to it.userMessageId
                }
            } else {
                val target = thread()
                target.id to db.appendMessage(user, target.id, role, text,
                    choice("persona", target.resolvedPersona()), false).getOrThrow()
            }
            vm.threadsState.first { it is FeedState.Success && it.data.any { row -> row.id == result.first } }
            if (state.activeThreadId == result.first) {
                vm.messagesState.first { it is FeedState.Success && it.data.messages.any { row -> row.id == result.second } }
            }
            json("threadId" to result.first, "messageId" to result.second)
        }
        tool("send", "Send with configured AI to threadId=new or a saved ID. Poll status then messages. Optional attachment uses name, kind and base64 data or UTF-8 text.",
            id, string("prompt", false, MAX_USER_PROMPT_CHARS, true), persona,
            string("name", false, 120), choice<AttachmentKind>("kind", false),
            string("data", false, LocalAgentServer.MAX_REQUEST_BYTES), string("text", false, 120_000)) {
            val prompt = optString("prompt")
            val attachment = withContext(Dispatchers.Default) { attachment() }
            if (prompt.isBlank() && attachment == null) invalid("A prompt or attachment is required.")
            ready()
            select(if (getString("threadId") == "new") null else thread())
            checkSession()
            if (!vm.sendMessage(prompt, attachment, choice("persona", state.selectedPersona))) {
                throw AgentError("rejected", "Unable to start generation.")
            }
            status()
        }
        tool("retry", "Retry the current failed turn without duplicating its saved user message.", count("turnId", required = true)) {
            ready()
            if (getLong("turnId") != state.turnId || !state.canRetryFailedTurn) invalid("No matching failed turn.")
            val old = state.turnId
            vm.retryLastFailedTurn()
            if (state.turnId == old) throw AgentError("rejected", "Retry unavailable.")
            status()
        }
        tool("regenerate", "Replace the last answer after successful generation. Poll status.", id) {
            ready()
            select(thread())
            val old = state.turnId
            vm.regenerateLastReply()
            if (state.turnId == old) throw AgentError("rejected", "Need a user message and any original attachment.")
            status()
        }
        tool("stop", "Stop generation for the specified running turn.", count("turnId", required = true)) {
            if (!state.isStreaming || getLong("turnId") != state.turnId) invalid("No matching running turn.")
            vm.stopStreaming()
            status()
        }
        tool("export", "Export a thread or omit threadId to export all.", id.copy(required = false),
            choice<ChatExportFormat>("format")) {
            val all = !has("threadId")
            val rows = (if (all) threads() else listOf(thread())).map {
                ExportableThread(it, db.fetchMessagesOnce(user, it.id).getOrThrow())
            }
            val export = withContext(Dispatchers.Default) {
                ChatHistoryExporter.prepareExport(rows,
                    if (all) ChatExportScope.ALL_THREADS else ChatExportScope.SINGLE_THREAD,
                    enumValueOf(getString("format")))
            }
            json("fileName" to export.fileName, "content" to export.content)
        }
        tool("usage", "Get session token counts and costs. Optionally reset after reading.", flag("reset", false)) {
            val records = state.sessionUsageRecords
            if (optBoolean("reset")) vm.resetSessionUsageCounter()
            json("turns" to JSONArray(records.map {
                json("threadId" to it.threadId, "provider" to it.provider.name, "model" to it.modelId,
                    "input" to it.inputTokens, "output" to it.outputTokens, "thoughts" to it.thoughtsTokens,
                    "estimatedCostUsd" to it.estimatedCostUsd, "exact" to it.isExactFromApi)
            }))
        }
    }
}
