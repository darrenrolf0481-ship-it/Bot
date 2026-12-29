package com.example.agent

import com.example.model.AgentSkill
import com.example.model.DEFAULT_OFFICE_MAX_TURNS
import com.example.model.SkillLane
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant

/**
 * Isolated GrokBot Office execution lanes.
 * - ADMIN: Darren's full local control channel.
 * - MAMA: On-demand Mama Office lane (`[mama-office]`, draft-only, zero Seven/Titan access).
 * - SEVEN: On-demand Seven Office lane (`[seven-office]`, draft-only, Home-Silo Lock, Zero-Relay Guard, Episodic Flush).
 */
enum class OfficeLane(
    val wireName: String,
    val displayName: String,
    val workspaceName: String,
    val threadPrefix: String,
    val skillLane: SkillLane,
    val defaultMaxTurns: Int,
    val defaultDraftOnly: Boolean,
    val auditFileName: String,
) {
    ADMIN(
        wireName = "admin",
        displayName = "Admin",
        workspaceName = "admin",
        threadPrefix = "",
        skillLane = SkillLane.SHARED,
        defaultMaxTurns = Int.MAX_VALUE,
        defaultDraftOnly = false,
        auditFileName = "admin_office_runs.jsonl",
    ),
    MAMA(
        wireName = "mama_office",
        displayName = "Mama Office",
        workspaceName = "mama-office",
        threadPrefix = "[mama-office]",
        skillLane = SkillLane.MAMA,
        defaultMaxTurns = DEFAULT_OFFICE_MAX_TURNS,
        defaultDraftOnly = true,
        auditFileName = "mama_office_runs.jsonl",
    ),
    SEVEN(
        wireName = "seven_office",
        displayName = "Seven Office",
        workspaceName = "seven-office",
        threadPrefix = "[seven-office]",
        skillLane = SkillLane.SEVEN,
        defaultMaxTurns = DEFAULT_OFFICE_MAX_TURNS,
        defaultDraftOnly = true,
        auditFileName = "seven_office_runs.jsonl",
    ),
    ;

    val isCompanionOffice: Boolean get() = this != ADMIN
}

internal data class LaneBreakerSnapshot(
    val turnsUsed: Int,
    val maxTurns: Int,
    val burstCount: Int,
    val burstLimit: Int,
    val tripped: Boolean,
    val tripReason: String,
)

/**
 * Per-lane hard turn budget & frequency-spike tripwire.
 */
internal class OfficeLaneBreaker(
    private val defaultMaxTurns: Int = DEFAULT_OFFICE_MAX_TURNS,
    private val burstLimit: Int = 4,
    private val burstWindowMs: Long = 15_000L,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private var turnsUsed = 0
    private val recentCalls = ArrayDeque<Long>()
    private var tripped = false
    private var tripReason = ""

    @Synchronized
    fun checkAndRecord(toolName: String, effectiveMaxTurns: Int = defaultMaxTurns): String? {
        if (toolName in ALWAYS_SAFE_LIFECYCLE_TOOLS) return null
        if (tripped) return tripReason
        val now = clockMs()
        while (recentCalls.isNotEmpty() && now - recentCalls.first() > burstWindowMs) {
            recentCalls.removeFirst()
        }
        recentCalls.addLast(now)
        if (recentCalls.size > burstLimit) {
            tripped = true
            tripReason = "Frequency-spike tripwire: exceeded $burstLimit calls in ${burstWindowMs / 1000}s."
            return tripReason
        }
        if (toolName == "send" || toolName == "retry" || toolName == "regenerate") {
            val cap = effectiveMaxTurns.coerceAtMost(defaultMaxTurns).coerceAtLeast(1)
            if (turnsUsed >= cap) {
                tripped = true
                tripReason = "Hard Office budget reached ($turnsUsed/$cap turns). Flush or reset lane to continue."
                return tripReason
            }
            turnsUsed++
        }
        return null
    }

    @Synchronized
    fun reset() {
        turnsUsed = 0
        recentCalls.clear()
        tripped = false
        tripReason = ""
    }

    @Synchronized
    fun snapshot(effectiveMaxTurns: Int = defaultMaxTurns): LaneBreakerSnapshot {
        val now = clockMs()
        while (recentCalls.isNotEmpty() && now - recentCalls.first() > burstWindowMs) {
            recentCalls.removeFirst()
        }
        val cap = effectiveMaxTurns.coerceAtMost(defaultMaxTurns).coerceAtLeast(1)
        return LaneBreakerSnapshot(
            turnsUsed = turnsUsed,
            maxTurns = cap,
            burstCount = recentCalls.size,
            burstLimit = burstLimit,
            tripped = tripped,
            tripReason = tripReason,
        )
    }

    companion object {
        val ALWAYS_SAFE_LIFECYCLE_TOOLS = setOf(
            "discover",
            "status",
            "stop",
            "skills",
            "activate_skills",
            "flush_session",
        )
    }
}

