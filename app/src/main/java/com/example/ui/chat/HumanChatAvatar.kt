package com.example.ui.chat

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AvatarAccessory
import com.example.model.AvatarExpression
import com.example.model.AvatarFrameShape
import com.example.model.AvatarHairStyle
import com.example.model.AvatarLightingGrade
import com.example.model.AvatarMode
import com.example.model.AvatarRingStyle
import com.example.model.ChatAvatarConfig
import com.example.model.StudioPortraitPreset

@DrawableRes
fun studioPortraitDrawableRes(preset: StudioPortraitPreset): Int = when (preset) {
    StudioPortraitPreset.NOVA -> R.drawable.img_avatar_nova_1796932799141
    StudioPortraitPreset.ATLAS -> R.drawable.img_avatar_atlas_1796932799452
    StudioPortraitPreset.CLASSIC -> R.drawable.ic_grokbot_mark_1796832737047
}

fun avatarFrameShape(shape: AvatarFrameShape): Shape = when (shape) {
    AvatarFrameShape.CIRCLE -> CircleShape
    AvatarFrameShape.SQUIRCLE -> RoundedCornerShape(percent = 32)
    AvatarFrameShape.ROUNDED_SQUARE -> RoundedCornerShape(percent = 18)
}

@Composable
fun HumanChatAvatar(
    config: ChatAvatarConfig,
    personaAccent: Color,
    size: Dp,
    isStreaming: Boolean = false,
    showStatusBadge: Boolean = config.showStatusDot,
    contentDescription: String? = "${config.resolvedDisplayName()} avatar",
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val frameShape = avatarFrameShape(config.frameShape)
    val pulse = if (isStreaming) {
        val transition = rememberInfiniteTransition(label = "human_avatar_pulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 950, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "avatar_glow_phase",
        ).value
    } else {
        0f
    }

    val ringWidth = when {
        config.ringStyle == AvatarRingStyle.NONE -> 0.dp
        size >= 72.dp -> 3.dp
        size >= 36.dp -> 2.dp
        else -> 1.5.dp
    }
    val ringBrush: Brush? = when (config.ringStyle) {
        AvatarRingStyle.PERSONA_GLOW -> Brush.sweepGradient(
            colors = listOf(
                personaAccent,
                personaAccent.copy(alpha = 0.45f + 0.45f * pulse),
                personaAccent,
            ),
        )

        AvatarRingStyle.PRISM_GRADIENT -> Brush.linearGradient(
            colors = listOf(
                Color(0xFF38BDF8),
                Color(0xFF818CF8),
                Color(0xFFC084FC),
                Color(0xFF2DD4BF),
            ),
        )

        AvatarRingStyle.SUBTLE_BORDER -> Brush.linearGradient(
            colors = listOf(
                MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                MaterialTheme.colorScheme.outlineVariant,
            ),
        )

        AvatarRingStyle.NONE -> null
    }

    val clickableMod = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size),
    ) {
        // Soft ambient speaking glow behind avatar when streaming
        if (isStreaming && config.ringStyle != AvatarRingStyle.NONE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.04f + 0.10f * pulse)
                    .clip(frameShape)
                    .background(personaAccent.copy(alpha = 0.18f + 0.16f * pulse)),
            )
        }

        // Main avatar surface with optional ring border
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(frameShape)
                .then(
                    if (ringBrush != null && ringWidth > 0.dp) {
                        Modifier.border(width = ringWidth, brush = ringBrush, shape = frameShape)
                    } else {
                        Modifier
                    },
                )
                .then(clickableMod)
                .padding(if (ringWidth > 0.dp) ringWidth + 0.5.dp else 0.dp)
                .clip(frameShape),
        ) {
            when (config.mode) {
                AvatarMode.STUDIO_PORTRAIT -> {
                    Image(
                        painter = painterResource(id = studioPortraitDrawableRes(config.studioPortrait)),
                        contentDescription = contentDescription,
                        contentScale = ContentScale.Crop,
                        colorFilter = lightingGradeColorFilter(config.lightingGrade),
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                AvatarMode.CUSTOM_HUMAN -> {
                    CustomHumanPortraitCanvas(
                        config = config,
                        speakingPhase = if (isStreaming) pulse else 0f,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        // Live status indicator dot
        if (showStatusBadge && size >= 28.dp) {
            val dotSize = (size * 0.25f).coerceIn(8.dp, 18.dp)
            val dotColor = if (isStreaming) personaAccent else Color(0xFF22C55E)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
    }
}

private fun lightingGradeColorFilter(grade: AvatarLightingGrade): ColorFilter? = when (grade) {
    AvatarLightingGrade.NATURAL -> null
    AvatarLightingGrade.MONOCHROME -> ColorFilter.colorMatrix(
        ColorMatrix().apply { setToSaturation(0f) },
    )

    AvatarLightingGrade.STUDIO_COOL -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                0.94f, 0f, 0f, 0f, 0f,
                0f, 1.00f, 0f, 0f, 4f,
                0f, 0f, 1.09f, 0f, 10f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )

    AvatarLightingGrade.GOLDEN_WARM -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                1.08f, 0f, 0f, 0f, 8f,
                0f, 1.02f, 0f, 0f, 4f,
                0f, 0f, 0.90f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
}

@Composable
private fun CustomHumanPortraitCanvas(
    config: ChatAvatarConfig,
    speakingPhase: Float,
    modifier: Modifier = Modifier,
) {
    val skin = Color(config.skinTone.baseHex)
    val skinShadow = Color(config.skinTone.shadowHex)
    val cheekBlush = Color(config.skinTone.blushHex)
    val hairPrimary = Color(config.hairColor.primaryHex)
    val hairHighlight = Color(config.hairColor.highlightHex)
    val eyeIris = Color(config.eyeColor.irisHex)
    val outfitPrimary = Color(config.outfitColor.primaryHex)
    val outfitCollar = Color(config.outfitColor.collarHex)
    val bgStart = Color(config.backdrop.startHex)
    val bgEnd = Color(config.backdrop.endHex)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        // 1. Studio gradient backdrop + soft rim halo
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(bgStart, bgEnd),
                startY = 0f,
                endY = h,
            ),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.14f),
                    Color.Transparent,
                ),
                center = Offset(cx, h * 0.42f),
                radius = w * 0.52f,
            ),
            radius = w * 0.52f,
            center = Offset(cx, h * 0.42f),
        )

        // 2. Back hair layer (behind head & shoulders)
        drawBackHair(
            style = config.hairStyle,
            hairPrimary = hairPrimary,
            hairHighlight = hairHighlight,
            w = w,
            h = h,
        )

        // 3. Shoulders & outfit (turtleneck / modern crewneck)
        val shoulderPath = Path().apply {
            moveTo(w * 0.08f, h * 1.04f)
            cubicTo(
                w * 0.11f, h * 0.78f,
                w * 0.28f, h * 0.72f,
                cx, h * 0.72f,
            )
            cubicTo(
                w * 0.72f, h * 0.72f,
                w * 0.89f, h * 0.78f,
                w * 0.92f, h * 1.04f,
            )
            close()
        }
        drawPath(path = shoulderPath, color = outfitPrimary)
        // Collar rim detail
        drawArc(
            color = outfitCollar,
            startAngle = 12f,
            sweepAngle = 156f,
            useCenter = false,
            topLeft = Offset(cx - w * 0.16f, h * 0.67f),
            size = Size(w * 0.32f, h * 0.16f),
            style = Stroke(width = w * 0.036f, cap = StrokeCap.Round),
        )

        // 4. Neck + chin cast shadow
        drawRoundRect(
            color = skinShadow,
            topLeft = Offset(cx - w * 0.105f, h * 0.57f),
            size = Size(w * 0.21f, h * 0.20f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
        )
        drawOval(
            color = skinShadow.copy(alpha = 0.45f),
            topLeft = Offset(cx - w * 0.115f, h * 0.59f),
            size = Size(w * 0.23f, h * 0.10f),
        )

        // 5. Ears
        val earY = h * 0.44f
        drawOval(
            color = skinShadow,
            topLeft = Offset(cx - w * 0.275f, earY),
            size = Size(w * 0.075f, h * 0.125f),
        )
        drawOval(
            color = skinShadow,
            topLeft = Offset(cx + w * 0.20f, earY),
            size = Size(w * 0.075f, h * 0.125f),
        )

        // 6. Sculpted face oval
        drawOval(
            brush = Brush.verticalGradient(
                colors = listOf(skin, skin, skinShadow.copy(alpha = 0.88f)),
                startY = h * 0.20f,
                endY = h * 0.72f,
            ),
            topLeft = Offset(cx - w * 0.24f, h * 0.21f),
            size = Size(w * 0.48f, h * 0.455f),
        )

        // Soft cheek warmth
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(cheekBlush.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(cx - w * 0.13f, h * 0.50f),
                radius = w * 0.095f,
            ),
            radius = w * 0.095f,
            center = Offset(cx - w * 0.13f, h * 0.50f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(cheekBlush.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(cx + w * 0.13f, h * 0.50f),
                radius = w * 0.095f,
            ),
            radius = w * 0.095f,
            center = Offset(cx + w * 0.13f, h * 0.50f),
        )

        // 7. Eyebrows
        val browY = h * 0.392f
        val browStroke = Stroke(width = w * 0.022f, cap = StrokeCap.Round)
        val leftBrow = Path().apply {
            moveTo(cx - w * 0.155f, browY + h * 0.010f)
            quadraticTo(cx - w * 0.105f, browY - h * 0.015f, cx - w * 0.055f, browY + h * 0.005f)
        }
        val rightBrowLift = if (config.expression == AvatarExpression.THOUGHTFUL) -h * 0.014f else 0f
        val rightBrow = Path().apply {
            moveTo(cx + w * 0.055f, browY + h * 0.005f + rightBrowLift)
            quadraticTo(cx + w * 0.105f, browY - h * 0.015f + rightBrowLift, cx + w * 0.155f, browY + h * 0.010f + rightBrowLift)
        }
        drawPath(leftBrow, color = hairPrimary.copy(alpha = 0.9f), style = browStroke)
        drawPath(rightBrow, color = hairPrimary.copy(alpha = 0.9f), style = browStroke)

        // 8. Expressive Eyes
        val eyeY = h * 0.448f
        drawHumanEye(center = Offset(cx - w * 0.102f, eyeY), w = w, iris = eyeIris, wink = false)
        drawHumanEye(
            center = Offset(cx + w * 0.102f, eyeY),
            w = w,
            iris = eyeIris,
            wink = config.expression == AvatarExpression.PLAYFUL_WINK,
        )

        // 9. Nose bridge & subtle tip shadow
        val nosePath = Path().apply {
            moveTo(cx, h * 0.455f)
            quadraticTo(cx - w * 0.016f, h * 0.515f, cx + w * 0.015f, h * 0.525f)
        }
        drawPath(
            path = nosePath,
            color = skinShadow.copy(alpha = 0.72f),
            style = Stroke(width = w * 0.016f, cap = StrokeCap.Round),
        )

        // 10. Expressive Mouth (with subtle speaking animation when streaming)
        drawHumanMouth(
            expression = config.expression,
            speakingPhase = speakingPhase,
            cx = cx,
            w = w,
            h = h,
        )

        // 11. Front hair layer & highlights
        drawFrontHair(
            style = config.hairStyle,
            hairPrimary = hairPrimary,
            hairHighlight = hairHighlight,
            w = w,
            h = h,
        )

        // 12. Eyewear & studio gear accessories
        drawAccessory(
            accessory = config.accessory,
            cx = cx,
            eyeY = eyeY,
            w = w,
            h = h,
        )
    }
}

