package com.example.ui.chat

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import java.util.Locale
import kotlin.math.max
import kotlin.math.sin

@Composable
internal fun VoiceRecordingStrip(
    elapsedSeconds: Int,
    amplitudes: List<Float>,
    onCancel: () -> Unit,
    onStopAndTranscribe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val errorColor = MaterialTheme.colorScheme.error
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.outlineVariant

    val pulseTransition = rememberInfiniteTransition(label = "voice_rec_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "rec_dot_pulse",
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = errorColor.copy(alpha = 0.09f),
        border = BorderStroke(1.25.dp, errorColor.copy(alpha = 0.35f + 0.35f * pulse)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("voice_recording_strip"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("cancel_recording_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_cancel_recording),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier.size(14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .scale(0.85f + 0.35f * pulse)
                                .alpha(0.22f + 0.28f * pulse)
                                .clip(CircleShape)
                                .background(errorColor),
                        )
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(errorColor),
                        )
                    }

                    Text(
                        text = stringResource(R.string.voice_recording_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = errorColor,
                        fontWeight = FontWeight.SemiBold,
                    )

                    Text(
                        text = formatRecordingTimer(elapsedSeconds),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("voice_recording_timer"),
                    )
                }

                // Live responsive waveform bars adapting dynamically to DrawScope size
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp),
                ) {
                    val barCount = max(12, amplitudes.size)
                    val gap = 4.dp.toPx()
                    val totalGap = gap * (barCount - 1)
                    val barWidth = ((size.width - totalGap) / barCount).coerceIn(2.5.dp.toPx(), 6.dp.toPx())
                    val totalBarsWidth = barWidth * barCount + totalGap
                    val startX = ((size.width - totalBarsWidth) / 2f).coerceAtLeast(0f)
                    val centerY = size.height / 2f
                    val minHeight = 4.dp.toPx()
                    val maxHeight = size.height

                    for (i in 0 until barCount) {
                        val amp = amplitudes.getOrElse(i) { 0f }.coerceIn(0f, 1f)
                        val idleRipple = 0.08f + 0.07f * ((sin((i * 0.55f) + (pulse * 3.14f)) + 1f) * 0.5f)
                        val level = max(amp, idleRipple).coerceIn(0f, 1f)
                        val barHeight = minHeight + (maxHeight - minHeight) * level
                        val x = startX + i * (barWidth + gap)
                        val topY = centerY - barHeight / 2f

                        drawRoundRect(
                            color = if (amp > 0.12f) errorColor else trackColor.copy(alpha = 0.75f),
                            topLeft = Offset(x, topY),
                            size = Size(barWidth, barHeight),
                            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                        )
                    }
                }
            }

            FilledIconButton(
                onClick = onStopAndTranscribe,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = primaryColor,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("stop_recording_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.action_stop_recording),
                )
            }
        }
    }
}

@Composable
internal fun VoiceTranscribingStrip(
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = primaryColor.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("voice_transcribing_strip"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier.size(28.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.2.dp,
                    color = primaryColor,
                )
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = primaryColor,
                    modifier = Modifier.size(14.dp),
                )
            }

            Text(
                text = stringResource(R.string.voice_transcribing_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("cancel_transcription_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_cancel),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun formatRecordingTimer(totalSeconds: Int): String {
    val mins = totalSeconds / 60
    val secs = totalSeconds % 60
    return String.format(Locale.US, "%d:%02d", mins, secs)
}
