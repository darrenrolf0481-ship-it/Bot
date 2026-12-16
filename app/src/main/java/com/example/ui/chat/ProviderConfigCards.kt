package com.example.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.OmniRouterEndpointPresets
import com.example.core.OmniRouterPresetModels
import com.example.core.OpenRouterPresetModels
import com.example.core.RouterModelPreset

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OpenRouterConfigCard(
    apiKey: String,
    modelId: String,
    hasEnvironmentKey: Boolean,
    hasAnyKey: Boolean,
    missingKeyWarning: Boolean,
    invalidModelWarning: Boolean,
    testState: ProviderKeyTestState,
    liveFreeModels: List<RouterModelPreset>,
    isLoadingFreeModels: Boolean,
    freeModelsStatus: String?,
    onApiKeyChange: (String) -> Unit,
    onModelIdChange: (String) -> Unit,
    onTestKey: () -> Unit,
    onClearKey: () -> Unit,
    onRefreshFreeModels: () -> Unit,
) {
    var revealApiKey by remember { mutableStateOf(false) }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            1.dp,
            if (missingKeyWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (hasEnvironmentKey && apiKey.isBlank()) {
                EnvironmentKeyNotice("Using OpenRouter key from Secrets panel (enter a key below to override).")
            }

            OutlinedTextField(
                value = apiKey,
                onValueChange = onApiKeyChange,
                label = { Text(stringResource(R.string.settings_openrouter_key_label)) },
                placeholder = { Text(stringResource(R.string.settings_openrouter_key_hint)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = { revealApiKey = !revealApiKey },
                        modifier = Modifier.testTag("toggle_openrouter_key_visibility"),
                    ) {
                        Icon(
                            imageVector = if (revealApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (revealApiKey) "Hide OpenRouter API key" else "Show OpenRouter API key",
                        )
                    }
                },
                visualTransformation = if (revealApiKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                singleLine = true,
                isError = missingKeyWarning,
                supportingText = if (missingKeyWarning) {
                    { Text("Enter an OpenRouter API key or switch back to Built-in Gemini.") }
                } else {
                    null
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("openrouter_api_key_input"),
            )

            KeyVerificationActions(
                canTest = hasAnyKey,
                hasLocalKey = apiKey.isNotEmpty(),
                testState = testState,
                testButtonTag = "test_openrouter_key_button",
                clearButtonTag = "clear_openrouter_key_button",
                verifiedTag = "openrouter_key_verified_status",
                errorTag = "openrouter_key_error_status",
                onTest = onTestKey,
                onClear = onClearKey,
            )

            val freePresets = remember(liveFreeModels) {
                if (liveFreeModels.isNotEmpty()) {
                    liveFreeModels
                } else {
                    OpenRouterPresetModels.filter { it.isFree }
                }
            }
            val standardPresets = remember { OpenRouterPresetModels.filterNot { it.isFree } }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_openrouter_model_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                ModelPresetGroup(
                    heading = "Free Models",
                    isFreeGroup = true,
                    presets = freePresets,
                    selectedModelId = modelId,
                    tagPrefix = "openrouter_free_preset_",
                    onSelectModel = onModelIdChange,
                    headerTrailing = {
                        TextButton(
                            onClick = onRefreshFreeModels,
                            enabled = !isLoadingFreeModels,
                            modifier = Modifier.testTag("refresh_openrouter_free_models_button"),
                        ) {
                            if (isLoadingFreeModels) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Refreshing…", style = MaterialTheme.typography.labelSmall)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Refresh live", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    },
                )

                if (!freeModelsStatus.isNullOrBlank()) {
                    Text(
                        text = freeModelsStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.testTag("openrouter_free_models_status"),
                    )
                }

                ModelPresetGroup(
                    heading = "Standard Models",
                    isFreeGroup = false,
                    presets = standardPresets,
                    selectedModelId = modelId,
                    tagPrefix = "openrouter_preset_",
                    onSelectModel = onModelIdChange,
                )

                OutlinedTextField(
                    value = modelId,
                    onValueChange = onModelIdChange,
                    placeholder = { Text(stringResource(R.string.settings_openrouter_model_hint)) },
                    singleLine = true,
                    isError = invalidModelWarning,
                    supportingText = if (invalidModelWarning) {
                        { Text("Use a valid OpenRouter model ID (e.g., openrouter/free or x-ai/grok-3-mini).") }
                    } else {
                        null
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("openrouter_model_input"),
                )
            }

            KeystoreEncryptionFooter()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OmniRouterConfigCard(
    apiKey: String,
    baseUrl: String,
    modelId: String,
    hasEnvironmentKey: Boolean,
    hasAnyKey: Boolean,
    missingKeyWarning: Boolean,
    invalidUrlWarning: Boolean,
    invalidModelWarning: Boolean,
    testState: ProviderKeyTestState,
    onApiKeyChange: (String) -> Unit,
    onBaseUrlChange: (String) -> Unit,
    onModelIdChange: (String) -> Unit,
    onTestKey: () -> Unit,
    onClearKey: () -> Unit,
) {
    var revealApiKey by remember { mutableStateOf(false) }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            1.dp,
            if (missingKeyWarning || invalidUrlWarning) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (hasEnvironmentKey && apiKey.isBlank()) {
                EnvironmentKeyNotice("Using OmniRouter key from Secrets panel (enter a key below to override).")
            }

            OutlinedTextField(
                value = apiKey,
                onValueChange = onApiKeyChange,
                label = { Text(stringResource(R.string.settings_omnirouter_key_label)) },
                placeholder = { Text(stringResource(R.string.settings_omnirouter_key_hint)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = { revealApiKey = !revealApiKey },
                        modifier = Modifier.testTag("toggle_omnirouter_key_visibility"),
                    ) {
                        Icon(
                            imageVector = if (revealApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (revealApiKey) "Hide OmniRouter API key" else "Show OmniRouter API key",
                        )
                    }
                },
                visualTransformation = if (revealApiKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                singleLine = true,
                isError = missingKeyWarning,
                supportingText = if (missingKeyWarning) {
                    { Text("Enter an OmniRouter API key or switch back to Built-in Gemini.") }
                } else {
                    null
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("omnirouter_api_key_input"),
            )

            KeyVerificationActions(
                canTest = hasAnyKey,
                hasLocalKey = apiKey.isNotEmpty(),
                testState = testState,
                testButtonTag = "test_omnirouter_key_button",
                clearButtonTag = "clear_omnirouter_key_button",
                verifiedTag = "omnirouter_key_verified_status",
                errorTag = "omnirouter_key_error_status",
                onTest = onTestKey,
                onClear = onClearKey,
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.settings_omnirouter_endpoint_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OmniRouterEndpointPresets.forEach { preset ->
                        val active = baseUrl.trim().trimEnd('/').equals(preset.baseUrl, ignoreCase = true)
                        FilterChip(
                            selected = active,
                            onClick = { onBaseUrlChange(preset.baseUrl) },
                            label = { Text(preset.label) },
                            modifier = Modifier.testTag(
                                "omnirouter_endpoint_${preset.label.lowercase().replace(".", "_")}",
                            ),
                        )
                    }
                }
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = onBaseUrlChange,
                    placeholder = { Text(stringResource(R.string.settings_omnirouter_endpoint_hint)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    singleLine = true,
                    isError = invalidUrlWarning,
                    supportingText = if (invalidUrlWarning) {
                        { Text("Use a valid public HTTPS Base URL (e.g., https://omnirouter.app/api/v1).") }
                    } else {
                        null
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("omnirouter_base_url_input"),
                )
            }

            val omniFreePresets = remember { OmniRouterPresetModels.filter { it.isFree } }
            val omniStandardPresets = remember { OmniRouterPresetModels.filterNot { it.isFree } }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_omnirouter_model_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                ModelPresetGroup(
                    heading = "Free & Auto-Routed Models",
                    isFreeGroup = true,
                    presets = omniFreePresets,
                    selectedModelId = modelId,
                    tagPrefix = "omnirouter_free_preset_",
                    onSelectModel = onModelIdChange,
                )

                ModelPresetGroup(
                    heading = "Standard Models",
                    isFreeGroup = false,
                    presets = omniStandardPresets,
                    selectedModelId = modelId,
                    tagPrefix = "omnirouter_preset_",
                    onSelectModel = onModelIdChange,
                )

                OutlinedTextField(
                    value = modelId,
                    onValueChange = onModelIdChange,
                    placeholder = { Text(stringResource(R.string.settings_omnirouter_model_hint)) },
                    singleLine = true,
                    isError = invalidModelWarning,
                    supportingText = if (invalidModelWarning) {
                        { Text("Use a valid OmniRouter model ID (e.g., auto/best-free or gpt-4o-mini).") }
                    } else {
                        null
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("omnirouter_model_input"),
                )
            }

            KeystoreEncryptionFooter()
        }
    }
}

@Composable
private fun EnvironmentKeyNotice(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
        )
    }
}

@Composable
private fun KeyVerificationActions(
    canTest: Boolean,
    hasLocalKey: Boolean,
    testState: ProviderKeyTestState,
    testButtonTag: String,
    clearButtonTag: String,
    verifiedTag: String,
    errorTag: String,
    onTest: () -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onTest,
                enabled = canTest && testState !is ProviderKeyTestState.Testing,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.testTag(testButtonTag),
            ) {
                if (testState is ProviderKeyTestState.Testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Testing…")
                } else {
                    Text(stringResource(R.string.action_test_key))
                }
            }

            if (hasLocalKey) {
                TextButton(
                    onClick = onClear,
                    modifier = Modifier.testTag(clearButtonTag),
                ) {
                    Text(stringResource(R.string.action_clear_key))
                }
            }
        }

        when (testState) {
            is ProviderKeyTestState.Verified -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag(verifiedTag),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = testState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            is ProviderKeyTestState.Failed -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag(errorTag),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = testState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            else -> Unit
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelPresetGroup(
    heading: String,
    isFreeGroup: Boolean,
    presets: List<RouterModelPreset>,
    selectedModelId: String,
    tagPrefix: String,
    onSelectModel: (String) -> Unit,
    headerTrailing: (@Composable () -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (isFreeGroup) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = heading,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isFreeGroup) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            if (headerTrailing != null) {
                headerTrailing()
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            presets.forEach { preset ->
                val active = selectedModelId.trim().equals(preset.id, ignoreCase = true)
                FilterChip(
                    selected = active,
                    onClick = { onSelectModel(preset.id) },
                    label = { Text(preset.label) },
                    modifier = Modifier.testTag(
                        "$tagPrefix${preset.label.lowercase().replace(" ", "_")}",
                    ),
                )
            }
        }
    }
}

@Composable
private fun KeystoreEncryptionFooter() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = "Encrypted on this device with Android Keystore and never stored in cloud history.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
