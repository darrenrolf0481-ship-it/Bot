package com.example.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay

private sealed interface MarkdownBlock {
    data class Paragraph(val lines: List<String>) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
}

private fun parseMarkdownBlocks(raw: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val lines = raw.lines()
    var index = 0
    val paragraphBuffer = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(paragraphBuffer.toList()))
            paragraphBuffer.clear()
        }
    }

    while (index < lines.size) {
        val line = lines[index]
        if (line.trimStart().startsWith("```")) {
            flushParagraph()
            val lang = line.trimStart().removePrefix("```").trim()
            index++
            val codeLines = mutableListOf<String>()
            while (index < lines.size && !lines[index].trimStart().startsWith("```")) {
                codeLines.add(lines[index])
                index++
            }
            blocks.add(MarkdownBlock.CodeBlock(lang.ifBlank { "code" }, codeLines.joinToString("\n")))
            if (index < lines.size) index++
        } else {
            paragraphBuffer.add(line)
            index++
        }
    }
    flushParagraph()
    return blocks
}

@Composable
fun MarkdownContent(
    text: String,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(text) { parseMarkdownBlocks(text) }
    val codeBackground = MaterialTheme.colorScheme.surfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.CodeBlock -> CodeFenceCard(
                    language = block.language,
                    code = block.code,
                )

                is MarkdownBlock.Paragraph -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        block.lines.forEach { rawLine ->
                            val trimmed = rawLine.trim()
                            if (trimmed.isEmpty()) return@forEach
                            when {
                                trimmed.startsWith("### ") -> Text(
                                    text = formatInlineMarkdown(
                                        trimmed.removePrefix("### "),
                                        codeBackground,
                                        primaryColor,
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = textColor,
                                    modifier = Modifier.padding(top = 4.dp),
                                )

                                trimmed.startsWith("## ") -> Text(
                                    text = formatInlineMarkdown(
                                        trimmed.removePrefix("## "),
                                        codeBackground,
                                        primaryColor,
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = textColor,
                                    modifier = Modifier.padding(top = 6.dp),
                                )

                                trimmed.startsWith("# ") -> Text(
                                    text = formatInlineMarkdown(
                                        trimmed.removePrefix("# "),
                                        codeBackground,
                                        primaryColor,
                                    ),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = textColor,
                                    modifier = Modifier.padding(top = 6.dp),
                                )

                                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(start = 4.dp),
                                    ) {
                                        Text(
                                            text = "•",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = primaryColor,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = formatInlineMarkdown(
                                                trimmed.drop(2),
                                                codeBackground,
                                                primaryColor,
                                            ),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = textColor,
                                        )
                                    }
                                }

                                else -> Text(
                                    text = formatInlineMarkdown(rawLine, codeBackground, primaryColor),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = textColor,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeFenceCard(
    language: String,
    code: String,
) {
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val cleanCode = remember(code) { code.removeSuffix(" ▍").removeSuffix("▍") }
    var copied by remember(cleanCode) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2200L)
            copied = false
        }
    }

    val chipBg by animateColorAsState(
        targetValue = if (copied) {
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
        },
        animationSpec = tween(durationMillis = 200),
        label = "code_copy_bg",
    )
    val chipContentColor by animateColorAsState(
        targetValue = if (copied) {
            MaterialTheme.colorScheme.secondary
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 200),
        label = "code_copy_tint",
    )
    val chipBorderColor by animateColorAsState(
        targetValue = if (copied) {
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(durationMillis = 200),
        label = "code_copy_border",
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("code_fence_card"),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = language.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.action_copy_code),
                        ) {
                            clipboard.setText(AnnotatedString(cleanCode))
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            copied = true
                        }
                        .testTag("code_block_copy_button"),
                ) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = chipBg,
                        border = BorderStroke(1.dp, chipBorderColor),
                    ) {
                        AnimatedContent(
                            targetState = copied,
                            transitionSpec = {
                                fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                            },
                            label = "code_copy_label",
                        ) { isCopied ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                    contentDescription = if (isCopied) {
                                        stringResource(R.string.action_code_copied)
                                    } else {
                                        stringResource(R.string.action_copy_code)
                                    },
                                    tint = chipContentColor,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = stringResource(
                                        if (isCopied) R.string.action_code_copied else R.string.action_copy_code,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = chipContentColor,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            SelectionContainer {
                Text(
                    text = code,
                    fontFamily = MonoFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                )
            }
        }
    }
}

private fun formatInlineMarkdown(
    text: String,
    inlineCodeBg: Color,
    accentColor: Color,
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(text[i])
                    i++
                }
            }

            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = MonoFontFamily,
                            background = inlineCodeBg,
                            color = accentColor,
                            fontSize = 13.5.sp,
                        ),
                    ) {
                        append(" ${text.substring(i + 1, end)} ")
                    }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }

            else -> {
                append(text[i])
                i++
            }
        }
    }
}
