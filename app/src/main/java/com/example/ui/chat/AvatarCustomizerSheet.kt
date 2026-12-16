package com.example.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PhotoCameraFront
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AvatarAccessory
import com.example.model.AvatarBackdrop
import com.example.model.AvatarExpression
import com.example.model.AvatarEyeColor
import com.example.model.AvatarFrameShape
import com.example.model.AvatarHairColor
import com.example.model.AvatarHairStyle
import com.example.model.AvatarLightingGrade
import com.example.model.AvatarMode
import com.example.model.AvatarOutfitColor
import com.example.model.AvatarRingStyle
import com.example.model.AvatarSkinTone
import com.example.model.ChatAvatarConfig
import com.example.model.DefaultAvatarQuickPresets
import com.example.model.MAX_AVATAR_DISPLAY_NAME_CHARS
import com.example.model.StudioPortraitPreset

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AvatarCustomizerBottomSheet(
    currentConfig: ChatAvatarConfig,
    personaAccent: Color,
    onSaveConfig: (ChatAvatarConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember(currentConfig) { mutableStateOf(currentConfig) }
    var previewSpeaking by remember { mutableStateOf(false) }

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Face,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.avatar_studio_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.avatar_studio_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("avatar_studio_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                    )
                }
            }

            // Live Hero Preview Stage
            Surface(
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    personaAccent.copy(alpha = 0.14f),
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                ),
                            ),
                        )
                        .padding(vertical = 18.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HumanChatAvatar(
                        config = draft,
                        personaAccent = personaAccent,
                        size = 108.dp,
                        isStreaming = previewSpeaking,
                        contentDescription = "Live avatar preview",
                        modifier = Modifier.testTag("avatar_live_preview"),
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = draft.resolvedDisplayName(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (draft.mode == AvatarMode.STUDIO_PORTRAIT) {
                                "${draft.studioPortrait.label} · ${draft.lightingGrade.label}"
                            } else {
                                "${draft.hairStyle.label} · ${draft.expression.label}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = previewSpeaking,
                            onClick = { previewSpeaking = !previewSpeaking },
                            label = { Text(stringResource(R.string.avatar_preview_speaking)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("avatar_preview_speaking_chip"),
                        )
                        FilledTonalButton(
                            onClick = {
                                draft = ChatAvatarConfig.randomizedCustom(currentName = draft.displayName)
                            },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .testTag("avatar_randomize_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Casino,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.avatar_randomize))
                        }
                    }
                }
            }

            // Quick Looks strip
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.avatar_quick_looks_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(DefaultAvatarQuickPresets, key = { it.id }) { preset ->
                        val selected = draft.mode == preset.config.mode &&
                            draft.studioPortrait == preset.config.studioPortrait &&
                            draft.hairStyle == preset.config.hairStyle &&
                            draft.skinTone == preset.config.skinTone
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            },
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { draft = preset.config }
                                .testTag("avatar_preset_${preset.id}"),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                HumanChatAvatar(
                                    config = preset.config,
                                    personaAccent = personaAccent,
                                    size = 44.dp,
                                    showStatusBadge = false,
                                )
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            // Mode selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.avatar_mode_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilterChip(
                        selected = draft.mode == AvatarMode.STUDIO_PORTRAIT,
                        onClick = { draft = draft.copy(mode = AvatarMode.STUDIO_PORTRAIT) },
                        label = {
                            Text(
                                text = AvatarMode.STUDIO_PORTRAIT.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.PhotoCameraFront,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("avatar_mode_studio_chip"),
                    )
                    FilterChip(
                        selected = draft.mode == AvatarMode.CUSTOM_HUMAN,
                        onClick = { draft = draft.copy(mode = AvatarMode.CUSTOM_HUMAN) },
                        label = {
                            Text(
                                text = AvatarMode.CUSTOM_HUMAN.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Brush,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("avatar_mode_custom_chip"),
                    )
                }
            }

            // Display Name input
            OutlinedTextField(
                value = draft.displayName,
                onValueChange = { input ->
                    if (input.length <= MAX_AVATAR_DISPLAY_NAME_CHARS) {
                        draft = draft.copy(displayName = input)
                    }
                },
                label = { Text(stringResource(R.string.avatar_name_label)) },
                placeholder = { Text("GrokBot, Nova, Atlas…") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("avatar_display_name_input"),
            )

            // Mode-specific Appearance Options
            if (draft.mode == AvatarMode.STUDIO_PORTRAIT) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.avatar_portrait_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StudioPortraitPreset.entries.forEach { preset ->
                            val selected = draft.studioPortrait == preset
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable { draft = draft.copy(studioPortrait = preset) }
                                    .testTag("avatar_studio_${preset.name.lowercase()}"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    HumanChatAvatar(
                                        config = draft.copy(
                                            mode = AvatarMode.STUDIO_PORTRAIT,
                                            studioPortrait = preset,
                                        ),
                                        personaAccent = personaAccent,
                                        size = 52.dp,
                                        showStatusBadge = false,
                                    )
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.avatar_lighting_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AvatarLightingGrade.entries.forEach { grade ->
                            FilterChip(
                                selected = draft.lightingGrade == grade,
                                onClick = { draft = draft.copy(lightingGrade = grade) },
                                label = { Text(grade.label) },
                            )
                        }
                    }
                }
            } else {
                // Custom Human Appearance Designer
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SwatchPickerSection(
                        title = stringResource(R.string.avatar_skin_tone_label),
                        items = AvatarSkinTone.entries,
                        selectedItem = draft.skinTone,
                        colorOf = { Color(it.baseHex) },
                        labelOf = { it.label },
                        onSelect = { draft = draft.copy(skinTone = it) },
                    )

                    ChipPickerSection(
                        title = stringResource(R.string.avatar_hairstyle_label),
                        items = AvatarHairStyle.entries,
                        selectedItem = draft.hairStyle,
                        labelOf = { it.label },
                        onSelect = { draft = draft.copy(hairStyle = it) },
                    )

                    SwatchPickerSection(
                        title = stringResource(R.string.avatar_hair_color_label),
                        items = AvatarHairColor.entries,
                        selectedItem = draft.hairColor,
                        colorOf = { Color(it.primaryHex) },
                        labelOf = { it.label },
                        onSelect = { draft = draft.copy(hairColor = it) },
                    )

                    SwatchPickerSection(
                        title = stringResource(R.string.avatar_eye_color_label),
                        items = AvatarEyeColor.entries,
                        selectedItem = draft.eyeColor,
                        colorOf = { Color(it.irisHex) },
                        labelOf = { it.label },
                        onSelect = { draft = draft.copy(eyeColor = it) },
                    )

                    ChipPickerSection(
                        title = stringResource(R.string.avatar_expression_label),
                        items = AvatarExpression.entries,
                        selectedItem = draft.expression,
                        labelOf = { it.label },
                        onSelect = { draft = draft.copy(expression = it) },
                    )

                    ChipPickerSection(
                        title = stringResource(R.string.avatar_accessory_label),
                        items = AvatarAccessory.entries,
                        selectedItem = draft.accessory,
                        labelOf = { it.label },
                        onSelect = { draft = draft.copy(accessory = it) },
                    )

                    SwatchPickerSection(
                        title = stringResource(R.string.avatar_outfit_label),
                        items = AvatarOutfitColor.entries,
                        selectedItem = draft.outfitColor,
                        colorOf = { Color(it.primaryHex) },
                        labelOf = { it.label },
                        onSelect = { draft = draft.copy(outfitColor = it) },
                    )

                    SwatchPickerSection(
                        title = stringResource(R.string.avatar_backdrop_label),
                        items = AvatarBackdrop.entries,
                        selectedItem = draft.backdrop,
                        colorOf = { Color(it.startHex) },
                        labelOf = { it.label },
                        onSelect = { draft = draft.copy(backdrop = it) },
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Design & Frame Options (shared across Studio Portrait & Custom Designer)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        text = stringResource(R.string.avatar_design_section_label),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                ChipPickerSection(
                    title = stringResource(R.string.avatar_frame_shape_label),
                    items = AvatarFrameShape.entries,
                    selectedItem = draft.frameShape,
                    labelOf = { it.label },
                    onSelect = { draft = draft.copy(frameShape = it) },
                )

                ChipPickerSection(
                    title = stringResource(R.string.avatar_ring_style_label),
                    items = AvatarRingStyle.entries,
                    selectedItem = draft.ringStyle,
                    labelOf = { it.label },
                    onSelect = { draft = draft.copy(ringStyle = it) },
                )

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.avatar_status_dot_label),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.avatar_status_dot_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = draft.showStatusDot,
                            onCheckedChange = { draft = draft.copy(showStatusDot = it) },
                            modifier = Modifier.testTag("avatar_status_dot_switch"),
                        )
                    }
                }
            }

            // Bottom Save & Reset buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { draft = ChatAvatarConfig() },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("avatar_reset_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.avatar_reset_action))
                }

                Button(
                    onClick = {
                        onSaveConfig(draft.copy(displayName = draft.resolvedDisplayName()))
                        onDismiss()
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("avatar_save_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.avatar_save_action))
                }
            }
        }
    }
}

@Composable
private fun <T> SwatchPickerSection(
    title: String,
    items: List<T>,
    selectedItem: T,
    colorOf: (T) -> Color,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items) { item ->
                val selected = item == selectedItem
                val swatchColor = colorOf(item)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(item) }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = CircleShape,
                            ),
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected ${labelOf(item)}",
                                tint = if (swatchColor.red * 0.299f + swatchColor.green * 0.587f + swatchColor.blue * 0.114f > 0.65f) {
                                    Color.Black
                                } else {
                                    Color.White
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Text(
                        text = labelOf(item),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipPickerSection(
    title: String,
    items: List<T>,
    selectedItem: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items.forEach { item ->
                FilterChip(
                    selected = item == selectedItem,
                    onClick = { onSelect(item) },
                    label = { Text(labelOf(item)) },
                )
            }
        }
    }
}