private fun DrawScope.drawHumanEye(
    center: Offset,
    w: Float,
    iris: Color,
    wink: Boolean,
) {
    if (wink) {
        val winkPath = Path().apply {
            moveTo(center.x - w * 0.045f, center.y + w * 0.004f)
            quadraticTo(center.x, center.y - w * 0.026f, center.x + w * 0.045f, center.y + w * 0.004f)
        }
        drawPath(
            path = winkPath,
            color = Color(0xFF1F1A18),
            style = Stroke(width = w * 0.021f, cap = StrokeCap.Round),
        )
        return
    }

    // Sclera
    drawOval(
        color = Color(0xFFFDFBF8),
        topLeft = Offset(center.x - w * 0.048f, center.y - w * 0.032f),
        size = Size(w * 0.096f, w * 0.064f),
    )
    // Iris
    drawCircle(
        color = iris,
        radius = w * 0.026f,
        center = center,
    )
    // Pupil
    drawCircle(
        color = Color(0xFF131110),
        radius = w * 0.014f,
        center = center,
    )
    // Specular catchlights
    drawCircle(
        color = Color.White.copy(alpha = 0.92f),
        radius = w * 0.0075f,
        center = Offset(center.x - w * 0.009f, center.y - w * 0.009f),
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.55f),
        radius = w * 0.004f,
        center = Offset(center.x + w * 0.010f, center.y + w * 0.008f),
    )
    // Upper lash line
    val lash = Path().apply {
        moveTo(center.x - w * 0.050f, center.y - w * 0.004f)
        quadraticTo(center.x, center.y - w * 0.042f, center.x + w * 0.050f, center.y - w * 0.004f)
    }
    drawPath(
        path = lash,
        color = Color(0xFF1D1816),
        style = Stroke(width = w * 0.015f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawHumanMouth(
    expression: AvatarExpression,
    speakingPhase: Float,
    cx: Float,
    w: Float,
    h: Float,
) {
    val mouthY = h * 0.578f
    val lipColor = Color(0xFFB55D5B)

    if (speakingPhase > 0.15f) {
        val openHeight = w * (0.018f + 0.026f * speakingPhase)
        drawOval(
            color = Color(0xFF6B2A30),
            topLeft = Offset(cx - w * 0.055f, mouthY - openHeight * 0.35f),
            size = Size(w * 0.11f, openHeight),
        )
        drawOval(
            color = lipColor,
            topLeft = Offset(cx - w * 0.055f, mouthY - openHeight * 0.35f),
            size = Size(w * 0.11f, openHeight),
            style = Stroke(width = w * 0.011f),
        )
        return
    }

    when (expression) {
        AvatarExpression.WARM_SMILE, AvatarExpression.PLAYFUL_WINK -> {
            val smile = Path().apply {
                moveTo(cx - w * 0.072f, mouthY)
                quadraticTo(cx, mouthY + h * 0.042f, cx + w * 0.072f, mouthY)
            }
            drawPath(
                path = smile,
                color = lipColor,
                style = Stroke(width = w * 0.020f, cap = StrokeCap.Round),
            )
        }

        AvatarExpression.CONFIDENT_GRIN -> {
            val grin = Path().apply {
                moveTo(cx - w * 0.082f, mouthY - h * 0.005f)
                quadraticTo(cx, mouthY + h * 0.055f, cx + w * 0.082f, mouthY - h * 0.005f)
                close()
            }
            drawPath(path = grin, color = Color(0xFFFDFBF7))
            drawPath(
                path = grin,
                color = lipColor,
                style = Stroke(width = w * 0.015f, cap = StrokeCap.Round),
            )
        }

        AvatarExpression.THOUGHTFUL -> {
            val line = Path().apply {
                moveTo(cx - w * 0.055f, mouthY + h * 0.006f)
                quadraticTo(cx + w * 0.010f, mouthY + h * 0.012f, cx + w * 0.055f, mouthY - h * 0.004f)
            }
            drawPath(
                path = line,
                color = lipColor,
                style = Stroke(width = w * 0.019f, cap = StrokeCap.Round),
            )
        }
    }
}

private fun DrawScope.drawBackHair(
    style: AvatarHairStyle,
    hairPrimary: Color,
    hairHighlight: Color,
    w: Float,
    h: Float,
) {
    val cx = w * 0.5f
    when (style) {
        AvatarHairStyle.SOFT_WAVES -> {
            drawOval(
                color = hairPrimary,
                topLeft = Offset(cx - w * 0.34f, h * 0.14f),
                size = Size(w * 0.68f, h * 0.66f),
            )
            drawOval(
                color = hairHighlight.copy(alpha = 0.25f),
                topLeft = Offset(cx - w * 0.31f, h * 0.24f),
                size = Size(w * 0.16f, h * 0.44f),
            )
        }

        AvatarHairStyle.SLEEK_BOB -> {
            drawRoundRect(
                color = hairPrimary,
                topLeft = Offset(cx - w * 0.315f, h * 0.16f),
                size = Size(w * 0.63f, h * 0.51f),
                cornerRadius = CornerRadius(w * 0.24f, w * 0.24f),
            )
        }

        AvatarHairStyle.CURLY_CROWN -> {
            val puffs = listOf(
                Offset(cx - w * 0.24f, h * 0.27f) to w * 0.14f,
                Offset(cx + w * 0.24f, h * 0.27f) to w * 0.14f,
                Offset(cx - w * 0.28f, h * 0.41f) to w * 0.13f,
                Offset(cx + w * 0.28f, h * 0.41f) to w * 0.13f,
                Offset(cx - w * 0.14f, h * 0.18f) to w * 0.15f,
                Offset(cx + w * 0.14f, h * 0.18f) to w * 0.15f,
                Offset(cx, h * 0.15f) to w * 0.16f,
            )
            puffs.forEach { (center, radius) ->
                drawCircle(color = hairPrimary, radius = radius, center = center)
            }
        }

        AvatarHairStyle.HIGH_BUN -> {
            drawCircle(
                color = hairPrimary,
                radius = w * 0.145f,
                center = Offset(cx, h * 0.135f),
            )
            drawCircle(
                color = hairHighlight.copy(alpha = 0.45f),
                radius = w * 0.055f,
                center = Offset(cx - w * 0.04f, h * 0.11f),
            )
            drawOval(
                color = hairPrimary,
                topLeft = Offset(cx - w * 0.27f, h * 0.18f),
                size = Size(w * 0.54f, h * 0.36f),
            )
        }

        AvatarHairStyle.SHORT_TEXTURED, AvatarHairStyle.SIDE_PART -> {
            drawOval(
                color = hairPrimary,
                topLeft = Offset(cx - w * 0.265f, h * 0.165f),
                size = Size(w * 0.53f, h * 0.34f),
            )
        }
    }
}

private fun DrawScope.drawFrontHair(
    style: AvatarHairStyle,
    hairPrimary: Color,
    hairHighlight: Color,
    w: Float,
    h: Float,
) {
    val cx = w * 0.5f
    when (style) {
        AvatarHairStyle.SOFT_WAVES, AvatarHairStyle.SLEEK_BOB -> {
            val swoop = Path().apply {
                moveTo(cx - w * 0.255f, h * 0.36f)
                cubicTo(cx - w * 0.23f, h * 0.17f, cx + w * 0.23f, h * 0.17f, cx + w * 0.255f, h * 0.36f)
                cubicTo(cx + w * 0.16f, h * 0.27f, cx + w * 0.04f, h * 0.26f, cx - w * 0.03f, h * 0.295f)
                cubicTo(cx - w * 0.13f, h * 0.33f, cx - w * 0.20f, h * 0.32f, cx - w * 0.255f, h * 0.36f)
                close()
            }
            drawPath(path = swoop, color = hairPrimary)
            drawArc(
                color = hairHighlight.copy(alpha = 0.45f),
                startAngle = 205f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = Offset(cx - w * 0.20f, h * 0.21f),
                size = Size(w * 0.40f, h * 0.18f),
                style = Stroke(width = w * 0.020f, cap = StrokeCap.Round),
            )
        }

        AvatarHairStyle.SHORT_TEXTURED -> {
            val crop = Path().apply {
                moveTo(cx - w * 0.25f, h * 0.35f)
                cubicTo(cx - w * 0.24f, h * 0.14f, cx + w * 0.24f, h * 0.14f, cx + w * 0.25f, h * 0.35f)
                lineTo(cx + w * 0.19f, h * 0.29f)
                lineTo(cx + w * 0.09f, h * 0.31f)
                lineTo(cx, h * 0.275f)
                lineTo(cx - w * 0.10f, h * 0.305f)
                lineTo(cx - w * 0.19f, h * 0.285f)
                close()
            }
            drawPath(path = crop, color = hairPrimary)
            drawArc(
                color = hairHighlight.copy(alpha = 0.42f),
                startAngle = 215f,
                sweepAngle = 80f,
                useCenter = false,
                topLeft = Offset(cx - w * 0.19f, h * 0.19f),
                size = Size(w * 0.38f, h * 0.15f),
                style = Stroke(width = w * 0.022f, cap = StrokeCap.Round),
            )
        }

        AvatarHairStyle.SIDE_PART -> {
            val part = Path().apply {
                moveTo(cx - w * 0.25f, h * 0.36f)
                cubicTo(cx - w * 0.24f, h * 0.15f, cx + w * 0.24f, h * 0.15f, cx + w * 0.25f, h * 0.36f)
                cubicTo(cx + w * 0.12f, h * 0.25f, cx - w * 0.06f, h * 0.24f, cx - w * 0.14f, h * 0.31f)
                close()
            }
            drawPath(path = part, color = hairPrimary)
            drawLine(
                color = hairHighlight.copy(alpha = 0.5f),
                start = Offset(cx - w * 0.11f, h * 0.21f),
                end = Offset(cx + w * 0.13f, h * 0.23f),
                strokeWidth = w * 0.018f,
                cap = StrokeCap.Round,
            )
        }

        AvatarHairStyle.CURLY_CROWN -> {
            val frontCurls = listOf(
                Offset(cx - w * 0.16f, h * 0.25f) to w * 0.085f,
                Offset(cx - w * 0.05f, h * 0.225f) to w * 0.085f,
                Offset(cx + w * 0.07f, h * 0.23f) to w * 0.085f,
                Offset(cx + w * 0.17f, h * 0.255f) to w * 0.08f,
            )
            frontCurls.forEach { (c, r) ->
                drawCircle(color = hairPrimary, radius = r, center = c)
            }
            drawCircle(
                color = hairHighlight.copy(alpha = 0.35f),
                radius = w * 0.04f,
                center = Offset(cx - w * 0.06f, h * 0.21f),
            )
        }

        AvatarHairStyle.HIGH_BUN -> {
            val hairline = Path().apply {
                moveTo(cx - w * 0.245f, h * 0.35f)
                cubicTo(cx - w * 0.21f, h * 0.18f, cx + w * 0.21f, h * 0.18f, cx + w * 0.245f, h * 0.35f)
                cubicTo(cx + w * 0.12f, h * 0.26f, cx - w * 0.12f, h * 0.26f, cx - w * 0.245f, h * 0.35f)
                close()
            }
            drawPath(path = hairline, color = hairPrimary)
        }
    }
}

private fun DrawScope.drawAccessory(
    accessory: AvatarAccessory,
    cx: Float,
    eyeY: Float,
    w: Float,
    h: Float,
) {
    when (accessory) {
        AvatarAccessory.NONE -> Unit

        AvatarAccessory.ROUND_GLASSES -> {
            val frameColor = Color(0xFFD8B878)
            val stroke = Stroke(width = w * 0.018f)
            val r = w * 0.082f
            drawCircle(color = Color.White.copy(alpha = 0.10f), radius = r, center = Offset(cx - w * 0.102f, eyeY))
            drawCircle(color = Color.White.copy(alpha = 0.10f), radius = r, center = Offset(cx + w * 0.102f, eyeY))
            drawCircle(color = frameColor, radius = r, center = Offset(cx - w * 0.102f, eyeY), style = stroke)
            drawCircle(color = frameColor, radius = r, center = Offset(cx + w * 0.102f, eyeY), style = stroke)
            drawLine(
                color = frameColor,
                start = Offset(cx - w * 0.020f, eyeY),
                end = Offset(cx + w * 0.020f, eyeY),
                strokeWidth = w * 0.016f,
            )
        }

        AvatarAccessory.TECH_FRAMES -> {
            val frameColor = Color(0xFF1E293B)
            val stroke = Stroke(width = w * 0.021f)
            val lensW = w * 0.165f
            val lensH = w * 0.115f
            val corner = CornerRadius(w * 0.032f, w * 0.032f)
            drawRoundRect(
                color = Color(0xFF38BDF8).copy(alpha = 0.12f),
                topLeft = Offset(cx - w * 0.185f, eyeY - lensH * 0.5f),
                size = Size(lensW, lensH),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = Color(0xFF38BDF8).copy(alpha = 0.12f),
                topLeft = Offset(cx + w * 0.020f, eyeY - lensH * 0.5f),
                size = Size(lensW, lensH),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = frameColor,
                topLeft = Offset(cx - w * 0.185f, eyeY - lensH * 0.5f),
                size = Size(lensW, lensH),
                cornerRadius = corner,
                style = stroke,
            )
            drawRoundRect(
                color = frameColor,
                topLeft = Offset(cx + w * 0.020f, eyeY - lensH * 0.5f),
                size = Size(lensW, lensH),
                cornerRadius = corner,
                style = stroke,
            )
            drawLine(
                color = frameColor,
                start = Offset(cx - w * 0.020f, eyeY - w * 0.01f),
                end = Offset(cx + w * 0.020f, eyeY - w * 0.01f),
                strokeWidth = w * 0.020f,
            )
        }

        AvatarAccessory.SUNGLASSES -> {
            val frameColor = Color(0xFF111827)
            val lensW = w * 0.17f
            val lensH = w * 0.11f
            val corner = CornerRadius(w * 0.04f, w * 0.04f)
            drawRoundRect(
                color = Color(0xFF111827).copy(alpha = 0.88f),
                topLeft = Offset(cx - w * 0.19f, eyeY - lensH * 0.48f),
                size = Size(lensW, lensH),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = Color(0xFF111827).copy(alpha = 0.88f),
                topLeft = Offset(cx + w * 0.02f, eyeY - lensH * 0.48f),
                size = Size(lensW, lensH),
                cornerRadius = corner,
            )
            // Specular lens glint
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(cx - w * 0.15f, eyeY - lensH * 0.25f),
                end = Offset(cx - w * 0.11f, eyeY + lensH * 0.20f),
                strokeWidth = w * 0.016f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(cx + w * 0.06f, eyeY - lensH * 0.25f),
                end = Offset(cx + w * 0.10f, eyeY + lensH * 0.20f),
                strokeWidth = w * 0.016f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = frameColor,
                start = Offset(cx - w * 0.025f, eyeY - w * 0.012f),
                end = Offset(cx + w * 0.025f, eyeY - w * 0.012f),
                strokeWidth = w * 0.022f,
            )
        }

        AvatarAccessory.STUDIO_HEADPHONES -> {
            val bandColor = Color(0xFF334155)
            val accentColor = Color(0xFF38BDF8)
            drawArc(
                color = bandColor,
                startAngle = 190f,
                sweepAngle = 160f,
                useCenter = false,
                topLeft = Offset(cx - w * 0.31f, h * 0.13f),
                size = Size(w * 0.62f, h * 0.56f),
                style = Stroke(width = w * 0.042f, cap = StrokeCap.Round),
            )
            drawRoundRect(
                color = bandColor,
                topLeft = Offset(cx - w * 0.335f, h * 0.405f),
                size = Size(w * 0.085f, h * 0.18f),
                cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
            )
            drawRoundRect(
                color = bandColor,
                topLeft = Offset(cx + w * 0.25f, h * 0.405f),
                size = Size(w * 0.085f, h * 0.18f),
                cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
            )
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(cx - w * 0.31f, h * 0.445f),
                size = Size(w * 0.026f, h * 0.10f),
                cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
            )
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(cx + w * 0.284f, h * 0.445f),
                size = Size(w * 0.026f, h * 0.10f),
                cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
            )
        }
    }
}