/**
 * Runtime gateway enforcer for companion Office lanes (`MAMA` and `SEVEN`).
 * Enforces boundaries in code (not just frontmatter):
 * - draft_only: physically blocks destructive/mutating/settings/relay tools
 * - allowed_tools: intersects lane allowlist with active skill allowlists
 * - max_turns: takes minimum of lane cap and active skill caps
 * - workspace: isolates threads strictly to `[mama-office]` vs `[seven-office]`
 * - Zero-Relay Guard: physically blocks cross-lane namespaces, prompts, tags, and skill IDs
 */
internal object OfficeLanePolicy {
    val COMPANION_DRAFT_ONLY_ALLOWED_TOOLS: Set<String> = setOf(
        "discover",
        "status",
        "threads",
        "messages",
        "select",
        "send",
        "stop",
        "export",
        "usage",
        "skills",
        "activate_skills",
        "flush_session",
        "github",
        "review_scratch",
        "notepad_list",
        "notepad_read",
        "notepad_post",
    )

    val MUTATING_OR_ADMIN_ONLY_TOOLS: Set<String> = setOf(
        "delete",
        "notepad_delete",
        "notepad_clear",
        "append",
        "pin",
        "rename",
        "persona",
        "search",
        "retry",
        "regenerate",
        "remember",
        "recall",
        "memory_health",
        "set_profile",
        "set_provider",
        "set_theme",
        "set_avatar",
        "set_memory",
        "save_skill",
        "delete_skill",
        "settings",
        "test_provider",
        "models",
        "transcribe",
    )

    private val BLOCKED_FOR_MAMA = Regex(
        "(\\bseven\\b|\\bsage[-_]?7\\b|\\btitan\\b|\\bseven[-_]?office\\b)",
        RegexOption.IGNORE_CASE,
    )

    private val BLOCKED_FOR_SEVEN = Regex(
        "(\\bmama\\b|\\bmamma\\b|\\bdarren[-_]?sage\\b|\\bmama[-_]?office\\b)",
        RegexOption.IGNORE_CASE,
    )

    fun effectiveMaxTurns(lane: OfficeLane, activeSkills: List<AgentSkill>): Int {
        if (!lane.isCompanionOffice) return Int.MAX_VALUE
        val skillMin = activeSkills
            .filter { it.policy.lane == lane.skillLane || it.policy.lane == SkillLane.SHARED }
            .minOfOrNull { it.policy.maxTurns }
            ?: lane.defaultMaxTurns
        return minOf(lane.defaultMaxTurns, skillMin).coerceAtLeast(1)
    }

    fun effectiveAllowedTools(lane: OfficeLane, activeSkills: List<AgentSkill>): Set<String> {
        if (!lane.isCompanionOffice) return emptySet() // empty = unrestricted for ADMIN
        var allowed = COMPANION_DRAFT_ONLY_ALLOWED_TOOLS
        val laneSkillsWithAllowlist = activeSkills.filter {
            (it.policy.lane == lane.skillLane || it.policy.lane == SkillLane.SHARED) &&
                it.policy.allowedTools.isNotEmpty()
        }
        if (laneSkillsWithAllowlist.isNotEmpty()) {
            // Take union of active skills' declared tools + safe lifecycle & Sister Notepad tools,
            // then intersect with lane's safe draft-only ceiling.
            val skillDeclared = laneSkillsWithAllowlist.flatMap { it.policy.allowedTools }.toSet()
            allowed = (allowed intersect (skillDeclared + OfficeLaneBreaker.ALWAYS_SAFE_LIFECYCLE_TOOLS + SHARED_NOTEPAD_TOOLS + "review_scratch"))
        }
        return allowed
    }

    fun isSkillAllowedForLane(lane: OfficeLane, skill: AgentSkill): Boolean = when (lane) {
        OfficeLane.ADMIN -> true
        OfficeLane.MAMA -> skill.policy.lane == SkillLane.MAMA || skill.policy.lane == SkillLane.SHARED
        OfficeLane.SEVEN -> skill.policy.lane == SkillLane.SEVEN || skill.policy.lane == SkillLane.SHARED
    }

    /**
     * Formats a one-tap loopback key-in URI for pasting into Mamma-ui or 7-ui.
     * Includes the lane wire name so the companion app can reject wrong-lane keys before connecting.
     */
    fun formatKeyInBundle(lane: OfficeLane, port: Int, token: String): String =
        "grokbot-office://${lane.wireName}@127.0.0.1:$port?token=$token"

    fun isThreadAllowedForLane(lane: OfficeLane, threadTitle: String): Boolean {
        if (!lane.isCompanionOffice) return true
        return threadTitle.trim().startsWith(lane.threadPrefix, ignoreCase = true)
    }

