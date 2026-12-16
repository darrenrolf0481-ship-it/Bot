package com.example.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.AiProvider
import com.example.core.AiProviderConfig
import com.example.core.DEFAULT_NEURAL_MEMORY_BRAIN_ID
import com.example.core.DEFAULT_OMNIROUTER_BASE_URL
import com.example.core.DEFAULT_OMNIROUTER_MODEL
import com.example.core.DEFAULT_OPENROUTER_MODEL
import com.example.core.NeuralMemoryConfig
import com.example.core.RouterModelPreset
import com.example.core.ThemeMode
import com.example.core.isValidNeuralBrainId
import com.example.core.isValidNeuralMemoryBaseUrl
import com.example.core.isValidOmniRouterBaseUrl
import com.example.core.isValidOmniRouterModelId
import com.example.core.isValidOpenRouterModelId
import com.example.core.normalizeNeuralMemoryBaseUrl
import com.example.core.normalizeOmniRouterBaseUrl
import com.example.model.AvatarMode
import com.example.model.BotPersona
import com.example.model.ChatAvatarConfig
import com.example.model.UserProfile

private const val MAX_INSTRUCTIONS_CHARS = 600

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsBottomSheet(
    local: Boolean,
    agentPanel: @Composable () -> Unit,
    userEmail: String?,
    userDisplayName: String,
    profile: UserProfile?,
    avatarConfig: ChatAvatarConfig,
    personaAccent: Color,
    providerConfig: AiProviderConfig,
    neuralMemoryConfig: NeuralMemoryConfig,
    providerKeyTestState: ProviderKeyTestState,
    neuralMemoryHealthState: ProviderKeyTestState,
    liveOpenRouterFreeModels: List<RouterModelPreset>,
    isLoadingFreeModels: Boolean,
    freeModelsStatus: String?,
    currentThemeMode: ThemeMode,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onOpenAvatarStudio: () -> Unit,
    onTestOpenRouterKey: (String) -> Unit,
    onTestOmniRouterKey: (baseUrl: String, apiKey: String) -> Unit,
    onTestNeuralMemoryConnection: (baseUrl: String, brainId: String, apiKey: String) -> Unit,
    onResetProviderKeyTestState: () -> Unit,
    onResetNeuralMemoryHealthState: () -> Unit,
    onRefreshOpenRouterFreeModels: () -> Unit,
    onOpenNeuralBrainSheet: () -> Unit,
    onSavePreferences: (
        defaultPersona: BotPersona,
        customInstructions: String,
        provider: AiProvider,
        openRouterApiKey: String,
        openRouterModelId: String,
        omniRouterApiKey: String,
        omniRouterBaseUrl: String,
        omniRouterModelId: String,
        neuralMemoryConfig: NeuralMemoryConfig,
    ) -> Unit,
    onSignOut: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var defaultPersona by remember(profile) {
        mutableStateOf(profile?.resolvedPersona() ?: BotPersona.WITTY)
    }
    var customInstructions by remember(profile) {
        mutableStateOf(profile?.customInstructions.orEmpty())
    }
    var selectedProvider by remember(providerConfig.provider) {
        mutableStateOf(providerConfig.provider)
    }

    var openRouterApiKey by remember(providerConfig.customApiKey) {
        mutableStateOf(providerConfig.customApiKey)
    }
    var openRouterModelId by remember(providerConfig.modelId) {
        mutableStateOf(providerConfig.resolvedModelId())
    }

    var omniRouterApiKey by remember(providerConfig.omniRouterApiKey) {
        mutableStateOf(providerConfig.omniRouterApiKey)
    }
    var omniRouterBaseUrl by remember(providerConfig.omniRouterBaseUrl) {
        mutableStateOf(providerConfig.resolvedOmniRouterBaseUrl())
    }
    var omniRouterModelId by remember(providerConfig.omniRouterModelId) {
        mutableStateOf(providerConfig.resolvedOmniRouterModelId())
    }

    var neuralEnabled by remember(neuralMemoryConfig.enabled) {
        mutableStateOf(neuralMemoryConfig.enabled)
    }
    var neuralBaseUrl by remember(neuralMemoryConfig.baseUrl) {
        mutableStateOf(neuralMemoryConfig.baseUrl)
    }
    var neuralBrainId by remember(neuralMemoryConfig.brainId) {
        mutableStateOf(neuralMemoryConfig.resolvedBrainId())
    }
    var neuralApiKey by remember(neuralMemoryConfig.apiKey) {
        mutableStateOf(neuralMemoryConfig.apiKey)
    }
    var neuralDepth by remember(neuralMemoryConfig.recallDepth) {
        mutableStateOf(neuralMemoryConfig.recallDepth)
    }
    var neuralAutoRecall by remember(neuralMemoryConfig.autoRecall) {
        mutableStateOf(neuralMemoryConfig.autoRecall)
    }
    var neuralAutoEncode by remember(neuralMemoryConfig.autoEncode) {
        mutableStateOf(neuralMemoryConfig.autoEncode)
    }

    var missingKeyWarning by remember { mutableStateOf(false) }
    var invalidUrlWarning by remember { mutableStateOf(false) }
    var invalidModelWarning by remember { mutableStateOf(false) }
    var invalidNeuralUrlWarning by remember { mutableStateOf(false) }
    var invalidNeuralBrainWarning by remember { mutableStateOf(false) }

    val hasAnyOpenRouterKey = openRouterApiKey.trim().isNotEmpty() || providerConfig.hasEnvironmentKey
    val hasAnyOmniRouterKey = omniRouterApiKey.trim().isNotEmpty() || providerConfig.hasOmniRouterEnvironmentKey

    ModalBottomSheet(
        onDismissRequest = {
            onResetProviderKeyTestState()
            onResetNeuralMemoryHealthState()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            // Account card
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(38.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userDisplayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!userEmail.isNullOrBlank()) {
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            agentPanel()

            // Chat Companion Avatar card
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HumanChatAvatar(
                        config = avatarConfig,
                        personaAccent = personaAccent,
                        size = 48.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_avatar_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val detail = if (avatarConfig.mode == AvatarMode.STUDIO_PORTRAIT) {
                            "${avatarConfig.resolvedDisplayName()} · ${avatarConfig.studioPortrait.label} (${avatarConfig.lightingGrade.label})"
                        } else {
                            "${avatarConfig.resolvedDisplayName()} · ${avatarConfig.hairStyle.label}, ${avatarConfig.expression.label}"
                        }
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenAvatarStudio()
                        },
                        modifier = Modifier.testTag("settings_customize_avatar_button"),
                    ) {
                        Text(stringResource(R.string.action_customize_avatar))
                    }
                }
            }

            // AI Provider Section (Built-in Gemini, OpenRouter, OmniRouter)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_provider_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AiProvider.entries.forEach { provider ->
                        val selected = provider == selectedProvider
                        FilterChip(
                            selected = selected,
                            onClick = {
                                if (selectedProvider != provider) {
                                    selectedProvider = provider
                                    missingKeyWarning = false
                                    invalidUrlWarning = false
                                    invalidModelWarning = false
                                    onResetProviderKeyTestState()
                                }
                            },
                            label = { Text(provider.label) },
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
                            modifier = Modifier.testTag("provider_chip_${provider.name.lowercase()}"),
                        )
                    }
                }

                AnimatedVisibility(visible = selectedProvider == AiProvider.OPENROUTER) {
                    OpenRouterConfigCard(
                        apiKey = openRouterApiKey,
                        modelId = openRouterModelId,
                        hasEnvironmentKey = providerConfig.hasEnvironmentKey,
                        hasAnyKey = hasAnyOpenRouterKey,
                        missingKeyWarning = missingKeyWarning,
                        invalidModelWarning = invalidModelWarning,
                        testState = providerKeyTestState,
                        liveFreeModels = liveOpenRouterFreeModels,
                        isLoadingFreeModels = isLoadingFreeModels,
                        freeModelsStatus = freeModelsStatus,
                        onApiKeyChange = {
                            openRouterApiKey = it
                            missingKeyWarning = false
                            if (providerKeyTestState !is ProviderKeyTestState.Idle) {
                                onResetProviderKeyTestState()
                            }
                        },
                        onModelIdChange = {
                            openRouterModelId = it
                            invalidModelWarning = false
                        },
                        onTestKey = { onTestOpenRouterKey(openRouterApiKey) },
                        onClearKey = {
                            openRouterApiKey = ""
                            onResetProviderKeyTestState()
                        },
                        onRefreshFreeModels = onRefreshOpenRouterFreeModels,
                    )
                }

                AnimatedVisibility(visible = selectedProvider == AiProvider.OMNIROUTER) {
                    OmniRouterConfigCard(
                        apiKey = omniRouterApiKey,
                        baseUrl = omniRouterBaseUrl,
                        modelId = omniRouterModelId,
                        hasEnvironmentKey = providerConfig.hasOmniRouterEnvironmentKey,
                        hasAnyKey = hasAnyOmniRouterKey,
                        missingKeyWarning = missingKeyWarning,
                        invalidUrlWarning = invalidUrlWarning,
                        invalidModelWarning = invalidModelWarning,
                        testState = providerKeyTestState,
                        onApiKeyChange = {
                            omniRouterApiKey = it
                            missingKeyWarning = false
                            if (providerKeyTestState !is ProviderKeyTestState.Idle) {
                                onResetProviderKeyTestState()
                            }
                        },
                        onBaseUrlChange = {
                            omniRouterBaseUrl = it
                            invalidUrlWarning = false
                            if (providerKeyTestState !is ProviderKeyTestState.Idle) {
                                onResetProviderKeyTestState()
                            }
                        },
                        onModelIdChange = {
                            omniRouterModelId = it
                            invalidModelWarning = false
                        },
                        onTestKey = { onTestOmniRouterKey(omniRouterBaseUrl, omniRouterApiKey) },
                        onClearKey = {
                            omniRouterApiKey = ""
                            onResetProviderKeyTestState()
                        },
                    )
                }
            }

            // NeuralMemory (nhadaututtheky/neural-memory) section
            NeuralMemoryConfigCard(
                enabled = neuralEnabled,
                baseUrl = neuralBaseUrl,
                brainId = neuralBrainId,
                apiKey = neuralApiKey,
                recallDepth = neuralDepth,
                autoRecall = neuralAutoRecall,
                autoEncode = neuralAutoEncode,
                hasEnvironmentKey = neuralMemoryConfig.hasEnvironmentKey,
                invalidUrlWarning = invalidNeuralUrlWarning,
                invalidBrainIdWarning = invalidNeuralBrainWarning,
                healthTestState = neuralMemoryHealthState,
                onEnabledChange = {
                    neuralEnabled = it
                    invalidNeuralUrlWarning = false
                    invalidNeuralBrainWarning = false
                },
                onBaseUrlChange = {
                    neuralBaseUrl = it
                    invalidNeuralUrlWarning = false
                    if (neuralMemoryHealthState !is ProviderKeyTestState.Idle) {
                        onResetNeuralMemoryHealthState()
                    }
                },
                onBrainIdChange = {
                    neuralBrainId = it
                    invalidNeuralBrainWarning = false
                    if (neuralMemoryHealthState !is ProviderKeyTestState.Idle) {
                        onResetNeuralMemoryHealthState()
                    }
                },
                onApiKeyChange = {
                    neuralApiKey = it
                    if (neuralMemoryHealthState !is ProviderKeyTestState.Idle) {
                        onResetNeuralMemoryHealthState()
                    }
                },
                onRecallDepthChange = { neuralDepth = it },
                onAutoRecallChange = { neuralAutoRecall = it },
                onAutoEncodeChange = { neuralAutoEncode = it },
                onTestConnection = {
                    onTestNeuralMemoryConnection(neuralBaseUrl, neuralBrainId, neuralApiKey)
                },
                onClearKey = {
                    neuralApiKey = ""
                    onResetNeuralMemoryHealthState()
                },
                onOpenBrainSheet = if (neuralMemoryConfig.isConfiguredAndEnabled) {
                    {
                        onResetProviderKeyTestState()
                        onResetNeuralMemoryHealthState()
                        onDismiss()
                        onOpenNeuralBrainSheet()
                    }
                } else {
                    null
                },
            )

            // Theme selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_theme_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = mode == currentThemeMode
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectTheme(mode) },
                            label = { Text(mode.label) },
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
                            modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}"),
                        )
                    }
                }
            }

            // Default Persona selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_persona_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BotPersona.entries.forEach { persona ->
                        val selected = persona == defaultPersona
                        FilterChip(
                            selected = selected,
                            onClick = { defaultPersona = persona },
                            label = { Text(persona.label) },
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
                            modifier = Modifier.testTag("default_persona_${persona.name.lowercase()}"),
                        )
                    }
                }
            }

            // Custom instructions
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_instructions_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${customInstructions.length}/$MAX_INSTRUCTIONS_CHARS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = customInstructions,
                    onValueChange = { if (it.length <= MAX_INSTRUCTIONS_CHARS) customInstructions = it },
                    placeholder = { Text(stringResource(R.string.settings_instructions_hint)) },
                    minLines = 3,
                    maxLines = 5,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_instructions_input"),
                )
            }

            Button(
                onClick = {
                    val normalizedOpenRouterModel = openRouterModelId.trim().ifBlank { DEFAULT_OPENROUTER_MODEL }
                    val candidateOmniUrl = omniRouterBaseUrl.trim().ifBlank { DEFAULT_OMNIROUTER_BASE_URL }
                    val normalizedOmniModel = omniRouterModelId.trim().ifBlank { DEFAULT_OMNIROUTER_MODEL }

                    when (selectedProvider) {
                        AiProvider.OPENROUTER -> {
                            if (!hasAnyOpenRouterKey) {
                                missingKeyWarning = true
                                return@Button
                            }
                            if (!isValidOpenRouterModelId(normalizedOpenRouterModel)) {
                                invalidModelWarning = true
                                return@Button
                            }
                        }

                        AiProvider.OMNIROUTER -> {
                            if (!hasAnyOmniRouterKey) {
                                missingKeyWarning = true
                                return@Button
                            }
                            if (!isValidOmniRouterBaseUrl(candidateOmniUrl)) {
                                invalidUrlWarning = true
                                return@Button
                            }
                            if (!isValidOmniRouterModelId(normalizedOmniModel)) {
                                invalidModelWarning = true
                                return@Button
                            }
                        }

                        AiProvider.GEMINI -> Unit
                    }

                    if (neuralEnabled) {
                        if (!isValidNeuralMemoryBaseUrl(neuralBaseUrl)) {
                            invalidNeuralUrlWarning = true
                            return@Button
                        }
                        val candidateBrain = neuralBrainId.trim().ifBlank { DEFAULT_NEURAL_MEMORY_BRAIN_ID }
                        if (!isValidNeuralBrainId(candidateBrain)) {
                            invalidNeuralBrainWarning = true
                            return@Button
                        }
                    }

                    val safeOmniUrl = normalizeOmniRouterBaseUrl(candidateOmniUrl) ?: DEFAULT_OMNIROUTER_BASE_URL
                    val safeNeuralUrl = normalizeNeuralMemoryBaseUrl(neuralBaseUrl).orEmpty()
                    val safeBrainId = neuralBrainId.trim().ifBlank { DEFAULT_NEURAL_MEMORY_BRAIN_ID }
                    val updatedNeuralConfig = NeuralMemoryConfig(
                        enabled = neuralEnabled && safeNeuralUrl.isNotEmpty(),
                        baseUrl = safeNeuralUrl,
                        apiKey = neuralApiKey,
                        brainId = safeBrainId,
                        recallDepth = neuralDepth,
                        maxTokens = neuralMemoryConfig.resolvedMaxTokens(),
                        autoRecall = neuralAutoRecall,
                        autoEncode = neuralAutoEncode,
                    )
                    onSavePreferences(
                        defaultPersona,
                        customInstructions,
                        selectedProvider,
                        openRouterApiKey,
                        normalizedOpenRouterModel,
                        omniRouterApiKey,
                        safeOmniUrl,
                        normalizedOmniModel,
                        updatedNeuralConfig,
                    )
                    onResetProviderKeyTestState()
                    onResetNeuralMemoryHealthState()
                    onDismiss()
                },
                enabled = !isSaving,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_settings_button"),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_save))
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (!local) OutlinedButton(
                onClick = {
                    onResetProviderKeyTestState()
                    onResetNeuralMemoryHealthState()
                    onDismiss()
                    onSignOut()
                },
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sign_out_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.action_sign_out))
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
