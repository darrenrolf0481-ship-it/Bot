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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.NeuralMemoryConfig
import com.example.core.NeuralMemoryDepth
import com.example.core.NeuralMemoryType
import com.example.data.NeuralMemoryBrainStats
import com.example.data.NeuralMemoryQueryResult
import java.util.Locale

private enum class NeuralBrainTab(val label: String) {
    LAST_RECALL("Last Recall"),
    QUERY("Query Brain"),
    ENCODE("Encode"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NeuralMemoryConfigCard(
    enabled: Boolean,
    baseUrl: String,
    brainId: String,
    apiKey: String,
    recallDepth: NeuralMemoryDepth,
    autoRecall: Boolean,
    autoEncode: Boolean,
    hasEnvironmentKey: Boolean,
    invalidUrlWarning: Boolean,
    invalidBrainIdWarning: Boolean,
    healthTestState: ProviderKeyTestState,
    onEnabledChange: (Boolean) -> Unit,
    onBaseUrlChange: (String) -> Unit,
    onBrainIdChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onRecallDepthChange: (NeuralMemoryDepth) -> Unit,
    onAutoRecallChange: (Boolean) -> Unit,
    onAutoEncodeChange: (Boolean) -> Unit,
    onTestConnection: () -> Unit,
    onClearKey: () -> Unit,
    onOpenBrainSheet: (() -> Unit)?,
) {
    var revealKey by remember { mutableStateOf(false) }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            1.dp,
            if (invalidUrlWarning || invalidBrainIdWarning) {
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_neural_memory_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.settings_neural_memory_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = onEnabledChange,
                    modifier = Modifier.testTag("neural_memory_enable_switch"),
                )
            }

            AnimatedVisibility(visible = enabled) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (hasEnvironmentKey && apiKey.isBlank()) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Using NEURAL_MEMORY_API_KEY from Secrets panel (enter a key below to override).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = onBaseUrlChange,
                        label = { Text(stringResource(R.string.settings_neural_memory_url_label)) },
                        placeholder = { Text(stringResource(R.string.settings_neural_memory_url_hint)) },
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
                            { Text("Enter a valid public HTTPS nmem serve URL (e.g., https://nmem.example.com:8000).") }
                        } else {
                            { Text("Calls /health, /brain/{id}/stats, /memory/query, and /memory/encode.") }
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("neural_memory_url_input"),
                    )

