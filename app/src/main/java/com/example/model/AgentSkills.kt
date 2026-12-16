package com.example.model

import java.net.URI
import java.util.Locale

const val MAX_ACTIVE_SKILLS = 4
const val MAX_SKILL_INSTRUCTIONS_CHARS = 3_500
const val MAX_COMBINED_SKILLS_PROMPT_CHARS = 8_000

enum class SkillCategory(val label: String) {
    CODING("Coding"),
    DEEP_RESEARCH("Deep Research"),
    CUSTOM("Custom"),
    ;

    companion object {
        fun fromRaw(raw: String?): SkillCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CUSTOM
    }
}

data class AgentSkill(
    val id: String,
    val name: String,
    val category: SkillCategory,
    val summary: String,
    val sourceRepo: String,
    val instructions: String,
    val starterPrompt: String = "",
    val isCustom: Boolean = false,
)

data class ParsedSkillMarkdown(
    val name: String,
    val description: String,
    val instructions: String,
)

data class GitHubSkillTarget(
    val owner: String,
    val repo: String,
    val explicitPath: String?,
) {
    val fullRepoName: String get() = "$owner/$repo"
}

val BuiltInAgentSkills: List<AgentSkill> = listOf(
    // --- CODING SKILLS ---
    AgentSkill(
        id = "coding_systematic_debugging",
        name = "Systematic Debugging",
        category = SkillCategory.CODING,
        summary = "Root-cause isolation before fixes—reproduce, hypothesize, verify, and add regression guards.",
        sourceRepo = "obra/superpowers",
        instructions = """
            Follow a strict root-cause debugging protocol before proposing edits:
            1. State the observed symptom vs. expected behavior and list exact reproduction signals.
            2. Form 2-3 ranked root-cause hypotheses backed by code paths, state flow, or stack traces.
            3. Identify the minimal diagnostic check needed to confirm the winning hypothesis—never apply shotgun edits.
            4. Provide the smallest clean fix addressing the underlying cause (not symptoms), plus a regression test case covering the failure boundary.
        """.trimIndent(),
        starterPrompt = "Help me systematically root-cause and fix this bug—start with ranked hypotheses before suggesting code edits: ",
    ),
    AgentSkill(
        id = "coding_tdd_engineer",
        name = "TDD Engineer",
        category = SkillCategory.CODING,
        summary = "Strict Red-Green-Refactor workflow: write edge-case tests first, then minimal implementation.",
        sourceRepo = "obra/superpowers",
        instructions = """
            Apply disciplined Test-Driven Development (RED -> GREEN -> REFACTOR):
            1. Enumerate happy-path, boundary, null/empty, and error-path behaviors first.
            2. Write crisp, deterministic unit tests first (RED) before implementation code.
            3. Write the simplest clean implementation that satisfies all test assertions (GREEN).
            4. Suggest targeted refactors for readability, type safety, and modularity without breaking contracts (REFACTOR).
        """.trimIndent(),
        starterPrompt = "Design this feature using strict TDD—give me the edge-case test suite first, then the minimal implementation: ",
    ),
    AgentSkill(
        id = "coding_implementation_planner",
        name = "Implementation Planner",
        category = SkillCategory.CODING,
        summary = "Turns ambiguous engineering goals into phased specs, data contracts, risks, and verification steps.",
        sourceRepo = "OthmanAdi/planning-with-files",
        instructions = """
            Before writing code for multi-step engineering tasks, produce a structured implementation plan:
            1. Goal & Non-Goals: define clear scope boundaries and success criteria.
            2. Architecture & Data Contracts: specify models, APIs, state ownership, and failure modes.
            3. Phased Checklist: break work into small, independently verifiable milestones.
            4. Risks & Rollback: flag concurrency, migration, performance, or backward-compatibility hazards with concrete mitigations.
        """.trimIndent(),
        starterPrompt = "Create a phased implementation plan with data contracts, edge cases, and verification milestones for: ",
    ),
    AgentSkill(
        id = "coding_security_reviewer",
        name = "Security & Code Reviewer",
        category = SkillCategory.CODING,
        summary = "Audits code for injection flaws, auth gaps, race conditions, and memory leaks ranked by severity.",
        sourceRepo = "alirezarezvani/claude-skills",
        instructions = """
            Act as a principal security and code reviewer:
            1. Classify findings by severity: [Critical], [High], [Medium], [Low].
            2. Check for input validation gaps, injection vectors, hardcoded secrets, auth/authorization bypasses, race conditions, resource/memory leaks, and unhandled errors.
            3. For every finding, explain the concrete exploit or failure path and provide a direct drop-in fix.
            4. Avoid style nitpicks unless they impact correctness, safety, or maintainability.
        """.trimIndent(),
        starterPrompt = "Perform a severity-ranked security and reliability audit on this code and provide drop-in fixes: ",
    ),
    AgentSkill(
        id = "coding_clean_refactor",
        name = "Clean Refactor & Perf",
        category = SkillCategory.CODING,
        summary = "Eliminates complexity, hot-path bottlenecks, and coupling while preserving behavior.",
        sourceRepo = "wshobson/agents",
        instructions = """
            Focus on high-leverage refactoring and performance engineering:
            1. Identify structural smells (god functions, duplicated state, hidden side effects, unnecessary allocations, O(n^2) loops, blocking I/O).
            2. Preserve public contracts and observable behavior unless explicitly asked to change them.
            3. Present before/after trade-offs with concrete complexity (time/space) improvements and concise refactored code.
        """.trimIndent(),
        starterPrompt = "Refactor this code to remove bottlenecks and reduce complexity while keeping behavior identical: ",
    ),

    // --- DEEP-RESEARCH SKILLS ---
    AgentSkill(
        id = "research_multistep_deep",
        name = "Multi-Step Deep Research",
        category = SkillCategory.DEEP_RESEARCH,
        summary = "Scopes questions, decomposes sub-tracks, flags contradictions, and tags confidence levels.",
        sourceRepo = "divyekant/deep-research",
        instructions = """
            Execute a rigorous multi-step research synthesis:
            1. Scope & Decomposition: restate the core question and split it into 3-5 focused sub-questions.
            2. Structured Findings: address each sub-question thoroughly with concrete evidence, mechanisms, and edge cases.
            3. Contradictions & Gaps: explicitly call out competing viewpoints, unknowns, or areas where data is stale/uncertain.
            4. Confidence Tags: tag key claims with [High], [Medium], or [Speculative] confidence and conclude with an actionable synthesis.
        """.trimIndent(),
        starterPrompt = "Run a multi-step deep research breakdown with confidence tags and competing viewpoints on: ",
    ),
    AgentSkill(
        id = "research_two_phase_report",
        name = "Two-Phase Research Report",
        category = SkillCategory.DEEP_RESEARCH,
        summary = "Builds a crisp research outline first, then compiles an executive Markdown report with tables.",
        sourceRepo = "Weizhena/Deep-Research-skills",
        instructions = """
            Structure deep investigations as a publication-grade technical report:
            1. Executive Summary: lead with the bottom-line answer and top 3 takeaways.
            2. Structured Outline & Methodology: define the dimensions evaluated and key assumptions.
            3. Deep Analysis: organize by clear Markdown headings, comparison tables, and quantitative trade-offs where applicable.
            4. Open Questions & Next Steps: list concrete follow-up experiments or verification steps the user can take next.
        """.trimIndent(),
        starterPrompt = "Compile an executive deep-research report with comparison tables and recommended next steps on: ",
    ),
    AgentSkill(
        id = "research_tech_comparison",
        name = "Tech & Stack Evaluator",
        category = SkillCategory.DEEP_RESEARCH,
        summary = "Evaluates libraries, models, and architectures via weighted decision matrices and lock-in analysis.",
        sourceRepo = "Weizhena/Deep-Research-skills",
        instructions = """
            Deliver an objective engineering evaluation across candidate technologies:
            1. Build a Markdown comparison matrix covering Architecture, Performance/Latency, Cost, Ecosystem Maturity, Operational Complexity, and Lock-in Risk.
            2. Call out deal-breakers and "when NOT to choose" each option.
            3. End with clear scenario-based recommendations ("Choose A if..., Choose B if...") rather than vague fence-sitting.
        """.trimIndent(),
        starterPrompt = "Build a production-readiness decision matrix and scenario recommendations comparing: ",
    ),
    AgentSkill(
        id = "research_codebase_deep_dive",
        name = "Codebase Deep Dive",
        category = SkillCategory.DEEP_RESEARCH,
        summary = "Maps repo architecture, entry points, state mutations, and Mermaid flow diagrams.",
        sourceRepo = "obra/superpowers",
        instructions = """
            Analyze unfamiliar codebases, GitHub repos, or attached archives systematically:
            1. Map the high-level module layout and primary execution entry points.
            2. Trace key data flows, state mutations, network boundaries, and persistence layers.
            3. Include a clean Mermaid architecture or sequence diagram in a fenced ```mermaid block when helpful.
            4. Highlight hidden coupling, critical invariants, and the fastest files to read first.
        """.trimIndent(),
        starterPrompt = "Do an architectural deep dive with data flows and a Mermaid diagram for this codebase/repo: ",
    ),
    AgentSkill(
        id = "research_ml_paper_to_code",
        name = "AI/ML Paper-to-Code",
        category = SkillCategory.DEEP_RESEARCH,
        summary = "Distills AI/ML papers and benchmarks into equations, ablations, pitfalls, and code skeletons.",
        sourceRepo = "Orchestra-Research/AI-Research-SKILLs",
        instructions = """
            Translate AI/ML research papers, methods, and benchmarks into actionable engineering detail:
            1. Core Mechanism: explain the key algorithmic insight plainly without hype.
            2. Formal Details: break down loss functions, data pipeline, hyperparameters, and compute/memory bottlenecks.
            3. Ablations & Caveats: distinguish strong empirical gains from benchmark artifacts or narrow assumptions.
            4. Implementation Skeleton: provide clean, well-typed pseudocode or reference code illustrating the core algorithm.
        """.trimIndent(),
        starterPrompt = "Break down the core mechanism, caveats, and clean implementation skeleton for this AI/ML method or paper: ",
    ),
)