    fun prefixOfficeThreadTitle(lane: OfficeLane, rawPrompt: String): String {
        val clean = rawPrompt.replace('\n', ' ').trim().ifBlank { "Office Session" }
        if (!lane.isCompanionOffice) return clean.take(44)
        val body = clean.removePrefix(lane.threadPrefix).trim().take(36)
        return "${lane.threadPrefix} $body".trim()
    }

    fun containsCrossLaneReference(lane: OfficeLane, text: String): Boolean {
        if (!lane.isCompanionOffice || text.isBlank()) return false
        return when (lane) {
            OfficeLane.MAMA -> BLOCKED_FOR_MAMA.containsMatchIn(text)
            OfficeLane.SEVEN -> BLOCKED_FOR_SEVEN.containsMatchIn(text)
            OfficeLane.ADMIN -> false
        }
    }

    /**
     * Validates a gateway tool invocation for [lane]. Throws [AgentError] on any policy violation.
     */
    fun validateDispatch(
        lane: OfficeLane,
        toolName: String,
        arguments: JSONObject,
        activeSkills: List<AgentSkill>,
        allSkills: List<AgentSkill>,
    ) {
        if (!lane.isCompanionOffice) return

        // 1. Draft-only & admin-tool block
        if (toolName in MUTATING_OR_ADMIN_ONLY_TOOLS) {
            throw AgentError(
                "forbidden",
                "Tool '$toolName' is blocked in ${lane.displayName} (draft_only=true; read/draft Office lane only).",
            )
        }

        // 2. Skill & lane tool allowlist enforcement
        val allowed = effectiveAllowedTools(lane, activeSkills)
        if (toolName !in allowed) {
            throw AgentError(
                "forbidden",
                "Tool '$toolName' is not in the active ${lane.displayName} allowed_tools policy.",
            )
        }

        // 3. Skill activation lane enforcement + workspace match check
        if (toolName == "activate_skills") {
            val idsArr = arguments.optJSONArray("ids") ?: JSONArray()
            for (i in 0 until idsArr.length()) {
                val id = idsArr.optString(i, "")
                val skill = allSkills.firstOrNull { it.id == id }
                    ?: throw AgentError("invalid_arguments", "Unknown skill ID '$id'.")
                if (!isSkillAllowedForLane(lane, skill)) {
                    throw AgentError(
                        "cross_lane_blocked",
                        "Zero-Relay Guard: ${lane.displayName} cannot activate '${skill.name}' (lane=${skill.policy.lane.wireName}).",
                    )
                }
                if (skill.policy.workspace.isNotBlank() &&
                    !skill.policy.workspace.equals(lane.workspaceName, ignoreCase = true)
                ) {
                    throw AgentError(
                        "cross_lane_blocked",
                        "Workspace mismatch: '${skill.name}' targets '${skill.policy.workspace}', not '${lane.workspaceName}'.",
                    )
                }
            }
        }

        // 4. Zero-Relay Guard across prompt / attachment / query / repo arguments
        // Exempt governed Shared Notepad tools (notepad_post/list/read) which intentionally address the sister
        // and enforce their own plain-text + injection sanitization in OfficeNotepadStore.
        if (toolName !in SHARED_NOTEPAD_TOOLS) {
            val textFieldsToInspect = listOf("prompt", "text", "name", "query", "repo", "path")
            for (field in textFieldsToInspect) {
                val value = arguments.optString(field, "")
                if (containsCrossLaneReference(lane, value)) {
                    throw AgentError(
                        "cross_lane_blocked",
                        "Zero-Relay Guard: ${lane.displayName} rejected cross-companion reference in '$field'.",
                    )
                }
            }
        }
    }

    private val SHARED_NOTEPAD_TOOLS = setOf("notepad_list", "notepad_read", "notepad_post")
}

/**
 * Metadata-only, owner-only (0600) per-lane JSONL audit log. Never logs prompts, messages, or secrets.
 */
internal object OfficeAuditLogger {
    fun appendReceipt(
        logDir: File,
        lane: OfficeLane,
        toolName: String,
        status: String,
        turnsUsed: Int,
        maxTurns: Int,
        note: String = "",
    ) {
        try {
            if (!logDir.exists()) logDir.mkdirs()
            val file = File(logDir, lane.auditFileName)
            val entry = JSONObject()
                .put("ts", Instant.now().toString())
                .put("lane", lane.wireName)
                .put("workspace", lane.workspaceName)
                .put("tool", toolName)
                .put("status", status)
                .put("turnsUsed", turnsUsed)
                .put("maxTurns", maxTurns)
                .put("note", note.take(120))
            file.appendText(entry.toString() + "\n")
            runCatching {
                Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------"))
            }
        } catch (_: Exception) {
            // Never crash an Office request on audit log I/O failure.
        }
    }
}
