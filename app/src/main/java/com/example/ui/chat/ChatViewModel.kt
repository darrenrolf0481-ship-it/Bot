package com.example.ui.chat

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AgentSkillPreferences
import com.example.core.AgentSkillState
import com.example.core.AiProvider
import com.example.core.AiProviderConfig
import com.example.core.ProviderSettings
import com.example.core.AvatarPreferences
import com.example.core.DEFAULT_NEURAL_MEMORY_BRAIN_ID
import com.example.core.DEFAULT_OMNIROUTER_BASE_URL
import com.example.core.DEFAULT_OMNIROUTER_MODEL
import com.example.core.DEFAULT_OPENROUTER_MODEL
import com.example.core.NeuralMemoryConfig
import com.example.core.NeuralMemoryDepth
import com.example.core.NeuralMemoryPreferences
import com.example.core.NeuralMemoryType
import com.example.core.RouterModelPreset
import com.example.core.isValidNeuralBrainId
import com.example.core.normalizeNeuralMemoryBaseUrl
import com.example.core.normalizeOmniRouterBaseUrl
import com.example.data.ChatAttachment
import com.example.data.ChatExportFormat
import com.example.data.ChatExportScope
import com.example.data.ChatHistoryExporter
import com.example.data.ChatStore
import com.example.data.LocalChatStore
import com.example.data.ExportableThread
import com.example.data.GitHubClient
import com.example.data.GrokAiService
import com.example.data.MAX_USER_PROMPT_CHARS
import com.example.data.NeuralMemoryBrainStats
import com.example.data.NeuralMemoryClient
import com.example.data.NeuralMemoryQueryResult
import com.example.data.PreparedChatExport
import com.example.model.AgentSkill
import com.example.model.BotPersona
import com.example.model.BuiltInAgentSkills
import com.example.model.ChatAvatarConfig
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.MAX_ACTIVE_SKILLS
import com.example.model.MessageRole
import com.example.model.SkillCategory
import com.example.model.SkillLane
import com.example.model.SkillPolicy
import com.example.model.TurnUsageRecord
import com.example.model.UserProfile
import com.example.model.parseSkillMarkdown
import com.example.model.validateSafeSkillMarkdown
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "ChatViewModel"
private const val STOP_TIMEOUT_MS = 5000L
private const val MAX_CACHED_ATTACHMENTS = 12
private const val NEURAL_MEMORY_RECALL_TIMEOUT_MS = 4500L

sealed interface FeedState<out T> {
    data object Loading : FeedState<Nothing>
    data class Success<T>(val data: T) : FeedState<T>
    data class Error(val message: String) : FeedState<Nothing>
}

data class ThreadMessages(
    val threadId: String?,
    val messages: List<ChatMessage>,
)

sealed interface ProviderKeyTestState {
    data object Idle : ProviderKeyTestState
    data object Testing : ProviderKeyTestState
    data class Verified(val message: String) : ProviderKeyTestState
    data class Failed(val message: String) : ProviderKeyTestState
}

data class ChatUiState(
    val turnId: Long = 0,
    val turnStatus: String = "idle",
    val replyId: String? = null,
    val activeThreadId: String? = null,
    val selectedPersona: BotPersona = BotPersona.WITTY,
    val isStreaming: Boolean = false,
    val streamingText: String = "",
    val streamingPersona: BotPersona = BotPersona.WITTY,
    val searchQuery: String = "",
    val errorMessage: String? = null,
    val statusBanner: String? = null,
    val canRetryFailedTurn: Boolean = false,
    val isSavingSettings: Boolean = false,
    val isTranscribingAudio: Boolean = false,
    val providerKeyTestState: ProviderKeyTestState = ProviderKeyTestState.Idle,
    val liveOpenRouterFreeModels: List<RouterModelPreset> = emptyList(),
    val isLoadingFreeModels: Boolean = false,
    val freeModelsStatus: String? = null,
    val isRecallingMemory: Boolean = false,
    val lastNeuralRecall: NeuralMemoryQueryResult? = null,
    val neuralQueryResult: NeuralMemoryQueryResult? = null,
    val neuralBrainStats: NeuralMemoryBrainStats? = null,
    val isLoadingBrainStats: Boolean = false,
    val isQueryingMemory: Boolean = false,
    val isEncodingMemory: Boolean = false,
    val neuralMemoryStatus: String? = null,
    val neuralMemoryHealthState: ProviderKeyTestState = ProviderKeyTestState.Idle,
    val isImportingSkill: Boolean = false,
    val skillStatusMessage: String? = null,
    val isPreparingExport: Boolean = false,
    val preparedExport: PreparedChatExport? = null,
    val exportError: String? = null,
    val sessionUsageRecords: List<TurnUsageRecord> = emptyList(),
)