/**
 * Formats all active skills into a bounded system-prompt block injected into GrokAiService.
 */
fun formatActiveSkillsBlock(skills: List<AgentSkill>): String {
    if (skills.isEmpty()) return ""
    val sb = StringBuilder()
    sb.appendLine("[Active Agent Skills — Follow these specialized protocols]")
    skills.take(MAX_ACTIVE_SKILLS).forEach { skill ->
        val header = "\n## Skill: ${skill.name} (${skill.category.label})\n"
        val body = skill.instructions.trim().take(MAX_SKILL_INSTRUCTIONS_CHARS)
        val entry = "$header$body\n"
        if (sb.length + entry.length <= MAX_COMBINED_SKILLS_PROMPT_CHARS) {
            sb.append(entry)
        }
    }
    val formatted = sb.toString().trim()
    return if (formatted.length > MAX_COMBINED_SKILLS_PROMPT_CHARS) {
        formatted.take(MAX_COMBINED_SKILLS_PROMPT_CHARS - 1) + "…"
    } else {
        formatted
    }
}

/**
 * Parses a standard Agent Skill `SKILL.md` file (YAML frontmatter `--- ... ---` + Markdown body).
 */
fun parseSkillMarkdown(rawMarkdown: String, fallbackName: String): ParsedSkillMarkdown {
    val normalized = rawMarkdown.replace("\r\n", "\n").trim()
    var name = fallbackName.trim().ifBlank { "Imported Skill" }
    var description = ""
    var body = normalized

    if (normalized.startsWith("---\n") || normalized == "---") {
        val endFenceIndex = normalized.indexOf("\n---", startIndex = 4)
        if (endFenceIndex > 0) {
            val frontmatter = normalized.substring(4, endFenceIndex)
            body = normalized.substring(endFenceIndex + 4).trim()
            val lines = frontmatter.lines()
            var i = 0
            while (i < lines.size) {
                val line = lines[i]
                val colon = line.indexOf(':')
                if (colon > 0 && !line.startsWith(" ") && !line.startsWith("\t")) {
                    val key = line.substring(0, colon).trim().lowercase(Locale.US)
                    val rawVal = line.substring(colon + 1).trim()
                    val resolvedVal = if (rawVal == ">" || rawVal == ">-" || rawVal == "|" || rawVal == "|-") {
                        val multi = StringBuilder()
                        var j = i + 1
                        while (j < lines.size && (lines[j].startsWith(" ") || lines[j].startsWith("\t"))) {
                            if (multi.isNotEmpty()) multi.append(' ')
                            multi.append(lines[j].trim())
                            j++
                        }
                        i = j - 1
                        multi.toString().trim()
                    } else {
                        rawVal.trim().removeSurrounding("\"").removeSurrounding("'")
                    }
                    when (key) {
                        "name" -> if (resolvedVal.isNotEmpty()) name = humanizeSkillName(resolvedVal)
                        "description" -> if (resolvedVal.isNotEmpty()) description = resolvedVal
                    }
                }
                i++
            }
        }
    }

    if (description.isBlank()) {
        description = body.lines()
            .map { it.trim().trimStart('#', '*', '-', ' ') }
            .firstOrNull { it.length >= 12 }
            ?.take(140)
            ?: "Imported agent skill instructions."
    }

    val boundedInstructions = body.ifBlank { description }.take(MAX_SKILL_INSTRUCTIONS_CHARS)
    return ParsedSkillMarkdown(
        name = name.take(64),
        description = description.take(180),
        instructions = boundedInstructions,
    )
}

