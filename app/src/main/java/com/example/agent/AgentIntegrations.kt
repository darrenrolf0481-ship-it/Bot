package com.example.agent

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.example.core.*
import com.example.data.*
import com.example.model.*
import com.example.ui.chat.ChatViewModel
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal fun JSONObject.attachment(): ChatAttachment? {
    if (!has("kind")) {
        if (has("text") || has("data") || has("name")) invalid("Specify attachment kind.")
        return null
    }
    val kind = enumValueOf<AttachmentKind>(getString("kind"))
    val name = optString("name", kind.name.lowercase())
    val textKind = kind in listOf(AttachmentKind.TEXT, AttachmentKind.MARKDOWN, AttachmentKind.GITHUB)
    if (has("text") != textKind || has("data") == textKind) invalid("Provide only text for documents or base64 data for binary files.")
    if (textKind) {
        val text = getString("text")
        if (kind == AttachmentKind.GITHUB) return ChatAttachment.GitHubContext(Uri.EMPTY, name, name, "context", text)
        return ChatAttachment.TextDocument(Uri.EMPTY, name, kind, text, text.toByteArray().size.toLong(), false)
    }
    val bytes = decodeData()
    val size = bytes.size.toLong()
    return when (kind) {
        AttachmentKind.PDF -> ChatAttachment.Pdf(Uri.EMPTY, name, bytes, size)
        AttachmentKind.ZIP -> {
            val result = AttachmentProcessor.extractZipPreview(bytes.inputStream(), name, size)
            if (result.errorMessage != null) invalid("Could not open ZIP archive.")
            ChatAttachment.ZipArchive(Uri.EMPTY, name, result.payload, result.totalFiles, result.readableFiles,
                size, result.isPartial, result.scanTruncated)
        }
        AttachmentKind.IMAGE -> {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            val dimension = maxOf(options.outWidth, options.outHeight)
            if (dimension !in 1..65536) invalid("Invalid image dimensions.")
            while (dimension / options.inSampleSize.coerceAtLeast(1) > 1024) {
                options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            }
            options.inJustDecodeBounds = false
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: invalid("Invalid image.")
            ChatAttachment.Image(Uri.EMPTY, name, bitmap)
        }
        else -> invalid("Unsupported binary attachment.")
    }
}

private fun JSONObject.decodeData(): ByteArray = try {
    Base64.decode(getString("data"), Base64.DEFAULT).also { if (it.isEmpty()) invalid("Empty attachment.") }
} catch (_: IllegalArgumentException) {
    invalid("Invalid base64 data.")
}