                    OutlinedTextField(
                        value = brainId,
                        onValueChange = onBrainIdChange,
                        label = { Text(stringResource(R.string.settings_neural_memory_brain_label)) },
                        placeholder = { Text("default") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        singleLine = true,
                        isError = invalidBrainIdWarning,
                        supportingText = if (invalidBrainIdWarning) {
                            { Text("Brain ID can only contain letters, digits, '.', '_', or '-'.") }
                        } else {
                            null
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("neural_memory_brain_input"),
                    )

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = onApiKeyChange,
                        label = { Text(stringResource(R.string.settings_neural_memory_key_label)) },
                        placeholder = { Text(stringResource(R.string.settings_neural_memory_key_hint)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { revealKey = !revealKey },
                                modifier = Modifier.testTag("toggle_neural_memory_key_visibility"),
                            ) {
                                Icon(
                                    imageVector = if (revealKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (revealKey) "Hide NeuralMemory API key" else "Show NeuralMemory API key",
                                )
                            }
                        },
                        visualTransformation = if (revealKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("neural_memory_key_input"),
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.settings_neural_memory_depth_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            NeuralMemoryDepth.entries.forEach { depth ->
                                val selected = depth == recallDepth
                                FilterChip(
                                    selected = selected,
                                    onClick = { onRecallDepthChange(depth) },
                                    label = { Text(depth.label) },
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
                                    modifier = Modifier.testTag("neural_depth_${depth.level}"),
                                )
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = autoRecall,
                            onClick = { onAutoRecallChange(!autoRecall) },
                            label = { Text("Auto Recall") },
                            leadingIcon = if (autoRecall) {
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
                            modifier = Modifier.testTag("neural_memory_auto_recall_chip"),
                        )
                        FilterChip(
                            selected = autoEncode,
                            onClick = { onAutoEncodeChange(!autoEncode) },
                            label = { Text("Auto Encode") },
                            leadingIcon = if (autoEncode) {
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
                            modifier = Modifier.testTag("neural_memory_auto_encode_chip"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = onTestConnection,
                            enabled = baseUrl.isNotBlank() && healthTestState !is ProviderKeyTestState.Testing,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.testTag("test_neural_memory_button"),
                        ) {
                            if (healthTestState is ProviderKeyTestState.Testing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Testing…")
                            } else {
                                Text(stringResource(R.string.action_test_neural_memory))
                            }
                        }

                        if (apiKey.isNotEmpty()) {
                            TextButton(
                                onClick = onClearKey,
                                modifier = Modifier.testTag("clear_neural_memory_key_button"),
                            ) {
                                Text(stringResource(R.string.action_clear_key))
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        if (onOpenBrainSheet != null) {
                            TextButton(
                                onClick = onOpenBrainSheet,
                                modifier = Modifier.testTag("open_neural_brain_from_settings"),
                            ) {
                                Text("Brain")
                            }
                        }
                    }

                    when (healthTestState) {
                        is ProviderKeyTestState.Verified -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.testTag("neural_memory_health_verified"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = healthTestState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        is ProviderKeyTestState.Failed -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.testTag("neural_memory_health_failed"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = healthTestState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }

                        ProviderKeyTestState.Idle, ProviderKeyTestState.Testing -> Unit
                    }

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
                            text = "Optional key is encrypted locally via Android Keystore and sent over HTTPS only.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NeuralMemoryBrainBottomSheet(
    config: NeuralMemoryConfig,
    brainStats: NeuralMemoryBrainStats?,
    isLoadingStats: Boolean,
    lastRecallResult: NeuralMemoryQueryResult?,
    queryResult: NeuralMemoryQueryResult?,
    isQuerying: Boolean,
    isEncoding: Boolean,
    statusMessage: String?,
    onRefreshStats: () -> Unit,
    onQuery: (query: String, depth: NeuralMemoryDepth) -> Unit,
    onEncode: (content: String, type: NeuralMemoryType, tags: String) -> Unit,
    onInsertIntoPrompt: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableStateOf(NeuralBrainTab.LAST_RECALL) }
    var queryInput by remember { mutableStateOf("") }
    var queryDepth by remember(config.recallDepth) { mutableStateOf(config.recallDepth) }
    var encodeContent by remember { mutableStateOf("") }
    var encodeType by remember { mutableStateOf(NeuralMemoryType.FACT) }
    var encodeTags by remember { mutableStateOf("") }

    LaunchedEffect(config.normalizedBaseUrl, config.brainId) {
        if (config.isConfiguredAndEnabled && brainStats == null) {
            onRefreshStats()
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
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.neural_brain_sheet_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Brain: ${config.resolvedBrainId()} • ${config.normalizedBaseUrl ?: "Unconfigured"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row {
                    IconButton(
                        onClick = onRefreshStats,
                        enabled = !isLoadingStats,
                        modifier = Modifier.testTag("neural_brain_refresh_stats_button"),
                    ) {
                        if (isLoadingStats) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh brain stats",
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            onDismiss()
                            onOpenSettings()
                        },
                        modifier = Modifier.testTag("neural_brain_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Configure NeuralMemory",
                        )
                    }
                }
            }

            // Live Graph Metrics Strip (Neurons / Synapses / Fibers)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NeuralMetricTile(
                    label = "Neurons",
                    value = brainStats?.neuronCount?.toString() ?: "—",
                    modifier = Modifier.weight(1f),
                )
                NeuralMetricTile(
                    label = "Synapses",
                    value = brainStats?.synapseCount?.toString() ?: "—",
                    modifier = Modifier.weight(1f),
                )
                NeuralMetricTile(
                    label = "Fibers",
                    value = brainStats?.fiberCount?.toString() ?: "—",
                    modifier = Modifier.weight(1f),
                )
            }

            // Tab selector
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                NeuralBrainTab.entries.forEach { tab ->
                    val active = tab == selectedTab
                    FilterChip(
                        selected = active,
                        onClick = { selectedTab = tab },
                        label = { Text(tab.label) },
                        leadingIcon = if (active) {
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
                        modifier = Modifier.testTag("neural_brain_tab_${tab.name.lowercase()}"),
                    )
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when (selectedTab) {
                NeuralBrainTab.LAST_RECALL -> {
                    if (lastRecallResult == null || lastRecallResult.isEmpty) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "No spreading activation yet in this thread",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Send a message with Auto Recall enabled, or switch to Query Brain to traverse your neural graph directly.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        NeuralRecallResultCard(
                            result = lastRecallResult,
                            onInsertIntoPrompt = { text ->
                                onInsertIntoPrompt(text)
                                onDismiss()
                            },
                        )
                    }
                }

                NeuralBrainTab.QUERY -> {
                    OutlinedTextField(
                        value = queryInput,
                        onValueChange = { queryInput = it },
                        placeholder = { Text(stringResource(R.string.neural_brain_query_hint)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("neural_brain_query_input"),
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NeuralMemoryDepth.entries.forEach { depth ->
                            val active = depth == queryDepth
                            FilterChip(
                                selected = active,
                                onClick = { queryDepth = depth },
                                label = { Text(depth.label) },
                                modifier = Modifier.testTag("neural_query_depth_${depth.level}"),
                            )
                        }
                    }

                    Button(
                        onClick = { onQuery(queryInput, queryDepth) },
                        enabled = queryInput.isNotBlank() && !isQuerying,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("neural_brain_query_button"),
                    ) {
                        if (isQuerying) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Activating…")
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.neural_brain_query_action))
                        }
                    }

                    if (queryResult != null && !queryResult.isEmpty) {
                        NeuralRecallResultCard(
                            result = queryResult,
                            onInsertIntoPrompt = { text ->
                                onInsertIntoPrompt(text)
                                onDismiss()
                            },
                        )
                    }
                }

                NeuralBrainTab.ENCODE -> {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NeuralMemoryType.entries.forEach { type ->
                            val selected = type == encodeType
                            FilterChip(
                                selected = selected,
                                onClick = { encodeType = type },
                                label = { Text(type.label) },
                                modifier = Modifier.testTag("neural_encode_type_${type.apiValue}"),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = encodeContent,
                        onValueChange = { if (it.length <= 4000) encodeContent = it },
                        placeholder = { Text(stringResource(R.string.neural_brain_encode_hint)) },
                        minLines = 3,
                        maxLines = 6,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("neural_brain_encode_input"),
                    )

                    OutlinedTextField(
                        value = encodeTags,
                        onValueChange = { encodeTags = it },
                        placeholder = { Text(stringResource(R.string.neural_brain_tags_hint)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("neural_brain_tags_input"),
                    )

                    Button(
                        onClick = {
                            val clean = encodeContent.trim()
                            if (clean.isNotEmpty()) {
                                onEncode(clean, encodeType, encodeTags)
                                encodeContent = ""
                                encodeTags = ""
                            }
                        },
                        enabled = encodeContent.isNotBlank() && !isEncoding,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("neural_brain_encode_button"),
                    ) {
                        if (isEncoding) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Encoding…")
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.neural_brain_encode_action))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun NeuralMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NeuralRecallResultCard(
    result: NeuralMemoryQueryResult,
    onInsertIntoPrompt: (String) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                NeuralBadgePill(text = result.depth.label)
                NeuralBadgePill(text = "${result.neuronsActivated} neurons")
                if (result.confidence != null) {
                    NeuralBadgePill(
                        text = String.format(
                            Locale.US,
                            "%.0f%% conf",
                            (result.confidence * 100.0).coerceIn(0.0, 100.0),
                        ),
                    )
                }
                if (result.latencyMs != null) {
                    NeuralBadgePill(text = String.format(Locale.US, "%.1f ms", result.latencyMs))
                }
            }

            val displayBody = result.effectiveMemoryText
            if (displayBody.isNotBlank()) {
                Text(
                    text = displayBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (result.fibersMatched.isNotEmpty()) {
                Text(
                    text = "Fibers matched: ${result.fibersMatched.take(5).joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (displayBody.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = { onInsertIntoPrompt("[NeuralMemory Recall]\n$displayBody") },
                        modifier = Modifier.testTag("neural_use_in_prompt_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Input,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.neural_brain_insert_prompt))
                    }
                }
            }
        }
    }
}

@Composable
private fun NeuralBadgePill(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}