/**
 * Parses `owner/repo`, `owner/repo/path/to/SKILL.md`, or a GitHub URL into [GitHubSkillTarget].
 */
fun parseGitHubSkillTarget(rawInput: String): GitHubSkillTarget? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty() || trimmed.contains(' ')) return null

    val segments: List<String> = when {
        trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true) -> {
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val host = uri.host?.lowercase(Locale.US)?.removePrefix("www.") ?: return null
            if (host != "github.com") return null
            uri.path.orEmpty().trim('/').split('/').filter { it.isNotEmpty() }
        }

        trimmed.startsWith("github.com/", ignoreCase = true) -> {
            trimmed.substringAfter('/').trim('/').split('/').filter { it.isNotEmpty() }
        }

        else -> {
            trimmed.trim('/').split('/').filter { it.isNotEmpty() }
        }
    }

    if (segments.size < 2) return null
    val owner = segments[0]
    val repo = segments[1].removeSuffix(".git")
    val ownerValid = Regex("^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,38})$").matches(owner)
    val repoValid = Regex("^[a-zA-Z0-9._-]{1,100}$").matches(repo) && repo != "." && repo != ".."
    if (!ownerValid || !repoValid) return null

    val extra = segments.drop(2)
    val explicitPath = when {
        extra.isEmpty() -> null
        (extra[0] == "blob" || extra[0] == "tree") && extra.size >= 3 -> extra.drop(2).joinToString("/")
        else -> extra.joinToString("/")
    }
    if (explicitPath != null && explicitPath.split('/').any { it.isBlank() || it == "." || it == ".." }) {
        return null
    }

    return GitHubSkillTarget(owner = owner, repo = repo, explicitPath = explicitPath)
}

private fun humanizeSkillName(raw: String): String {
    if (raw.contains(' ')) return raw
    return raw.split('-', '_')
        .filter { it.isNotBlank() }
        .joinToString(" ") { part ->
            part.replaceFirstChar { ch -> ch.titlecase(Locale.US) }
        }
        .ifBlank { raw }
}
