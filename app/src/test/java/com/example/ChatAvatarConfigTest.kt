package com.example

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
import com.example.model.DEFAULT_AVATAR_DISPLAY_NAME
import com.example.model.DefaultAvatarQuickPresets
import com.example.model.MAX_AVATAR_DISPLAY_NAME_CHARS
import com.example.model.StudioPortraitPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ChatAvatarConfigTest {

    @Test
    fun defaultConfigUsesStudioNovaPortraitAndDefaultName() {
        val config = ChatAvatarConfig()
        assertEquals(AvatarMode.STUDIO_PORTRAIT, config.mode)
        assertEquals(StudioPortraitPreset.NOVA, config.studioPortrait)
        assertEquals(AvatarLightingGrade.NATURAL, config.lightingGrade)
        assertEquals(DEFAULT_AVATAR_DISPLAY_NAME, config.resolvedDisplayName())
        assertTrue(config.showStatusDot)
    }

    @Test
    fun jsonRoundTripPreservesAllAppearanceAndDesignFields() {
        val original = ChatAvatarConfig(
            mode = AvatarMode.CUSTOM_HUMAN,
            studioPortrait = StudioPortraitPreset.ATLAS,
            lightingGrade = AvatarLightingGrade.GOLDEN_WARM,
            displayName = "Aria Vance",
            skinTone = AvatarSkinTone.RICH_CARAMEL,
            hairStyle = AvatarHairStyle.HIGH_BUN,
            hairColor = AvatarHairColor.AUBURN,
            eyeColor = AvatarEyeColor.EMERALD,
            expression = AvatarExpression.PLAYFUL_WINK,
            accessory = AvatarAccessory.STUDIO_HEADPHONES,
            outfitColor = AvatarOutfitColor.BURGUNDY,
            backdrop = AvatarBackdrop.SUNSET_AMBER,
            frameShape = AvatarFrameShape.ROUNDED_SQUARE,
            ringStyle = AvatarRingStyle.PRISM_GRADIENT,
            showStatusDot = false,
        )

        val serialized = original.toJsonString()
        val restored = ChatAvatarConfig.fromJsonString(serialized)

        assertEquals(original, restored)
        assertFalse(restored.showStatusDot)
    }

    @Test
    fun fromJsonStringFallsBackGracefullyOnMalformedOrUnknownValues() {
        assertEquals(ChatAvatarConfig(), ChatAvatarConfig.fromJsonString(null))
        assertEquals(ChatAvatarConfig(), ChatAvatarConfig.fromJsonString("   "))
        assertEquals(ChatAvatarConfig(), ChatAvatarConfig.fromJsonString("{not valid json"))

        val unknownEnumsJson = """
            {
              "mode": "UNKNOWN_MODE",
              "studioPortrait": "MYSTERY",
              "lightingGrade": "LASER",
              "displayName": "   ",
              "skinTone": "NEON",
              "hairStyle": "MOHAWK",
              "hairColor": "RAINBOW",
              "eyeColor": "GOLD",
              "expression": "SURPRISED",
              "accessory": "MONOCLE",
              "outfitColor": "CHROME",
              "backdrop": "DESERT",
              "frameShape": "HEXAGON",
              "ringStyle": "DOUBLE"
            }
        """.trimIndent()

        val parsed = ChatAvatarConfig.fromJsonString(unknownEnumsJson)
        assertEquals(ChatAvatarConfig(), parsed)
    }

    @Test
    fun resolvedDisplayNameTrimsAndCapsLength() {
        val blankName = ChatAvatarConfig(displayName = "   \t\n ")
        assertEquals(DEFAULT_AVATAR_DISPLAY_NAME, blankName.resolvedDisplayName())

        val longName = "  Extraordinarily Long Companion Name 123456  "
        val config = ChatAvatarConfig(displayName = longName)
        val resolved = config.resolvedDisplayName()
        assertEquals(MAX_AVATAR_DISPLAY_NAME_CHARS, resolved.length)
        assertEquals("Extraordinarily Long Com", resolved)

        val roundTripped = ChatAvatarConfig.fromJsonString(config.toJsonString())
        assertEquals(resolved, roundTripped.displayName)
    }

    @Test
    fun randomizedCustomProducesCustomHumanConfigAndPreservesName() {
        val randomized = ChatAvatarConfig.randomizedCustom(
            currentName = "  Elena  ",
            random = Random(42),
        )
        assertEquals(AvatarMode.CUSTOM_HUMAN, randomized.mode)
        assertEquals("Elena", randomized.displayName)
        assertTrue(randomized.showStatusDot)

        val fallbackName = ChatAvatarConfig.randomizedCustom(
            currentName = "   ",
            random = Random(7),
        )
        assertEquals(DEFAULT_AVATAR_DISPLAY_NAME, fallbackName.displayName)
    }

    @Test
    fun quickPresetsAreUniqueAndCoverBothStudioAndCustomModes() {
        assertTrue(DefaultAvatarQuickPresets.size >= 5)
        val ids = DefaultAvatarQuickPresets.map { it.id }
        assertEquals(ids.size, ids.toSet().size)

        DefaultAvatarQuickPresets.forEach { preset ->
            assertTrue(preset.label.isNotBlank())
            assertTrue(preset.config.resolvedDisplayName().isNotBlank())
            assertEquals(preset.config, ChatAvatarConfig.fromJsonString(preset.config.toJsonString()))
        }

        assertTrue(DefaultAvatarQuickPresets.any { it.config.mode == AvatarMode.STUDIO_PORTRAIT })
        assertTrue(DefaultAvatarQuickPresets.any { it.config.mode == AvatarMode.CUSTOM_HUMAN })
    }
}
