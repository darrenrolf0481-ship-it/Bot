package com.example

import com.example.model.AgentSkill
import com.example.model.BuiltInAgentSkills
import com.example.model.MAX_ACTIVE_SKILLS
import com.example.model.MAX_COMBINED_SKILLS_PROMPT_CHARS
import com.example.model.SkillCategory
import com.example.model.formatActiveSkillsBlock
import com.example.model.parseGitHubSkillTarget
import com.example.model.parseSkillMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSkillTest {

    @Test
    fun builtInSkillsCoverCodingAndDeepResearchWithValidMetadata() {
        val codingSkills = BuiltInAgentSkills.filter { it.category == SkillCategory.CODING }
        val researchSkills = BuiltInAgentSkills.filter { it.category == SkillCategory.DEEP_RESEARCH }

        assertEquals(5, codingSkills.size)
        assertEquals(5, researchSkills.size)
        assertEquals(BuiltInAgentSkills.size, BuiltInAgentSkills.map { it.id }.toSet().size)

        BuiltInAgentSkills.forEach { skill ->
            assertTrue("Skill ${skill.id} should have non-blank name", skill.name.isNotBlank())
            assertTrue("Skill ${skill.id} should have non-blank summary", skill.summary.isNotBlank())
            assertTrue("Skill ${skill.id} should have non-blank instructions", skill.instructions.isNotBlank())
            assertTrue("Skill ${skill.id} should have starter prompt", skill.starterPrompt.isNotBlank())
        }
    }

    @Test
    fun formatActiveSkillsBlockReturnsEmptyForEmptyList() {
        assertEquals("", formatActiveSkillsBlock(emptyList()))
    }

    @Test
    fun formatActiveSkillsBlockCapsCountAndCombinedLength() {
        val oversizedSkills = (1..6).map { index ->
            AgentSkill(
                id = "custom_$index",
                name = "Skill $index",
                category = SkillCategory.CUSTOM,
                summary = "Summary $index",
                sourceRepo = "Custom",
                instructions = "Step $index: " + "x".repeat(3_000),
                isCustom = true,
            )
        }

        val block = formatActiveSkillsBlock(oversizedSkills)
        assertTrue(block.startsWith("[Active Agent Skills"))
        assertTrue(block.length <= MAX_COMBINED_SKILLS_PROMPT_CHARS)
        assertTrue(block.contains("## Skill: Skill 1"))
        assertTrue(block.contains("## Skill: Skill 2"))
        // Should never include more than MAX_ACTIVE_SKILLS
        assertTrue(!block.contains("## Skill: Skill ${MAX_ACTIVE_SKILLS + 1}"))
    }

    @Test
    fun parseSkillMarkdownExtractsFrontmatterAndMultilineDescription() {
        val raw = """
            ---
            name: systematic-debugging
            description: >-
              Root-cause isolation before proposing any edits
              with mandatory verification steps.
            ---
            # Systematic Debugging

            1. Reproduce the failure reliably.
            2. Form hypotheses before editing code.
        """.trimIndent()

        val parsed = parseSkillMarkdown(raw, fallbackName = "Fallback")
        assertEquals("Systematic Debugging", parsed.name)
        assertEquals(
            "Root-cause isolation before proposing any edits with mandatory verification steps.",
            parsed.description,
        )
        assertTrue(parsed.instructions.startsWith("# Systematic Debugging"))
        assertTrue(parsed.instructions.contains("Form hypotheses"))
    }

    @Test
    fun parseSkillMarkdownFallsBackGracefullyWithoutFrontmatter() {
        val raw = """
            # Custom Research Protocol

            Always decompose research questions into sub-tracks and cite assumptions clearly.
        """.trimIndent()

        val parsed = parseSkillMarkdown(raw, fallbackName = "Research Protocol")
        assertEquals("Research Protocol", parsed.name)
        assertTrue(parsed.description.contains("Custom Research Protocol"))
        assertTrue(parsed.instructions.contains("decompose research questions"))
    }

    @Test
    fun parseGitHubSkillTargetSupportsRepoSubpathAndUrls() {
        val repoOnly = parseGitHubSkillTarget("obra/superpowers")
        assertNotNull(repoOnly)
        assertEquals("obra", repoOnly?.owner)
        assertEquals("superpowers", repoOnly?.repo)
        assertNull(repoOnly?.explicitPath)

        val subpath = parseGitHubSkillTarget("obra/superpowers/skills/systematic-debugging/SKILL.md")
        assertNotNull(subpath)
        assertEquals("obra/superpowers", subpath?.fullRepoName)
        assertEquals("skills/systematic-debugging/SKILL.md", subpath?.explicitPath)

        val blobUrl = parseGitHubSkillTarget(
            "https://github.com/Weizhena/Deep-Research-skills/blob/main/skills/deep-research/SKILL.md"
        )
        assertNotNull(blobUrl)
        assertEquals("Weizhena", blobUrl?.owner)
        assertEquals("Deep-Research-skills", blobUrl?.repo)
        assertEquals("skills/deep-research/SKILL.md", blobUrl?.explicitPath)
    }

    @Test
    fun parseGitHubSkillTargetRejectsInvalidAndTraversalInputs() {
        assertNull(parseGitHubSkillTarget(""))
        assertNull(parseGitHubSkillTarget("not a repo"))
        assertNull(parseGitHubSkillTarget("https://gitlab.com/owner/repo"))
        assertNull(parseGitHubSkillTarget("obra/superpowers/../secret/SKILL.md"))
        assertNull(parseGitHubSkillTarget("singleword"))
    }
}
