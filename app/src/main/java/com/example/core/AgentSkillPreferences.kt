package com.example.core

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AgentSkill
import com.example.model.DEFAULT_OFFICE_MAX_TURNS
import com.example.model.MAX_ACTIVE_SKILLS
import com.example.model.MAX_SKILL_INSTRUCTIONS_CHARS
import com.example.model.SkillCategory
import com.example.model.SkillLane
import com.example.model.SkillPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "AgentSkillPrefs"
internal const val MAX_CUSTOM_SKILLS = 24

data class AgentSkillState(
    val activeSkillIds: Set<String> = emptySet(),
    val customSkills: List<AgentSkill> = emptyList(),
)

private val Context.agentSkillsDataStore by preferencesDataStore(name = "grokbot_agent_skills_prefs")

class AgentSkillPreferences(private val context: Context) {
    private val activeIdsKey = stringSetPreferencesKey("active_skill_ids")
    private val customSkillsJsonKey = stringPreferencesKey("custom_skills_json")

    val stateFlow: Flow<AgentSkillState> = context.agentSkillsDataStore.data.map { prefs ->
        val activeIds = prefs[activeIdsKey].orEmpty()
        val rawCustom = prefs[customSkillsJsonKey].orEmpty()
        val customSkills = deserializeCustomSkills(rawCustom)
        AgentSkillState(
            activeSkillIds = activeIds,
            customSkills = customSkills,
        )
    }

    suspend fun setActiveSkillIds(ids: Set<String>) {
        val bounded = ids.take(MAX_ACTIVE_SKILLS).toSet()
        context.agentSkillsDataStore.edit { prefs ->
            if (bounded.isEmpty()) {
                prefs.remove(activeIdsKey)
            } else {
                prefs[activeIdsKey] = bounded
            }
        }
    }

    suspend fun saveCustomSkill(skill: AgentSkill) {
        context.agentSkillsDataStore.edit { prefs ->
            val current = deserializeCustomSkills(prefs[customSkillsJsonKey].orEmpty()).toMutableList()
            current.removeAll { it.id == skill.id }
            current.add(0, skill.copy(isCustom = true))
            val trimmed = current.take(MAX_CUSTOM_SKILLS)
            prefs[customSkillsJsonKey] = serializeCustomSkills(trimmed)
        }
    }

    suspend fun deleteCustomSkill(skillId: String) {
        context.agentSkillsDataStore.edit { prefs ->
            val current = deserializeCustomSkills(prefs[customSkillsJsonKey].orEmpty())
                .filterNot { it.id == skillId }
            if (current.isEmpty()) {
                prefs.remove(customSkillsJsonKey)
            } else {
                prefs[customSkillsJsonKey] = serializeCustomSkills(current)
            }
            val updatedActive = prefs[activeIdsKey].orEmpty() - skillId
            if (updatedActive.isEmpty()) {
                prefs.remove(activeIdsKey)
            } else {
                prefs[activeIdsKey] = updatedActive
            }
        }
    }

    private fun serializeCustomSkills(skills: List<AgentSkill>): String {
        val arr = JSONArray()
        skills.forEach { skill ->
            arr.put(
                JSONObject().apply {
                    put("id", skill.id)
                    put("name", skill.name.take(64))
                    put("category", skill.category.name)
                    put("summary", skill.summary.take(180))
                    put("sourceRepo", skill.sourceRepo.take(120))
                    put("instructions", skill.instructions.take(MAX_SKILL_INSTRUCTIONS_CHARS))
                    put("starterPrompt", skill.starterPrompt.take(240))
                    put("policyLane", skill.policy.lane.wireName)
                    put("policyWorkspace", skill.policy.workspace.take(64))
                    put("policyDraftOnly", skill.policy.draftOnly)
                    put("policyMaxTurns", skill.policy.maxTurns)
                    put("policyAllowedTools", JSONArray(skill.policy.allowedTools.sorted()))
                },
            )
        }
        return arr.toString()
    }

    private fun deserializeCustomSkills(raw: String): List<AgentSkill> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableListOf<AgentSkill>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val name = obj.optString("name", "").trim()
                val instructions = obj.optString("instructions", "").trim()
                if (id.isEmpty() || name.isEmpty() || instructions.isEmpty()) continue
                result.add(
                    AgentSkill(
                        id = id,
                        name = name,
                        category = SkillCategory.fromRaw(obj.optString("category", "")),
                        summary = obj.optString("summary", "").trim().ifBlank { "Custom agent skill." },
                        sourceRepo = obj.optString("sourceRepo", "").trim().ifBlank { "Custom" },
                        instructions = instructions,
                        starterPrompt = obj.optString("starterPrompt", "").trim(),
                        isCustom = true,
                        policy = SkillPolicy(
                            lane = SkillLane.fromRaw(obj.optString("policyLane", "")),
                            workspace = obj.optString("policyWorkspace", "").trim(),
                            draftOnly = obj.optBoolean("policyDraftOnly", false),
                            maxTurns = obj.optInt("policyMaxTurns", DEFAULT_OFFICE_MAX_TURNS).coerceIn(1, 20),
                            allowedTools = buildSet {
                                val toolsArr = obj.optJSONArray("policyAllowedTools")
                                if (toolsArr != null) {
                                    for (j in 0 until toolsArr.length()) {
                                        val toolName = toolsArr.optString(j, "").trim().lowercase()
                                        if (toolName.isNotEmpty()) add(toolName)
                                    }
                                }
                            },
                        ),
                    ),
                )
            }
            result
        }.getOrElse { error ->
            Log.w(TAG, "Failed parsing stored custom skills", error)
            emptyList()
        }
    }
}