private data class FailedTurnState(
    val threadId: String?,
    val savedUserMessageId: String?,
    val prompt: String,
    val attachment: ChatAttachment?,
    val hadAttachment: Boolean,
    val attachmentLabel: String?,
    val persona: BotPersona,
    val priorMessages: List<ChatMessage>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    internal val repository: ChatStore,
    internal val aiService: GrokAiService,
    internal val providerPreferences: ProviderSettings,
    internal val neuralMemoryPreferences: NeuralMemoryPreferences,
    internal val agentSkillPreferences: AgentSkillPreferences,
    internal val avatarPreferences: AvatarPreferences,
    internal val currentUserId: String,
    private val userDisplayName: String,
    internal val neuralMemoryClient: NeuralMemoryClient = NeuralMemoryClient(),
    internal val gitHubClient: GitHubClient = GitHubClient(),
) : ViewModel() {
    internal val local get() = repository is LocalChatStore

    override fun onCleared() {
        (repository as? LocalChatStore)?.close()
    }

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val activeThreadIdFlow = MutableStateFlow<String?>(null)
    private var streamingJob: Job? = null
    private var transcriptionJob: Job? = null
    private var keyTestJob: Job? = null
    private var freeModelsJob: Job? = null
    private var neuralHealthJob: Job? = null
    private var neuralQueryJob: Job? = null
    private var neuralStatsJob: Job? = null
    private var skillImportJob: Job? = null
    private var exportJob: Job? = null
    private var hasInitializedPersonaFromProfile = false

    private var failedTurn: FailedTurnState? = null
    private val attachmentCache = LinkedHashMap<String, ChatAttachment>()

    val providerConfig: StateFlow<AiProviderConfig> = providerPreferences.configFlow
        .catch { error ->
            Log.w(TAG, "Error observing AI provider preferences", error)
            emit(AiProviderConfig())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = AiProviderConfig(),
        )

    val neuralMemoryConfig: StateFlow<NeuralMemoryConfig> = neuralMemoryPreferences.configFlow
        .catch { error ->
            Log.w(TAG, "Error observing NeuralMemory preferences", error)
            emit(NeuralMemoryConfig())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = NeuralMemoryConfig(),
        )

    val agentSkillState: StateFlow<AgentSkillState> = agentSkillPreferences.stateFlow
        .catch { error ->
            Log.w(TAG, "Error observing Agent Skills preferences", error)
            emit(AgentSkillState())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = AgentSkillState(),
        )

    val avatarConfig: StateFlow<ChatAvatarConfig> = avatarPreferences.configFlow
        .catch { error ->
            Log.w(TAG, "Error observing Chat Avatar preferences", error)
            emit(ChatAvatarConfig())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ChatAvatarConfig(),
        )

    val userProfile: StateFlow<UserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing user profile", firestoreError ?: error)
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = null,
        )

    val threadsState: StateFlow<FeedState<List<ChatThread>>> = repository.observeThreads(currentUserId)
        .map<List<ChatThread>, FeedState<List<ChatThread>>> { FeedState.Success(it) }
        .catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing chat threads", root)
            emit(FeedState.Error(root.localizedMessage ?: "Failed to load conversations."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = FeedState.Loading,
        )

    val messagesState: StateFlow<FeedState<ThreadMessages>> = activeThreadIdFlow
        .flatMapLatest { threadId ->
            if (threadId.isNullOrBlank()) {
                flowOf(FeedState.Success(ThreadMessages(threadId = null, messages = emptyList())))
            } else {
                repository.observeMessages(currentUserId, threadId)
                    .map<List<ChatMessage>, FeedState<ThreadMessages>> { list ->
                        FeedState.Success(ThreadMessages(threadId = threadId, messages = list))
                    }
                    .onStart { emit(FeedState.Loading) }
                    .catch { error ->
                        val firestoreError = unwrapFirestoreError(error)
                        if (firestoreError == null && error is CancellationException) throw error
                        val root = firestoreError ?: error
                        Log.w(TAG, "Error observing messages", root)
                        emit(FeedState.Error(root.localizedMessage ?: "Failed to load messages."))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = FeedState.Success(ThreadMessages(threadId = null, messages = emptyList())),
        )

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(currentUserId, userDisplayName)
        }
        viewModelScope.launch {
            userProfile.collect { profile ->
                if (profile != null && !hasInitializedPersonaFromProfile && activeThreadIdFlow.value == null) {
                    hasInitializedPersonaFromProfile = true
                    _uiState.update { it.copy(selectedPersona = profile.resolvedPersona()) }
                }
            }
        }
    }

    fun startNewChat() {
        stopStreaming()
        failedTurn = null
        activeThreadIdFlow.value = null
        val defaultPersona = userProfile.value?.resolvedPersona() ?: _uiState.value.selectedPersona
        _uiState.update {
            it.copy(
                activeThreadId = null,
                selectedPersona = defaultPersona,
                errorMessage = null,
                canRetryFailedTurn = false,
                lastNeuralRecall = null,
            )
        }
    }

    fun selectThread(thread: ChatThread) {
        if (thread.id == activeThreadIdFlow.value) return
        stopStreaming()
        failedTurn = null
        activeThreadIdFlow.value = thread.id
        _uiState.update {
            it.copy(
                activeThreadId = thread.id,
                selectedPersona = thread.resolvedPersona(),
                errorMessage = null,
                canRetryFailedTurn = false,
                lastNeuralRecall = null,
            )
        }
    }

    fun selectPersona(persona: BotPersona) {
        setSelectedPersona(persona)
        val threadId = activeThreadIdFlow.value ?: return
        viewModelScope.launch {
            repository.updateThreadPersona(currentUserId, threadId, persona)
        }
    }

    internal fun setSelectedPersona(persona: BotPersona) {
        _uiState.update { it.copy(selectedPersona = persona) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun clearError() {
        failedTurn = null
        _uiState.update { it.copy(errorMessage = null, canRetryFailedTurn = false) }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun stopStreaming() {
        val job = streamingJob ?: return
        streamingJob = null
        job.cancel(StoppedByUser())
        _uiState.update {
            it.copy(
                turnStatus = "stopped",
                isRecallingMemory = false,
                isStreaming = false,
                streamingText = "",
            )
        }
    }

    private class StoppedByUser : CancellationException("Generation stopped")

    internal fun providerProblem(): String? = with(providerConfig.value) {
        when {
            local && provider == AiProvider.GEMINI -> "Gemini requires Firebase. Choose a router in Settings."
            provider == AiProvider.OPENROUTER && !hasEffectiveOpenRouterKey -> "Configure an OpenRouter key in Settings."
            provider == AiProvider.OMNIROUTER && !hasEffectiveOmniRouterKey -> "Configure an OmniRouter key in Settings."
            else -> null
        }
    }

    fun transcribeVoiceAudio(
        audioBytes: ByteArray,
        mimeType: String,
        onTranscriptReady: (String) -> Unit,
    ) {
        if (local) {
            _uiState.update { it.copy(errorMessage = "Transcription requires Firebase.") }
            return
        }
        if (audioBytes.isEmpty()) return
        cancelVoiceTranscription()
        _uiState.update {
            it.copy(
                isTranscribingAudio = true,
                errorMessage = null,
            )
        }
        transcriptionJob = viewModelScope.launch {
            try {
                val transcript = aiService.transcribeAudio(
                    audioBytes = audioBytes,
                    mimeType = mimeType,
                )
                if (transcript.isNotBlank()) {
                    onTranscriptReady(transcript)
                } else {
                    _uiState.update {
                        it.copy(statusBanner = "No speech detected in the recording. Try speaking closer to the mic.")
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Voice transcription timed out", e)
                _uiState.update {
                    it.copy(errorMessage = "Voice transcription timed out. Please try again.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice transcription failed", e)
                _uiState.update {
                    it.copy(errorMessage = e.localizedMessage ?: "Could not transcribe voice message.")
                }
            } finally {
                _uiState.update { it.copy(isTranscribingAudio = false) }
                transcriptionJob = null
            }
        }
    }

    fun cancelVoiceTranscription() {
        val job = transcriptionJob
        if (job != null && job.isActive) {
            job.cancel()
        }
        transcriptionJob = null
        _uiState.update { it.copy(isTranscribingAudio = false) }
    }

    /**
     * Validates prompt length and ensures the loaded messages match the selected thread
     * before launching a streaming turn. Returns true if the message was accepted for sending.
     */
    fun sendMessage(
        rawPrompt: String,
        attachment: ChatAttachment? = null,
        personaOverride: BotPersona? = null,
        threadTitlePrefix: String = "",
    ): Boolean {
        val trimmedPrompt = rawPrompt.trim()
        if (trimmedPrompt.isEmpty() && attachment == null) return false
        if (_uiState.value.isStreaming) return false

        val syncedMessages = currentSyncedMessages()
        if (syncedMessages == null) {
            _uiState.update {
                it.copy(statusBanner = "Loading selected conversation… please wait a moment.")
            }
            return false
        }

        val persona = personaOverride ?: _uiState.value.selectedPersona
        val effectivePrompt = trimmedPrompt.ifBlank {
            when (attachment) {
                is ChatAttachment.Pdf -> "Analyze and summarize ${attachment.displayName}."
                is ChatAttachment.TextDocument -> "Review and summarize ${attachment.displayName}."
                is ChatAttachment.ZipArchive -> "Inspect ${attachment.displayName} and summarize its contents."
                is ChatAttachment.GitHubContext -> "Review ${attachment.displayName} from ${attachment.repoFullName} and highlight key takeaways."
                is ChatAttachment.Image -> "Analyze this image and highlight key details."
                null -> "Hello!"
            }
        }

        providerProblem()?.let { problem ->
            _uiState.update { it.copy(errorMessage = problem, canRetryFailedTurn = false) }
            return false
        }

        if (effectivePrompt.length > MAX_USER_PROMPT_CHARS) {
            _uiState.update {
                it.copy(
                    errorMessage = "Message is too long (${effectivePrompt.length} / $MAX_USER_PROMPT_CHARS characters). Shorten it or attach it as a .txt or .md file.",
                    canRetryFailedTurn = false,
                )
            }
            return false
        }

        launchStreamingTurn(
            existingThreadId = syncedMessages.threadId,
            alreadySavedUserMessageId = null,
            priorMessages = syncedMessages.messages,
            effectivePrompt = effectivePrompt,
            attachment = attachment,
            persona = persona,
            threadTitlePrefix = threadTitlePrefix,
        )
        return true
    }

    /**
     * Clears ephemeral in-memory scratch state (attachments, failed turn cache, search query)
     * during a companion Office Episodic Flush so Office data never bleeds into steady-state chat.
     */
    fun flushOfficeScratchState() {
        stopStreaming()
        failedTurn = null
        attachmentCache.clear()
        startNewChat()
        updateSearchQuery("")
    }

    /**
     * Retries the failed turn against the already-saved user message ID (when saved)
     * using its retained attachment so prompts are never duplicated or mismatched.
     */
    fun retryLastFailedTurn() {
        val pending = failedTurn ?: return
        if (_uiState.value.isStreaming) return

        if (pending.threadId != activeThreadIdFlow.value) {
            failedTurn = null
            _uiState.update { it.copy(canRetryFailedTurn = false, errorMessage = null) }
            return
        }

        val resolvedAttachment = pending.attachment
            ?: pending.savedUserMessageId?.let { attachmentCache[it] }

        if (pending.hadAttachment && resolvedAttachment == null) {
            failedTurn = null
            val label = pending.attachmentLabel?.ifBlank { null } ?: "the original file"
            _uiState.update {
                it.copy(
                    canRetryFailedTurn = false,
                    errorMessage = "Please reattach \"$label\" to retry this attachment request.",
                )
            }
            return
        }

        launchStreamingTurn(
            existingThreadId = pending.threadId,
            alreadySavedUserMessageId = pending.savedUserMessageId,
            priorMessages = pending.priorMessages,
            effectivePrompt = pending.prompt,
            attachment = resolvedAttachment,
            persona = pending.persona,
        )
    }

    private fun launchStreamingTurn(
        existingThreadId: String?,
        alreadySavedUserMessageId: String?,
        priorMessages: List<ChatMessage>,
        effectivePrompt: String,
        attachment: ChatAttachment?,
        persona: BotPersona,
        threadTitlePrefix: String = "",
    ) {
        failedTurn = null
        _uiState.update {
            it.copy(
                turnId = it.turnId + 1, turnStatus = "running", replyId = null,
                selectedPersona = persona,
                isStreaming = true,
                streamingText = "",
                streamingPersona = persona,
                errorMessage = null,
                canRetryFailedTurn = false,
            )
        }

        streamingJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            var targetThreadId = existingThreadId
            var savedUserMessageId = alreadySavedUserMessageId
            var partialText = ""
            var savingReply = false

            fun recordFailedTurn(message: String) {
                if (streamingJob !== coroutineContext[Job]) return
                failedTurn = FailedTurnState(
                    threadId = targetThreadId,
                    savedUserMessageId = savedUserMessageId,
                    prompt = effectivePrompt,
                    attachment = attachment,
                    hadAttachment = attachment != null,
                    attachmentLabel = attachment?.badgeLabel,
                    persona = persona,
                    priorMessages = priorMessages,
                )
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        streamingText = "",
                        turnStatus = "failed",
                        errorMessage = message,
                        canRetryFailedTurn = true,
                    )
                }
            }

            try {
                if (savedUserMessageId == null) {
                    if (targetThreadId == null) {
                        val baseTitle = buildThreadTitle(
                            attachment?.displayName?.takeIf {
                                effectivePrompt.startsWith("Analyze") ||
                                    effectivePrompt.startsWith("Inspect") ||
                                    effectivePrompt.startsWith("Review")
                            } ?: effectivePrompt,
                        )
                        val resolvedTitle = if (threadTitlePrefix.isNotBlank()) {
                            "${threadTitlePrefix.trim()} ${baseTitle.removePrefix(threadTitlePrefix.trim()).trim()}".take(64)
                        } else {
                            baseTitle
                        }
                        val created = repository.createThreadWithUserMessage(
                            userId = currentUserId,
                            title = resolvedTitle,
                            persona = persona,
                            messageContent = effectivePrompt,
                            hasAttachment = attachment != null,
                            attachmentLabel = attachment?.badgeLabel,
                        )
                        val createdInfo = created.getOrElse { err ->
                            recordFailedTurn(err.localizedMessage ?: "Failed to create thread.")
                            return@launch
                        }
                        targetThreadId = createdInfo.threadId
                        savedUserMessageId = createdInfo.userMessageId
                        if (attachment != null) {
                            rememberAttachment(savedUserMessageId, attachment)
                        }
                        activeThreadIdFlow.value = targetThreadId
                        _uiState.update { it.copy(activeThreadId = targetThreadId) }
                    } else {
                        val appended = repository.appendMessage(
                            userId = currentUserId,
                            threadId = targetThreadId,
                            role = MessageRole.USER,
                            content = effectivePrompt,
                            persona = persona,
                            hasAttachment = attachment != null,
                            attachmentLabel = attachment?.badgeLabel,
                        )
                        val newUserMsgId = appended.getOrElse { err ->
                            recordFailedTurn(err.localizedMessage ?: "Failed to save message.")
                            return@launch
                        }
                        savedUserMessageId = newUserMsgId
                        if (attachment != null) {
                            rememberAttachment(savedUserMessageId, attachment)
                        }
                    }
                } else if (attachment != null) {
                    rememberAttachment(savedUserMessageId, attachment)
                }

                val safeThreadId = targetThreadId ?: run {
                    recordFailedTurn("Conversation thread was unavailable. Please retry.")
                    return@launch
                }

                val customInstructions = userProfile.value?.customInstructions.orEmpty()
                val activeSkills = currentActiveSkills()
                val memoryContext = recallNeuralMemoryIfEnabled(effectivePrompt)
                val replyResult = aiService.streamReply(
                    historyMessages = priorMessages,
                    userPrompt = effectivePrompt,
                    attachment = attachment,
                    persona = persona,
                    customInstructions = customInstructions,
                    providerConfig = providerConfig.value,
                    activeSkills = activeSkills,
                    memoryContext = memoryContext,
                    threadId = safeThreadId,
                    onStreamChunk = { accumulated ->
                        if (isActive) {
                            partialText = accumulated
                            _uiState.update { it.copy(streamingText = accumulated) }
                        }
                    },
                )
                ensureActive()
                val fullReply = replyResult.text
                recordTurnUsage(replyResult.usage)

                if (fullReply.isBlank()) {
                    recordFailedTurn("GrokBot returned an empty response. Please tap Retry.")
                    return@launch
                }

                savingReply = true
                val savedReply = repository.appendMessage(
                    userId = currentUserId,
                    threadId = safeThreadId,
                    role = MessageRole.ASSISTANT,
                    content = fullReply,
                    persona = persona,
                    hasAttachment = false,
                )
                if (savedReply.isFailure) {
                    recordFailedTurn(
                        savedReply.exceptionOrNull()?.localizedMessage
                            ?: "Reply generated, but saving to cloud failed. Tap Retry to try again.",
                    )
                    return@launch
                }

                encodeTurnToNeuralMemoryIfEnabled(
                    sessionId = safeThreadId,
                    persona = persona,
                    userPrompt = effectivePrompt,
                    assistantReply = fullReply,
                )

                failedTurn = null
                _uiState.update {
                    it.copy(
                        turnStatus = "completed", replyId = savedReply.getOrThrow(),
                        isStreaming = false,
                        streamingText = "",
                        canRetryFailedTurn = false,
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI streaming timed out after fallback attempt", e)
                recordFailedTurn("Response timed out. Please tap Retry to try again.")
            } catch (e: CancellationException) {
                if (e is StoppedByUser && !savingReply && partialText.isNotBlank() && targetThreadId != null) {
                    val threadIdToSave = targetThreadId
                    val savedPartial = "$partialText\n\n_(Generation stopped)_"
                    viewModelScope.launch {
                        val saveResult = repository.appendMessage(
                            userId = currentUserId,
                            threadId = threadIdToSave,
                            role = MessageRole.ASSISTANT,
                            content = savedPartial,
                            persona = persona,
                            hasAttachment = false,
                        )
                        if (saveResult.isFailure) {
                            Log.w(TAG, "Failed saving stopped partial reply", saveResult.exceptionOrNull())
                        }
                    }
                }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Streaming AI generation failed", e)
                recordFailedTurn(e.localizedMessage ?: "GrokBot ran into an error. Please retry.")
            } finally {
                finishTurn(coroutineContext[Job])
            }
        }
        streamingJob?.start()
    }

    private fun finishTurn(job: Job?) {
        if (streamingJob !== job) return
        streamingJob = null
        _uiState.update {
            if (it.turnStatus != "running") it
            else it.copy(turnStatus = "failed", isStreaming = false, streamingText = "")
        }
    }

    /**
     * Generates a replacement answer FIRST, preserving the original saved reply if generation
     * fails, cancels, times out, or returns empty. Commits deletion + replacement atomically
     * in a single Firestore batch.
     */
    fun regenerateLastReply() {
        providerProblem()?.let { problem ->
            _uiState.update { it.copy(errorMessage = problem) }
            return
        }
        val threadId = activeThreadIdFlow.value ?: return
        val synced = currentSyncedMessages() ?: return
        val messages = synced.messages
        if (messages.isEmpty() || _uiState.value.isStreaming) return

        val lastUserIndex = messages.indexOfLast { it.resolvedRole() == MessageRole.USER }
        if (lastUserIndex < 0) return

        val lastUserMessage = messages[lastUserIndex]
        val historyBeforeUser = messages.take(lastUserIndex)
        val assistantDocsToReplace = messages
            .subList(lastUserIndex + 1, messages.size)
            .filter { it.resolvedRole() == MessageRole.ASSISTANT }
            .flatMap { it.allDocumentIds() }

        val retainedAttachment = attachmentCache[lastUserMessage.id]
        if (lastUserMessage.hasAttachment && retainedAttachment == null) {
            val label = lastUserMessage.attachmentLabel.ifBlank { "the original file" }
            _uiState.update {
                it.copy(
                    errorMessage = "To regenerate this response, please reattach \"$label\" in the composer and send again.",
                    canRetryFailedTurn = false,
                )
            }
            return
        }

        val persona = _uiState.value.selectedPersona

        failedTurn = null
        _uiState.update {
            it.copy(
                turnId = it.turnId + 1, turnStatus = "running", replyId = null,
                isStreaming = true,
                streamingText = "",
                streamingPersona = persona,
                errorMessage = null,
                canRetryFailedTurn = false,
            )
        }

        streamingJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val customInstructions = userProfile.value?.customInstructions.orEmpty()
                val activeSkills = currentActiveSkills()
                val memoryContext = recallNeuralMemoryIfEnabled(lastUserMessage.content)
                val replyResult = aiService.streamReply(
                    historyMessages = historyBeforeUser,
                    userPrompt = lastUserMessage.content,
                    attachment = retainedAttachment,
                    persona = persona,
                    customInstructions = customInstructions,
                    providerConfig = providerConfig.value,
                    activeSkills = activeSkills,
                    memoryContext = memoryContext,
                    threadId = threadId,
                    onStreamChunk = { accumulated ->
                        if (isActive) _uiState.update { it.copy(streamingText = accumulated) }
                    },
                )
                ensureActive()
                val reply = replyResult.text
                recordTurnUsage(replyResult.usage)

                if (reply.isBlank()) {
                    _uiState.update {
                        it.copy(
                            isStreaming = false,
                            streamingText = "",
                            errorMessage = "Model returned an empty response on regenerate. Original answer kept.",
                        )
                    }
                    return@launch
                }

                val commitResult = repository.replaceAssistantMessages(
                    userId = currentUserId,
                    threadId = threadId,
                    messageIdsToDelete = assistantDocsToReplace,
                    newContent = reply,
                    persona = persona,
                )
                if (commitResult.isFailure) {
                    _uiState.update {
                        it.copy(
                            isStreaming = false,
                            streamingText = "",
                            errorMessage = commitResult.exceptionOrNull()?.localizedMessage
                                ?: "Failed to save regenerated reply. Original answer kept.",
                        )
                    }
                    return@launch
                }

                _uiState.update { it.copy(isStreaming = false, streamingText = "",
                    turnStatus = "completed", replyId = commitResult.getOrThrow().first()) }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Regenerate timed out", e)
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        streamingText = "",
                        errorMessage = "Regeneration timed out. Original answer kept.",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Regenerate failed", e)
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        streamingText = "",
                        errorMessage = e.localizedMessage
                            ?: "Failed to regenerate response. Original answer kept.",
                    )
                }
            } finally {
                finishTurn(coroutineContext[Job])
            }
        }
        streamingJob?.start()
    }

    fun togglePinThread(thread: ChatThread) {
        viewModelScope.launch {
            val result = repository.togglePinThread(currentUserId, thread.id, !thread.pinned)
            if (result.isFailure) {
                _uiState.update {
                    it.copy(errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Could not update pin.")
                }
            }
        }
    }

    fun renameThread(threadId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val result = repository.renameThread(currentUserId, threadId, clean)
            if (result.isFailure) {
                _uiState.update {
                    it.copy(errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Could not rename thread.")
                }
            }
        }
    }

    fun deleteThread(threadId: String) {
        viewModelScope.launch {
            if (activeThreadIdFlow.value == threadId) {
                startNewChat()
            }
            val result = repository.deleteThread(currentUserId, threadId)
            if (result.isFailure) {
                _uiState.update {
                    it.copy(errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Could not delete thread.")
                }
            }
        }
    }

    fun testOpenRouterKey(rawKey: String) {
        val candidate = rawKey.trim().ifBlank { AiProviderConfig.environmentOpenRouterKey() }
        if (candidate.isEmpty()) {
            _uiState.update {
                it.copy(providerKeyTestState = ProviderKeyTestState.Failed("Enter an OpenRouter API key to test."))
            }
            return
        }
        keyTestJob?.cancel()
        _uiState.update { it.copy(providerKeyTestState = ProviderKeyTestState.Testing) }
        keyTestJob = viewModelScope.launch {
            val result = aiService.verifyOpenRouterKey(candidate)
            _uiState.update {
                it.copy(
                    providerKeyTestState = result.fold(
                        onSuccess = { msg -> ProviderKeyTestState.Verified(msg) },
                        onFailure = { err ->
                            ProviderKeyTestState.Failed(
                                err.localizedMessage ?: "OpenRouter key verification failed.",
                            )
                        },
                    ),
                )
            }
        }
    }

    fun testOmniRouterKey(rawBaseUrl: String, rawKey: String) {
        val candidate = rawKey.trim().ifBlank { AiProviderConfig.environmentOmniRouterKey() }
        if (candidate.isEmpty()) {
            _uiState.update {
                it.copy(providerKeyTestState = ProviderKeyTestState.Failed("Enter an OmniRouter API key to test."))
            }
            return
        }
        val normalizedUrl = normalizeOmniRouterBaseUrl(rawBaseUrl.ifBlank { DEFAULT_OMNIROUTER_BASE_URL })
        if (normalizedUrl == null) {
            _uiState.update {
                it.copy(
                    providerKeyTestState = ProviderKeyTestState.Failed(
                        "Enter a valid public HTTPS Base URL (e.g., https://omnirouter.app/api/v1).",
                    ),
                )
            }
            return
        }
        keyTestJob?.cancel()
        _uiState.update { it.copy(providerKeyTestState = ProviderKeyTestState.Testing) }
        keyTestJob = viewModelScope.launch {
            val result = aiService.verifyOmniRouterKey(baseUrl = normalizedUrl, apiKey = candidate)
            _uiState.update {
                it.copy(
                    providerKeyTestState = result.fold(
                        onSuccess = { msg -> ProviderKeyTestState.Verified(msg) },
                        onFailure = { err ->
                            ProviderKeyTestState.Failed(
                                err.localizedMessage ?: "OmniRouter key verification failed.",
                            )
                        },
                    ),
                )
            }
        }
    }

    fun resetProviderKeyTestState() {
        keyTestJob?.cancel()
        keyTestJob = null
        _uiState.update { it.copy(providerKeyTestState = ProviderKeyTestState.Idle) }
    }

    fun refreshOpenRouterFreeModels() {
        if (_uiState.value.isLoadingFreeModels) return
        freeModelsJob?.cancel()
        _uiState.update { it.copy(isLoadingFreeModels = true, freeModelsStatus = null) }
        freeModelsJob = viewModelScope.launch {
            val result = aiService.fetchLiveOpenRouterFreeModels()
            _uiState.update { state ->
                result.fold(
                    onSuccess = { models ->
                        state.copy(
                            liveOpenRouterFreeModels = models,
                            isLoadingFreeModels = false,
                            freeModelsStatus = "Loaded ${models.size} live free models from OpenRouter.",
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            isLoadingFreeModels = false,
                            freeModelsStatus = err.localizedMessage ?: "Could not refresh live free models.",
                        )
                    },
                )
            }
        }
    }

    fun testNeuralMemoryConnection(
        rawBaseUrl: String,
        rawBrainId: String,
        rawApiKey: String,
    ) {
        val normalizedUrl = normalizeNeuralMemoryBaseUrl(rawBaseUrl)
        if (normalizedUrl == null) {
            _uiState.update {
                it.copy(
                    neuralMemoryHealthState = ProviderKeyTestState.Failed(
                        "Enter a valid public HTTPS NeuralMemory URL (e.g., https://nmem.example.com:8000).",
                    ),
                )
            }
            return
        }
        val cleanBrain = rawBrainId.trim().ifBlank { DEFAULT_NEURAL_MEMORY_BRAIN_ID }
        if (!isValidNeuralBrainId(cleanBrain)) {
            _uiState.update {
                it.copy(
                    neuralMemoryHealthState = ProviderKeyTestState.Failed(
                        "Brain ID can only contain letters, digits, '.', '_', or '-'.",
                    ),
                )
            }
            return
        }
        val effectiveKey = rawApiKey.trim().ifBlank { NeuralMemoryConfig.environmentApiKey() }
        neuralHealthJob?.cancel()
        _uiState.update { it.copy(neuralMemoryHealthState = ProviderKeyTestState.Testing) }
        neuralHealthJob = viewModelScope.launch {
            val result = neuralMemoryClient.checkHealthAndStats(
                baseUrl = normalizedUrl,
                brainId = cleanBrain,
                apiKey = effectiveKey,
            )
            _uiState.update { state ->
                result.fold(
                    onSuccess = { health ->
                        state.copy(
                            neuralMemoryHealthState = ProviderKeyTestState.Verified(health.summary),
                            neuralBrainStats = health.brainStats ?: state.neuralBrainStats,
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            neuralMemoryHealthState = ProviderKeyTestState.Failed(
                                err.localizedMessage ?: "Could not reach NeuralMemory server.",
                            ),
                        )
                    },
                )
            }
        }
    }

    fun resetNeuralMemoryHealthState() {
        neuralHealthJob?.cancel()
        neuralHealthJob = null
        _uiState.update { it.copy(neuralMemoryHealthState = ProviderKeyTestState.Idle) }
    }

    fun refreshNeuralBrainStats() {
        val cfg = neuralMemoryConfig.value
        if (!cfg.isConfiguredAndEnabled) return
        neuralStatsJob?.cancel()
        _uiState.update { it.copy(isLoadingBrainStats = true) }
        neuralStatsJob = viewModelScope.launch {
            val result = neuralMemoryClient.fetchBrainStats(cfg)
            _uiState.update { state ->
                result.fold(
                    onSuccess = { stats ->
                        state.copy(
                            neuralBrainStats = stats,
                            isLoadingBrainStats = false,
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            isLoadingBrainStats = false,
                            neuralMemoryStatus = err.localizedMessage ?: "Could not load brain stats.",
                        )
                    },
                )
            }
        }
    }

    fun queryNeuralMemory(query: String, depth: NeuralMemoryDepth) {
        val cfg = neuralMemoryConfig.value
        if (!cfg.isConfiguredAndEnabled) {
            _uiState.update {
                it.copy(neuralMemoryStatus = "Enable and configure NeuralMemory in Settings first.")
            }
            return
        }
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return

        neuralQueryJob?.cancel()
        _uiState.update { it.copy(isQueryingMemory = true, neuralMemoryStatus = null) }
        neuralQueryJob = viewModelScope.launch {
            val result = neuralMemoryClient.query(cfg, cleanQuery, depthOverride = depth)
            _uiState.update { state ->
                result.fold(
                    onSuccess = { recalled ->
                        val summary = if (recalled.isEmpty) {
                            "No associative memories activated for \"$cleanQuery\"."
                        } else {
                            "Activated ${recalled.neuronsActivated} neuron(s) across ${recalled.fibersMatched.size} fiber(s)."
                        }
                        state.copy(
                            isQueryingMemory = false,
                            neuralQueryResult = recalled,
                            neuralMemoryStatus = summary,
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            isQueryingMemory = false,
                            neuralMemoryStatus = err.localizedMessage ?: "NeuralMemory query failed.",
                        )
                    },
                )
            }
        }
    }

    fun encodeNeuralMemory(
        content: String,
        memoryType: NeuralMemoryType,
        rawTags: String,
    ) {
        val cfg = neuralMemoryConfig.value
        if (!cfg.isConfiguredAndEnabled) {
            _uiState.update {
                it.copy(neuralMemoryStatus = "Enable and configure NeuralMemory in Settings first.")
            }
            return
        }
        val cleanContent = content.trim()
        if (cleanContent.isEmpty()) return

        val tags = rawTags
            .split(",", " ")
            .map { it.trim().removePrefix("#") }
            .filter { it.isNotEmpty() }
            .distinct()

        _uiState.update { it.copy(isEncodingMemory = true, neuralMemoryStatus = null) }
        viewModelScope.launch {
            val result = neuralMemoryClient.encode(
                config = cfg,
                content = cleanContent,
                memoryType = memoryType,
                tags = tags,
                sessionId = activeThreadIdFlow.value,
            )
            _uiState.update { state ->
                result.fold(
                    onSuccess = { encoded ->
                        state.copy(
                            isEncodingMemory = false,
                            neuralMemoryStatus = encoded.message,
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            isEncodingMemory = false,
                            neuralMemoryStatus = err.localizedMessage ?: "Failed to encode memory.",
                        )
                    },
                )
            }
            if (result.isSuccess) {
                refreshNeuralBrainStats()
            }
        }
    }

    fun clearNeuralMemoryStatus() {
        _uiState.update { it.copy(neuralMemoryStatus = null) }
    }

    private suspend fun recallNeuralMemoryIfEnabled(query: String): String {
        val cfg = neuralMemoryConfig.value
        if (!cfg.isConfiguredAndEnabled || !cfg.autoRecall) return ""

        _uiState.update { it.copy(isRecallingMemory = true) }
        return try {
            val result = withTimeoutOrNull(NEURAL_MEMORY_RECALL_TIMEOUT_MS) {
                neuralMemoryClient.query(cfg, query)
            }
            val recalled = result?.getOrNull()
            if (recalled != null && !recalled.isEmpty) {
                _uiState.update { it.copy(lastNeuralRecall = recalled) }
                neuralMemoryClient.formatRecallContextBlock(recalled)
            } else {
                if (result?.isFailure == true) {
                    Log.w(TAG, "NeuralMemory recall skipped: ${result.exceptionOrNull()?.message}")
                }
                ""
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "NeuralMemory recall error", e)
            ""
        } finally {
            _uiState.update { it.copy(isRecallingMemory = false) }
        }
    }

    private fun encodeTurnToNeuralMemoryIfEnabled(
        sessionId: String,
        persona: BotPersona,
        userPrompt: String,
        assistantReply: String,
    ) {
        val cfg = neuralMemoryConfig.value
        if (!cfg.isConfiguredAndEnabled || !cfg.autoEncode) return
        viewModelScope.launch {
            val conciseTurn = buildString {
                append("User asked: ").append(userPrompt.trim().take(1200))
                append("\nAssistant answered: ").append(assistantReply.trim().take(2400))
            }
            val result = neuralMemoryClient.encode(
                config = cfg,
                content = conciseTurn,
                memoryType = NeuralMemoryType.CONTEXT,
                tags = listOf("grokbot", persona.name.lowercase()),
                sessionId = sessionId,
            )
            if (result.isFailure) {
                Log.w(TAG, "NeuralMemory auto-encode skipped: ${result.exceptionOrNull()?.message}")
            }
        }
    }

    fun savePreferences(
        defaultPersona: BotPersona,
        customInstructions: String,
        provider: AiProvider,
        openRouterApiKey: String,
        openRouterModelId: String,
        omniRouterApiKey: String,
        omniRouterBaseUrl: String,
        omniRouterModelId: String,
        neuralMemoryConfig: NeuralMemoryConfig,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingSettings = true) }

            val localSave = runCatching {
                providerPreferences.saveConfig(
                    provider = provider,
                    openRouterApiKey = openRouterApiKey,
                    openRouterModelId = openRouterModelId,
                    omniRouterApiKey = omniRouterApiKey,
                    omniRouterBaseUrl = omniRouterBaseUrl,
                    omniRouterModelId = omniRouterModelId,
                )
                neuralMemoryPreferences.saveConfig(neuralMemoryConfig)
            }
            if (localSave.isFailure) {
                _uiState.update {
                    it.copy(
                        isSavingSettings = false,
                        errorMessage = localSave.exceptionOrNull()?.localizedMessage
                            ?: "Could not save local provider settings.",
                    )
                }
                return@launch
            }

            val ensure = repository.ensureUserProfile(currentUserId, userDisplayName)
            if (ensure.isFailure) {
                _uiState.update {
                    it.copy(
                        isSavingSettings = false,
                        errorMessage = ensure.exceptionOrNull()?.localizedMessage ?: "Failed to save settings.",
                    )
                }
                return@launch
            }
            val result = repository.updateUserPreferences(
                userId = currentUserId,
                defaultPersona = defaultPersona,
                customInstructions = customInstructions,
            )
            _uiState.update {
                if (result.isSuccess) {
                    val providerNote = when (provider) {
                        AiProvider.OPENROUTER ->
                            "Using OpenRouter (${openRouterModelId.trim().ifBlank { DEFAULT_OPENROUTER_MODEL }})."
                        AiProvider.OMNIROUTER ->
                            "Using OmniRouter (${omniRouterModelId.trim().ifBlank { DEFAULT_OMNIROUTER_MODEL }})."
                        AiProvider.GEMINI ->
                            if (local) "Saved locally. Choose a router for AI replies." else "Preferences synced to cloud."
                    }
                    val memorySuffix = if (neuralMemoryConfig.isConfiguredAndEnabled) {
                        " NeuralMemory (${neuralMemoryConfig.resolvedBrainId()}) active."
                    } else {
                        ""
                    }
                    it.copy(
                        isSavingSettings = false,
                        selectedPersona = if (activeThreadIdFlow.value == null) defaultPersona else it.selectedPersona,
                        statusBanner = "$providerNote$memorySuffix",
                    )
                } else {
                    it.copy(
                        isSavingSettings = false,
                        errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Failed to save settings.",
                    )
                }
            }
        }
    }

    private fun currentSyncedMessages(): ThreadMessages? {
        val loaded = (messagesState.value as? FeedState.Success)?.data ?: return null
        return loaded.takeIf { it.threadId == activeThreadIdFlow.value }
    }

    private fun rememberAttachment(messageId: String, attachment: ChatAttachment) {
        if (messageId.isBlank()) return
        attachmentCache.remove(messageId)
        attachmentCache[messageId] = attachment
        while (attachmentCache.size > MAX_CACHED_ATTACHMENTS) {
            val eldestKey = attachmentCache.entries.firstOrNull()?.key ?: break
            attachmentCache.remove(eldestKey)
        }
    }

    private fun buildThreadTitle(prompt: String): String {
        val singleLine = prompt.replace(Regex("\\s+"), " ").trim()
        return if (singleLine.length <= 44) singleLine else "${singleLine.take(41).trimEnd()}..."
    }

    fun toggleSkill(skillId: String) {
        val current = agentSkillState.value.activeSkillIds
        val updated = if (skillId in current) {
            current - skillId
        } else {
            if (current.size >= MAX_ACTIVE_SKILLS) {
                _uiState.update {
                    it.copy(
                        skillStatusMessage = "Up to $MAX_ACTIVE_SKILLS skills can be active at once. Disable one to add another.",
                    )
                }
                return
            }
            current + skillId
        }
        _uiState.update { it.copy(skillStatusMessage = null) }
        viewModelScope.launch {
            agentSkillPreferences.setActiveSkillIds(updated)
        }
    }

    fun activateSkill(skillId: String) {
        val current = agentSkillState.value.activeSkillIds
        if (skillId in current) return
        val updated = if (current.size >= MAX_ACTIVE_SKILLS) {
            (current.drop(1) + skillId).toSet()
        } else {
            current + skillId
        }
        viewModelScope.launch {
            agentSkillPreferences.setActiveSkillIds(updated)
        }
    }

    fun clearActiveSkills() {
        _uiState.update { it.copy(skillStatusMessage = null) }
        viewModelScope.launch {
            agentSkillPreferences.setActiveSkillIds(emptySet())
        }
    }

    fun createCustomSkill(
        name: String,
        category: SkillCategory,
        summary: String,
        instructions: String,
    ) {
        val cleanName = name.trim()
        val cleanInstructions = instructions.trim()
        if (cleanName.isEmpty() || cleanInstructions.isEmpty()) {
            _uiState.update { it.copy(skillStatusMessage = "Enter a skill name and instructions.") }
            return
        }
        val safety = validateSafeSkillMarkdown(cleanInstructions)
        if (!safety.safe) {
            _uiState.update {
                it.copy(skillStatusMessage = "Blocked unsafe skill: ${safety.reasons.first()}")
            }
            return
        }
        val cleanSummary = summary.trim().ifBlank { cleanInstructions.lineSequence().firstOrNull().orEmpty().take(120) }
        val skillId = "custom_${System.currentTimeMillis()}"
        val inferredLane = when (category) {
            SkillCategory.MAMA_OFFICE -> SkillLane.MAMA
            SkillCategory.SEVEN_OFFICE -> SkillLane.SEVEN
            else -> SkillLane.SHARED
        }
        val newSkill = AgentSkill(
            id = skillId,
            name = cleanName.take(64),
            category = category,
            summary = cleanSummary.take(180),
            sourceRepo = "Custom",
            instructions = cleanInstructions,
            isCustom = true,
            policy = SkillPolicy(
                lane = inferredLane,
                workspace = when (inferredLane) {
                    SkillLane.MAMA -> "mama-office"
                    SkillLane.SEVEN -> "seven-office"
                    SkillLane.SHARED -> ""
                },
                draftOnly = inferredLane != SkillLane.SHARED,
            ),
        )
        viewModelScope.launch {
            agentSkillPreferences.saveCustomSkill(newSkill)
            activateSkill(skillId)
            _uiState.update { it.copy(skillStatusMessage = "Saved & activated \"${newSkill.name}\".") }
        }
    }

    fun importSkillFromGitHub(rawRepoOrUrl: String, category: SkillCategory) {
        val trimmed = rawRepoOrUrl.trim()
        if (trimmed.isEmpty() || _uiState.value.isImportingSkill) return
        skillImportJob?.cancel()
        _uiState.update { it.copy(isImportingSkill = true, skillStatusMessage = null) }
        skillImportJob = viewModelScope.launch {
            val result = gitHubClient.fetchSkillMarkdown(trimmed)
            result.fold(
                onSuccess = { (sourceLabel, markdown) ->
                    val safety = validateSafeSkillMarkdown(markdown)
                    if (!safety.safe) {
                        _uiState.update {
                            it.copy(
                                isImportingSkill = false,
                                skillStatusMessage = "Rejected unsafe SKILL.md from $sourceLabel: ${safety.reasons.first()}",
                            )
                        }
                        return@fold
                    }
                    val fallbackName = sourceLabel.substringBefore('/').let {
                        sourceLabel.substringAfterLast('/').removeSuffix(".md").ifBlank { sourceLabel }
                    }
                    val parsed = parseSkillMarkdown(markdown, fallbackName = fallbackName)
                    val skillId = "gh_${sourceLabel.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(48)}"
                    val imported = AgentSkill(
                        id = skillId,
                        name = parsed.name,
                        category = category,
                        summary = parsed.description,
                        sourceRepo = sourceLabel,
                        instructions = parsed.instructions,
                        isCustom = true,
                        policy = parsed.policy,
                    )
                    agentSkillPreferences.saveCustomSkill(imported)
                    // Saved inactive by default so Darren can inspect the full text before enabling.
                    _uiState.update {
                        it.copy(
                            isImportingSkill = false,
                            skillStatusMessage = "Verified & saved \"${imported.name}\" (inactive — expand to review before enabling).",
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isImportingSkill = false,
                            skillStatusMessage = err.localizedMessage ?: "Could not import SKILL.md from GitHub.",
                        )
                    }
                },
            )
        }
    }

    fun deleteCustomSkill(skillId: String) {
        viewModelScope.launch {
            agentSkillPreferences.deleteCustomSkill(skillId)
            _uiState.update { it.copy(skillStatusMessage = "Removed custom skill.") }
        }
    }

    fun clearSkillStatusMessage() {
        _uiState.update { it.copy(skillStatusMessage = null) }
    }

    fun prepareChatExport(
        scope: ChatExportScope,
        format: ChatExportFormat,
        targetThread: ChatThread? = null,
    ) {
        exportJob?.cancel()
        _uiState.update {
            it.copy(
                isPreparingExport = true,
                exportError = null,
            )
        }
        exportJob = viewModelScope.launch {
            try {
                val allThreads = (threadsState.value as? FeedState.Success)?.data.orEmpty()
                val exportableThreads: List<ExportableThread> = when (scope) {
                    ChatExportScope.SINGLE_THREAD -> {
                        val resolvedThread = targetThread
                            ?: activeThreadIdFlow.value?.let { id ->
                                allThreads.firstOrNull { it.id == id }
                            }
                        if (resolvedThread == null) {
                            _uiState.update {
                                it.copy(
                                    isPreparingExport = false,
                                    preparedExport = null,
                                    exportError = "Open a saved conversation first, or switch to All Conversations.",
                                )
                            }
                            return@launch
                        }
                        val loadedMessages = resolveMessagesForThread(resolvedThread.id)
                            .getOrElse { err ->
                                _uiState.update {
                                    it.copy(
                                        isPreparingExport = false,
                                        exportError = err.localizedMessage ?: "Could not load conversation messages.",
                                    )
                                }
                                return@launch
                            }
                        listOf(ExportableThread(thread = resolvedThread, messages = loadedMessages))
                    }

                    ChatExportScope.ALL_THREADS -> {
                        if (allThreads.isEmpty()) {
                            _uiState.update {
                                it.copy(
                                    isPreparingExport = false,
                                    preparedExport = null,
                                    exportError = "No saved conversations to export yet.",
                                )
                            }
                            return@launch
                        }
                        val collected = ArrayList<ExportableThread>(allThreads.size)
                        for (thread in allThreads) {
                            val messages = resolveMessagesForThread(thread.id).getOrElse { err ->
                                _uiState.update {
                                    it.copy(
                                        isPreparingExport = false,
                                        exportError = err.localizedMessage
                                            ?: "Could not load messages for \"${thread.title}\".",
                                    )
                                }
                                return@launch
                            }
                            collected.add(ExportableThread(thread = thread, messages = messages))
                        }
                        collected
                    }
                }

                val bundle = ChatHistoryExporter.prepareExport(
                    threads = exportableThreads,
                    scope = scope,
                    format = format,
                )
                _uiState.update {
                    it.copy(
                        isPreparingExport = false,
                        preparedExport = bundle,
                        exportError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed preparing chat history export", e)
                _uiState.update {
                    it.copy(
                        isPreparingExport = false,
                        exportError = e.localizedMessage ?: "Failed to prepare export.",
                    )
                }
            }
        }
    }

    fun clearExportState() {
        exportJob?.cancel()
        exportJob = null
        _uiState.update {
            it.copy(
                isPreparingExport = false,
                preparedExport = null,
                exportError = null,
            )
        }
    }

    fun resetSessionUsageCounter() {
        _uiState.update { it.copy(sessionUsageRecords = emptyList()) }
    }

    fun saveAvatarConfig(config: ChatAvatarConfig) {
        viewModelScope.launch {
            avatarPreferences.saveConfig(config)
            _uiState.update {
                it.copy(statusBanner = "Updated chat avatar (${config.resolvedDisplayName()}).")
            }
        }
    }

    private fun recordTurnUsage(record: TurnUsageRecord) {
        _uiState.update { state ->
            state.copy(sessionUsageRecords = (state.sessionUsageRecords + record).takeLast(80))
        }
    }

    private suspend fun resolveMessagesForThread(threadId: String): Result<List<ChatMessage>> {
        val synced = currentSyncedMessages()
        if (synced != null && synced.threadId == threadId) {
            return Result.success(synced.messages)
        }
        return repository.fetchMessagesOnce(currentUserId, threadId)
    }

    private fun currentActiveSkills(): List<AgentSkill> {
        val state = agentSkillState.value
        if (state.activeSkillIds.isEmpty()) return emptyList()
        val combined = BuiltInAgentSkills + state.customSkills
        return combined.filter { it.id in state.activeSkillIds }.take(MAX_ACTIVE_SKILLS)
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
}