internal fun AgentTools.registerIntegrations(
    vm: ChatViewModel,
    laneProvider: () -> OfficeLane = { OfficeLane.ADMIN },
) {
    tool("transcribe", "Transcribe supplied base64 audio using Gemini.",
        string("data", max = LocalAgentServer.MAX_REQUEST_BYTES), string("mimeType", max = 80)) {
        if (vm.local) invalid("Transcription requires Firebase.")
        if (!getString("mimeType").startsWith("audio/")) invalid("Expected audio MIME type.")
        json("text" to vm.aiService.transcribeAudio(decodeData(), getString("mimeType")))
    }
    tool("test_provider", "Test the active router's configured credentials.") {
        val config = vm.providerPreferences.configFlow.first()
        when (config.provider) {
            AiProvider.OPENROUTER -> vm.aiService.verifyOpenRouterKey(config.resolveEffectiveOpenRouterKey())
            AiProvider.OMNIROUTER -> vm.aiService.verifyOmniRouterKey(config.omniRouterBaseUrl, config.resolveEffectiveOmniRouterKey())
            else -> invalid("Select a router first.")
        }.getOrThrow()
        json("verified" to true)
    }
    tool("models", "Fetch live free OpenRouter models.") {
        json("models" to JSONArray(vm.aiService.fetchLiveOpenRouterFreeModels().getOrThrow().map {
            json("id" to it.id, "label" to it.label)
        }))
    }
    suspend fun memory(): NeuralMemoryConfig = vm.neuralMemoryPreferences.configFlow.first().also {
        if (!it.isConfiguredAndEnabled) throw AgentError("configuration", "Enable NeuralMemory in settings.")
    }
    tool("memory_health", "Check the configured NeuralMemory service and brain stats.") {
        val cfg = memory()
        val result = vm.neuralMemoryClient.checkHealthAndStats(cfg.baseUrl, cfg.brainId, cfg.resolveEffectiveApiKey()).getOrThrow()
        val stats = result.brainStats
        json("status" to result.status, "version" to result.version, "neurons" to stats?.neuronCount,
            "synapses" to stats?.synapseCount, "fibers" to stats?.fiberCount)
    }
    tool("recall", "Query NeuralMemory.", string("query"), choice<NeuralMemoryDepth>("depth", false)) {
        val cfg = memory()
        val result = vm.neuralMemoryClient.query(cfg, getString("query"), choice("depth", cfg.recallDepth)).getOrThrow()
        json("answer" to result.answer, "context" to result.context, "confidence" to result.confidence,
            "neurons" to result.neuronsActivated, "fibers" to JSONArray(result.fibersMatched))
    }
    tool("remember", "Encode a memory in the active session.", string("content", max = 16_000),
        choice<NeuralMemoryType>("type", false), strings("tags", false)) {
        val result = vm.neuralMemoryClient.encode(memory(), getString("content"), choice("type", NeuralMemoryType.FACT),
            strings("tags"), vm.uiState.value.activeThreadId).getOrThrow()
        json("id" to result.fiberId, "message" to result.message)
    }

    val prefs = vm.agentSkillPreferences
    tool("skills", "List built-in and custom skills with active IDs.") {
        val lane = laneProvider()
        val state = prefs.stateFlow.first()
        val visibleSkills = (BuiltInAgentSkills + state.customSkills).filter {
            OfficeLanePolicy.isSkillAllowedForLane(lane, it)
        }
        val visibleIds = visibleSkills.map { it.id }.toSet()
        json("active" to JSONArray(state.activeSkillIds.filter { it in visibleIds }),
            "skills" to JSONArray(visibleSkills.map {
                json("id" to it.id, "name" to it.name, "summary" to it.summary, "category" to it.category.name,
                    "source" to it.sourceRepo, "instructions" to it.instructions, "custom" to it.isCustom,
                    "policy" to json(
                        "lane" to it.policy.lane.wireName,
                        "workspace" to it.policy.workspace,
                        "draftOnly" to it.policy.draftOnly,
                        "maxTurns" to it.policy.maxTurns,
                        "allowedTools" to JSONArray(it.policy.allowedTools.sorted()),
                    ))
            }))
    }
    tool("activate_skills", "Replace active skills (up to four). Pass [] to clear.", strings("ids")) {
        val ids = strings("ids").toSet()
        val available = BuiltInAgentSkills + prefs.stateFlow.first().customSkills
        if (ids.size > MAX_ACTIVE_SKILLS || ids.any { id -> available.none { it.id == id } }) invalid("Invalid skill selection.")
        prefs.setActiveSkillIds(ids)
        JSONObject()
    }
    tool("save_skill", "Create or update a custom skill, or import using a GitHub SKILL.md source. Activate separately.",
        string("id", false), string("name", false, 64), string("instructions", false, MAX_SKILL_INSTRUCTIONS_CHARS),
        string("summary", false, 180), choice<SkillCategory>("category", false), string("source", false, 500)) {
        val custom = prefs.stateFlow.first().customSkills
        if (has("id") && custom.none { it.id == getString("id") }) invalid("Unknown custom skill.")
        if (!has("id") && custom.size >= MAX_CUSTOM_SKILLS) invalid("Delete a custom skill first.")
        val imported = if (has("source")) vm.gitHubClient.fetchSkillMarkdown(getString("source")).getOrThrow() else null
        if (imported != null) {
            val safety = validateSafeSkillMarkdown(imported.second)
            if (!safety.safe) invalid("Rejected unsafe SKILL.md: ${safety.reasons.first()}")
        }
        val parsed = imported?.let { parseSkillMarkdown(it.second, it.first) }
        val name = optString("name", parsed?.name.orEmpty()).trim()
        val instructions = optString("instructions", parsed?.instructions.orEmpty()).trim()
        if (name.isBlank() || instructions.isBlank()) invalid("Supply name and instructions or a GitHub source.")
        val instrSafety = validateSafeSkillMarkdown(instructions)
        if (!instrSafety.safe) invalid("Rejected unsafe skill instructions: ${instrSafety.reasons.first()}")
        val id = optString("id", "custom_" + UUID.randomUUID())
        prefs.saveCustomSkill(AgentSkill(id, name, choice("category", SkillCategory.CUSTOM),
            optString("summary", parsed?.description ?: instructions.take(120)), imported?.first ?: "Custom",
            instructions, isCustom = true, policy = parsed?.policy ?: SkillPolicy()))
        json("id" to id)
    }
    tool("delete_skill", "Remove a custom skill and deactivate it.", string("id")) {
        val id = getString("id")
        if (prefs.stateFlow.first().customSkills.none { it.id == id }) invalid("Unknown custom skill.")
        prefs.deleteCustomSkill(id)
        JSONObject()
    }
    registerGitHub(vm.gitHubClient)
}

