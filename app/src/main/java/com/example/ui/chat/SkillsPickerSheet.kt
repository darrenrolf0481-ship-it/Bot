package com.example.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AgentSkill
import com.example.model.MAX_ACTIVE_SKILLS
import com.example.model.SkillCategory

private enum class SkillFilter(val label: String) {
    ALL("All"),
    MAMA_OFFICE("Mama Office"),
    SEVEN_OFFICE("Seven Office"),
    CODING("Coding"),
    DEEP_RESEARCH("Deep Research"),
    CUSTOM("Custom"),
}

@Composable
internal fun ActiveSkillsStrip(
    activeSkills: List<AgentSkill>,
    onRemoveSkill: (String) -> Unit,
    onOpenPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(activeSkills, key = { it.id }) { skill ->
            val accent = skillAccent(skill.category)
            Surface(
                shape = CircleShape,
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
                modifier = Modifier.testTag("active_skill_chip_${skill.id}"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                ) {
                    Icon(
                        imageVector = skillCategoryIcon(skill.category),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = skill.name,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Disable ${skill.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .clickable { onRemoveSkill(skill.id) },
                    )
                }
            }
        }
        item(key = "add_more_skills_pill") {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onOpenPicker)
                    .testTag("add_more_skills_pill"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Manage Agent Skills",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Skills",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SkillsPickerBottomSheet(
    allSkills: List<AgentSkill>,
    activeSkillIds: Set<String>,
    isImportingSkill: Boolean,
    statusMessage: String?,
    onToggleSkill: (String) -> Unit,
    onClearAll: () -> Unit,
    onTryStarterPrompt: (AgentSkill) -> Unit,
    onImportFromGitHub: (repoOrUrl: String, category: SkillCategory) -> Unit,
    onCreateCustomSkill: (name: String, category: SkillCategory, summary: String, instructions: String) -> Unit,
    onDeleteCustomSkill: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(SkillFilter.ALL) }
    var expandedSkillId by remember { mutableStateOf<String?>(null) }
    var showImportSection by remember { mutableStateOf(false) }
    var showCustomCreator by remember { mutableStateOf(false) }

    var githubImportInput by remember { mutableStateOf("") }
    var importCategory by remember { mutableStateOf(SkillCategory.DEEP_RESEARCH) }

    var customName by remember { mutableStateOf("") }
    var customCategory by remember { mutableStateOf(SkillCategory.CODING) }
    var customSummary by remember { mutableStateOf("") }
    var customInstructions by remember { mutableStateOf("") }

    val filteredSkills = remember(allSkills, searchQuery, selectedFilter) {
        val q = searchQuery.trim().lowercase()
        allSkills.filter { skill ->
            val matchesCategory = when (selectedFilter) {
                SkillFilter.ALL -> true
                SkillFilter.MAMA_OFFICE -> skill.category == SkillCategory.MAMA_OFFICE
                SkillFilter.SEVEN_OFFICE -> skill.category == SkillCategory.SEVEN_OFFICE
                SkillFilter.CODING -> skill.category == SkillCategory.CODING
                SkillFilter.DEEP_RESEARCH -> skill.category == SkillCategory.DEEP_RESEARCH
                SkillFilter.CUSTOM -> skill.isCustom || skill.category == SkillCategory.CUSTOM
            }
            val matchesQuery = q.isEmpty() ||
                skill.name.lowercase().contains(q) ||
                skill.summary.lowercase().contains(q) ||
                skill.sourceRepo.lowercase().contains(q)
            matchesCategory && matchesQuery
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.skills_picker_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.skills_picker_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (activeSkillIds.isNotEmpty()) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.testTag("skills_active_counter"),
                ) {
                    Text(
                        text = "${activeSkillIds.size}/$MAX_ACTIVE_SKILLS",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (activeSkillIds.isNotEmpty()) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.skills_search_hint)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("skills_search_input"),
            )

            // Category filter chips + Clear all
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    SkillFilter.entries.forEach { filter ->
                        val selected = filter == selectedFilter
                        FilterChip(
                            selected = selected,
                            onClick = { selectedFilter = filter },
                            label = { Text(filter.label) },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.testTag("skill_filter_${filter.name.lowercase()}"),
                        )
                    }
                }
                if (activeSkillIds.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.testTag("skills_clear_all_button"),
                    ) {
                        Text(stringResource(R.string.skills_clear_all))
                    }
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("skills_status_banner"),
                ) {
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            // Skills list
            if (filteredSkills.isEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No matching skills. Try clearing your filter, importing a SKILL.md from GitHub, or creating a custom skill below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    filteredSkills.forEach { skill ->
                        val isActive = skill.id in activeSkillIds
                        val isExpanded = expandedSkillId == skill.id
                        SkillPickerCard(
                            skill = skill,
                            isActive = isActive,
                            isExpanded = isExpanded,
                            onToggleActive = { onToggleSkill(skill.id) },
                            onToggleExpand = {
                                expandedSkillId = if (isExpanded) null else skill.id
                            },
                            onTryStarterPrompt = {
                                onTryStarterPrompt(skill)
                                onDismiss()
                            },
                            onDeleteCustom = if (skill.isCustom) {
                                { onDeleteCustomSkill(skill.id) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Import SKILL.md from GitHub + Create Custom Skill actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        showImportSection = !showImportSection
                        if (showImportSection) showCustomCreator = false
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("toggle_import_github_skill_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import GitHub", maxLines = 1)
                }

                OutlinedButton(
                    onClick = {
                        showCustomCreator = !showCustomCreator
                        if (showCustomCreator) showImportSection = false
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("toggle_create_custom_skill_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Custom", maxLines = 1)
                }
            }

            // Expandable GitHub SKILL.md importer
            AnimatedVisibility(visible = showImportSection) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.skills_import_github_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        OutlinedTextField(
                            value = githubImportInput,
                            onValueChange = { githubImportInput = it },
                            placeholder = { Text(stringResource(R.string.skills_import_github_hint)) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_skill_import_input"),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                "divyekant/deep-research",
                                "Weizhena/Deep-Research-skills",
                                "obra/superpowers",
                            ).forEach { sampleRepo ->
                                FilterChip(
                                    selected = githubImportInput.equals(sampleRepo, ignoreCase = true),
                                    onClick = { githubImportInput = sampleRepo },
                                    label = { Text(sampleRepo, style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                SkillCategory.MAMA_OFFICE,
                                SkillCategory.SEVEN_OFFICE,
                                SkillCategory.CODING,
                                SkillCategory.DEEP_RESEARCH,
                                SkillCategory.CUSTOM,
                            ).forEach { cat ->
                                FilterChip(
                                    selected = importCategory == cat,
                                    onClick = { importCategory = cat },
                                    label = { Text(cat.label) },
                                )
                            }
                        }
                        Button(
                            onClick = { onImportFromGitHub(githubImportInput, importCategory) },
                            enabled = githubImportInput.isNotBlank() && !isImportingSkill,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("github_skill_import_submit"),
                        ) {
                            if (isImportingSkill) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Fetching SKILL.md…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.skills_import_action))
                            }
                        }
                    }
                }
            }

            // Expandable Custom Skill creator
            AnimatedVisibility(visible = showCustomCreator) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.skills_create_custom_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { if (it.length <= 64) customName = it },
                            label = { Text("Skill Name") },
                            placeholder = { Text("e.g., Compose UI Auditor") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_skill_name_input"),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                SkillCategory.MAMA_OFFICE,
                                SkillCategory.SEVEN_OFFICE,
                                SkillCategory.CODING,
                                SkillCategory.DEEP_RESEARCH,
                                SkillCategory.CUSTOM,
                            ).forEach { cat ->
                                FilterChip(
                                    selected = customCategory == cat,
                                    onClick = { customCategory = cat },
                                    label = { Text(cat.label) },
                                )
                            }
                        }
                        OutlinedTextField(
                            value = customSummary,
                            onValueChange = { if (it.length <= 160) customSummary = it },
                            label = { Text("Short Description (Optional)") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = customInstructions,
                            onValueChange = { if (it.length <= 3500) customInstructions = it },
                            label = { Text("Skill Instructions") },
                            placeholder = { Text("Step-by-step protocol GrokBot should follow when this skill is enabled…") },
                            minLines = 3,
                            maxLines = 6,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_skill_instructions_input"),
                        )
                        Button(
                            onClick = {
                                onCreateCustomSkill(customName, customCategory, customSummary, customInstructions)
                                customName = ""
                                customSummary = ""
                                customInstructions = ""
                                showCustomCreator = false
                            },
                            enabled = customName.isNotBlank() && customInstructions.isNotBlank(),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("save_custom_skill_button"),
                        ) {
                            Text("Save & Activate Skill")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun SkillPickerCard(
    skill: AgentSkill,
    isActive: Boolean,
    isExpanded: Boolean,
    onToggleActive: () -> Unit,
    onToggleExpand: () -> Unit,
    onTryStarterPrompt: () -> Unit,
    onDeleteCustom: (() -> Unit)?,
) {
    val accent = skillAccent(skill.category)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isActive) {
            accent.copy(alpha = 0.11f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
        },
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) accent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
            .testTag("skill_card_${skill.id}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.16f),
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = skillCategoryIcon(skill.category),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.padding(8.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = skill.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = skill.category.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                        )
                        Text(
                            text = "• ${skill.sourceRepo}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Switch(
                    checked = isActive,
                    onCheckedChange = { onToggleActive() },
                    modifier = Modifier.testTag("skill_toggle_${skill.id}"),
                )
            }

            Text(
                text = skill.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    onClick = onToggleExpand,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("skill_preview_${skill.id}"),
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isExpanded) "Hide instructions" else "Preview instructions",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (skill.starterPrompt.isNotBlank()) {
                        TextButton(
                            onClick = onTryStarterPrompt,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("skill_try_prompt_${skill.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Input,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.skills_try_prompt),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    if (onDeleteCustom != null) {
                        IconButton(
                            onClick = onDeleteCustom,
                            modifier = Modifier.testTag("delete_skill_${skill.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete custom skill",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = skill.instructions,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun skillAccent(category: SkillCategory): Color = when (category) {
    SkillCategory.CODING -> MaterialTheme.colorScheme.primary
    SkillCategory.DEEP_RESEARCH -> MaterialTheme.colorScheme.tertiary
    SkillCategory.MAMA_OFFICE -> MaterialTheme.colorScheme.secondary
    SkillCategory.SEVEN_OFFICE -> MaterialTheme.colorScheme.primary
    SkillCategory.CUSTOM -> MaterialTheme.colorScheme.secondary
}

private fun skillCategoryIcon(category: SkillCategory): ImageVector = when (category) {
    SkillCategory.CODING -> Icons.Rounded.Code
    SkillCategory.DEEP_RESEARCH -> Icons.Rounded.Science
    SkillCategory.MAMA_OFFICE -> Icons.Rounded.AutoAwesome
    SkillCategory.SEVEN_OFFICE -> Icons.Rounded.AutoAwesome
    SkillCategory.CUSTOM -> Icons.Rounded.AutoAwesome
}