private enum class GitHubOperation { VIEWER, REPOS, SEARCH, DIRECTORY, FILE, OVERVIEW, ISSUES, ISSUE, COMMITS }

private fun AgentTools.registerGitHub(client: GitHubClient) {
    tool("github", "Browse GitHub. Provide repo as owner/name for directory, file, overview, issues or commits. Use returned text with send kind=GITHUB.",
        choice<GitHubOperation>("operation"), string("repo", false), string("path", false),
        string("query", false), count("number", 1)) {
        val op = enumValueOf<GitHubOperation>(getString("operation"))
        if (op == GitHubOperation.VIEWER) {
            val viewer = client.fetchViewer().getOrThrow()
            return@tool json("login" to viewer.login, "name" to viewer.name)
        }
        if (op == GitHubOperation.SEARCH || op == GitHubOperation.REPOS) {
            val repos = if (op == GitHubOperation.SEARCH) {
                if (!has("query")) invalid("Provide query.")
                client.searchRepositories(getString("query"))
            } else client.fetchAuthenticatedRepos()
            return@tool json("repos" to JSONArray(repos.getOrThrow().map {
                json("name" to it.fullName, "description" to it.description, "private" to it.isPrivate)
            }))
        }
        val ref = parseGitHubRepoRef(optString("repo")) ?: invalid("Provide owner/name.")
        if (op == GitHubOperation.DIRECTORY) {
            return@tool json("entries" to JSONArray(client.fetchDirectoryContents(ref, optString("path")).getOrThrow().map {
                json("path" to it.path, "directory" to it.isDirectory, "bytes" to it.sizeBytes)
            }))
        }
        val repo = client.fetchRepository(ref).getOrThrow()
        val context = when (op) {
            GitHubOperation.FILE -> client.fetchFileAttachment(repo, optString("path")).getOrThrow()
            GitHubOperation.OVERVIEW -> client.fetchRepoOverviewAttachment(repo, client.fetchDirectoryContents(ref).getOrThrow()).getOrThrow()
            GitHubOperation.COMMITS -> client.buildCommitsAttachment(repo, client.fetchRecentCommits(ref).getOrThrow())
            GitHubOperation.ISSUES, GitHubOperation.ISSUE -> {
                val issues = client.fetchOpenIssues(ref).getOrThrow()
                if (op == GitHubOperation.ISSUES) return@tool json("issues" to JSONArray(issues.map {
                    json("number" to it.number, "title" to it.title, "author" to it.authorLogin)
                }))
                val issue = issues.firstOrNull { it.number == optInt("number") } ?: invalid("Unknown open issue number.")
                client.fetchIssueAttachment(repo, issue).getOrThrow()
            }
        }
        json("name" to context.displayName, "text" to context.contentPayload, "truncated" to context.truncated)
    }
}
