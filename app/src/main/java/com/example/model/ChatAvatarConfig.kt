package com.example.model

import org.json.JSONObject
import kotlin.random.Random

const val DEFAULT_AVATAR_DISPLAY_NAME = "GrokBot"
const val MAX_AVATAR_DISPLAY_NAME_CHARS = 24

enum class AvatarMode(val label: String) {
    STUDIO_PORTRAIT("Studio Portrait"),
    CUSTOM_HUMAN("Custom Designer"),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STUDIO_PORTRAIT
    }
}

enum class StudioPortraitPreset(val label: String, val subtitle: String) {
    NOVA("Nova", "Warm editorial portrait"),
    ATLAS("Atlas", "Modern studio portrait"),
    CLASSIC("Classic", "Geometric GrokBot mark"),
    ;

    companion object {
        fun fromRaw(raw: String?): StudioPortraitPreset =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NOVA
    }
}

enum class AvatarLightingGrade(val label: String) {
    NATURAL("Natural"),
    STUDIO_COOL("Cool Studio"),
    GOLDEN_WARM("Golden Hour"),
    MONOCHROME("Noir B&W"),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarLightingGrade =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NATURAL
    }
}

enum class AvatarSkinTone(
    val label: String,
    val baseHex: Long,
    val shadowHex: Long,
    val blushHex: Long,
) {
    PORCELAIN("Porcelain", 0xFFF7D7C4, 0xFFE3B79F, 0xFFF29E99),
    WARM_IVORY("Ivory", 0xFFEEC5A9, 0xFFD6A484, 0xFFE88F88),
    GOLDEN_TAN("Golden", 0xFFD9A279, 0xFFBC8158, 0xFFD97C70),
    OLIVE_BRONZE("Bronze", 0xFFB87F56, 0xFF96613C, 0xFFC26D62),
    RICH_CARAMEL("Caramel", 0xFF8D5838, 0xFF6E4025, 0xFFA4524A),
    DEEP_ESPRESSO("Espresso", 0xFF5D3824, 0xFF422516, 0xFF7D3B36),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarSkinTone =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GOLDEN_TAN
    }
}

enum class AvatarHairStyle(val label: String) {
    SOFT_WAVES("Soft Waves"),
    SHORT_TEXTURED("Textured Crop"),
    SLEEK_BOB("Sleek Bob"),
    CURLY_CROWN("Curly Crown"),
    SIDE_PART("Classic Part"),
    HIGH_BUN("Studio Bun"),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarHairStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SOFT_WAVES
    }
}

enum class AvatarHairColor(
    val label: String,
    val primaryHex: Long,
    val highlightHex: Long,
) {
    ESPRESSO("Espresso", 0xFF1F1A18, 0xFF443934),
    CHESTNUT("Chestnut", 0xFF4E3021, 0xFF7B4E37),
    AUBURN("Auburn", 0xFF7C3222, 0xFFB04F38),
    HONEY_BLONDE("Blonde", 0xFFC99E57, 0xFFE9C783),
    SILVER_FROST("Silver", 0xFF9AA3B2, 0xFFD2DAE6),
    MIDNIGHT_BLUE("Midnight", 0xFF1C2942, 0xFF3E5B8C),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarHairColor =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ESPRESSO
    }
}

enum class AvatarEyeColor(val label: String, val irisHex: Long) {
    DARK_BROWN("Dark Brown", 0xFF3A2519),
    HAZEL("Hazel", 0xFF7A6334),
    EMERALD("Emerald", 0xFF2D7A5B),
    SAPPHIRE("Sapphire", 0xFF2E6AA8),
    AMBER("Amber", 0xFFA36222),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarEyeColor =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DARK_BROWN
    }
}

enum class AvatarExpression(val label: String) {
    WARM_SMILE("Warm Smile"),
    CONFIDENT_GRIN("Confident"),
    THOUGHTFUL("Thoughtful"),
    PLAYFUL_WINK("Playful Wink"),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarExpression =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WARM_SMILE
    }
}

enum class AvatarAccessory(val label: String) {
    NONE("None"),
    ROUND_GLASSES("Round Glasses"),
    TECH_FRAMES("Tech Frames"),
    SUNGLASSES("Shades"),
    STUDIO_HEADPHONES("Headphones"),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarAccessory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
    }
}

enum class AvatarOutfitColor(val label: String, val primaryHex: Long, val collarHex: Long) {
    CHARCOAL("Charcoal", 0xFF2B313B, 0xFF404857),
    NAVY("Navy", 0xFF1E3557, 0xFF325282),
    EMERALD("Emerald", 0xFF1B5A4A, 0xFF2B7D68),
    BURGUNDY("Burgundy", 0xFF6E2438, 0xFF94364F),
    INDIGO("Indigo", 0xFF3C347A, 0xFF5A4FA8),
    SAND("Sand", 0xFFC5A888, 0xFFDCC4A6),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarOutfitColor =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CHARCOAL
    }
}

enum class AvatarBackdrop(val label: String, val startHex: Long, val endHex: Long) {
    COSMIC_SLATE("Cosmic Slate", 0xFF1A2332, 0xFF0E131D),
    AURORA_TEAL("Aurora Teal", 0xFF0F3D4C, 0xFF152238),
    VIOLET_NEBULA("Violet Nebula", 0xFF341E54, 0xFF17132B),
    SUNSET_AMBER("Sunset Warm", 0xFF5B2C2A, 0xFF251624),
    SAGE_STUDIO("Sage Studio", 0xFF1D3B32, 0xFF122120),
    WARM_CREAM("Warm Studio", 0xFFE9DFD2, 0xFFD2C3B0),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarBackdrop =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: COSMIC_SLATE
    }
}

enum class AvatarFrameShape(val label: String) {
    CIRCLE("Circle"),
    SQUIRCLE("Squircle"),
    ROUNDED_SQUARE("Rounded"),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarFrameShape =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CIRCLE
    }
}

enum class AvatarRingStyle(val label: String) {
    PERSONA_GLOW("Persona Glow"),
    PRISM_GRADIENT("Prism Aura"),
    SUBTLE_BORDER("Clean Edge"),
    NONE("No Ring"),
    ;

    companion object {
        fun fromRaw(raw: String?): AvatarRingStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PERSONA_GLOW
    }
}

data class ChatAvatarConfig(
    val mode: AvatarMode = AvatarMode.STUDIO_PORTRAIT,
    val studioPortrait: StudioPortraitPreset = StudioPortraitPreset.NOVA,
    val lightingGrade: AvatarLightingGrade = AvatarLightingGrade.NATURAL,
    val displayName: String = DEFAULT_AVATAR_DISPLAY_NAME,
    val skinTone: AvatarSkinTone = AvatarSkinTone.GOLDEN_TAN,
    val hairStyle: AvatarHairStyle = AvatarHairStyle.SOFT_WAVES,
    val hairColor: AvatarHairColor = AvatarHairColor.ESPRESSO,
    val eyeColor: AvatarEyeColor = AvatarEyeColor.DARK_BROWN,
    val expression: AvatarExpression = AvatarExpression.WARM_SMILE,
    val accessory: AvatarAccessory = AvatarAccessory.NONE,
    val outfitColor: AvatarOutfitColor = AvatarOutfitColor.CHARCOAL,
    val backdrop: AvatarBackdrop = AvatarBackdrop.COSMIC_SLATE,
    val frameShape: AvatarFrameShape = AvatarFrameShape.CIRCLE,
    val ringStyle: AvatarRingStyle = AvatarRingStyle.PERSONA_GLOW,
    val showStatusDot: Boolean = true,
) {
    fun resolvedDisplayName(): String =
        displayName.trim().take(MAX_AVATAR_DISPLAY_NAME_CHARS).ifBlank { DEFAULT_AVATAR_DISPLAY_NAME }

    fun toJsonString(): String = JSONObject()
        .put("mode", mode.name)
        .put("studioPortrait", studioPortrait.name)
        .put("lightingGrade", lightingGrade.name)
        .put("displayName", resolvedDisplayName())
        .put("skinTone", skinTone.name)
        .put("hairStyle", hairStyle.name)
        .put("hairColor", hairColor.name)
        .put("eyeColor", eyeColor.name)
        .put("expression", expression.name)
        .put("accessory", accessory.name)
        .put("outfitColor", outfitColor.name)
        .put("backdrop", backdrop.name)
        .put("frameShape", frameShape.name)
        .put("ringStyle", ringStyle.name)
        .put("showStatusDot", showStatusDot)
        .toString()

    companion object {
        fun fromJsonString(raw: String?): ChatAvatarConfig {
            if (raw.isNullOrBlank()) return ChatAvatarConfig()
            return runCatching {
                val json = JSONObject(raw)
                ChatAvatarConfig(
                    mode = AvatarMode.fromRaw(json.optString("mode")),
                    studioPortrait = StudioPortraitPreset.fromRaw(json.optString("studioPortrait")),
                    lightingGrade = AvatarLightingGrade.fromRaw(json.optString("lightingGrade")),
                    displayName = json.optString("displayName", DEFAULT_AVATAR_DISPLAY_NAME)
                        .trim()
                        .take(MAX_AVATAR_DISPLAY_NAME_CHARS)
                        .ifBlank { DEFAULT_AVATAR_DISPLAY_NAME },
                    skinTone = AvatarSkinTone.fromRaw(json.optString("skinTone")),
                    hairStyle = AvatarHairStyle.fromRaw(json.optString("hairStyle")),
                    hairColor = AvatarHairColor.fromRaw(json.optString("hairColor")),
                    eyeColor = AvatarEyeColor.fromRaw(json.optString("eyeColor")),
                    expression = AvatarExpression.fromRaw(json.optString("expression")),
                    accessory = AvatarAccessory.fromRaw(json.optString("accessory")),
                    outfitColor = AvatarOutfitColor.fromRaw(json.optString("outfitColor")),
                    backdrop = AvatarBackdrop.fromRaw(json.optString("backdrop")),
                    frameShape = AvatarFrameShape.fromRaw(json.optString("frameShape")),
                    ringStyle = AvatarRingStyle.fromRaw(json.optString("ringStyle")),
                    showStatusDot = json.optBoolean("showStatusDot", true),
                )
            }.getOrDefault(ChatAvatarConfig())
        }

        fun randomizedCustom(
            currentName: String = DEFAULT_AVATAR_DISPLAY_NAME,
            random: Random = Random.Default,
        ): ChatAvatarConfig = ChatAvatarConfig(
            mode = AvatarMode.CUSTOM_HUMAN,
            displayName = currentName.trim().take(MAX_AVATAR_DISPLAY_NAME_CHARS).ifBlank { DEFAULT_AVATAR_DISPLAY_NAME },
            skinTone = AvatarSkinTone.entries.random(random),
            hairStyle = AvatarHairStyle.entries.random(random),
            hairColor = AvatarHairColor.entries.random(random),
            eyeColor = AvatarEyeColor.entries.random(random),
            expression = AvatarExpression.entries.random(random),
            accessory = AvatarAccessory.entries.random(random),
            outfitColor = AvatarOutfitColor.entries.random(random),
            backdrop = AvatarBackdrop.entries.random(random),
            frameShape = AvatarFrameShape.entries.random(random),
            ringStyle = AvatarRingStyle.entries.random(random),
            showStatusDot = true,
        )
    }
}

data class AvatarQuickPreset(
    val id: String,
    val label: String,
    val config: ChatAvatarConfig,
)

val DefaultAvatarQuickPresets: List<AvatarQuickPreset> = listOf(
    AvatarQuickPreset(
        id = "nova_studio",
        label = "Nova",
        config = ChatAvatarConfig(
            mode = AvatarMode.STUDIO_PORTRAIT,
            studioPortrait = StudioPortraitPreset.NOVA,
            lightingGrade = AvatarLightingGrade.NATURAL,
            displayName = "Nova",
            frameShape = AvatarFrameShape.CIRCLE,
            ringStyle = AvatarRingStyle.PERSONA_GLOW,
        ),
    ),
    AvatarQuickPreset(
        id = "atlas_studio",
        label = "Atlas",
        config = ChatAvatarConfig(
            mode = AvatarMode.STUDIO_PORTRAIT,
            studioPortrait = StudioPortraitPreset.ATLAS,
            lightingGrade = AvatarLightingGrade.STUDIO_COOL,
            displayName = "Atlas",
            frameShape = AvatarFrameShape.SQUIRCLE,
            ringStyle = AvatarRingStyle.PRISM_GRADIENT,
        ),
    ),
    AvatarQuickPreset(
        id = "maya_custom",
        label = "Maya",
        config = ChatAvatarConfig(
            mode = AvatarMode.CUSTOM_HUMAN,
            displayName = "Maya",
            skinTone = AvatarSkinTone.OLIVE_BRONZE,
            hairStyle = AvatarHairStyle.CURLY_CROWN,
            hairColor = AvatarHairColor.ESPRESSO,
            eyeColor = AvatarEyeColor.AMBER,
            expression = AvatarExpression.WARM_SMILE,
            accessory = AvatarAccessory.ROUND_GLASSES,
            outfitColor = AvatarOutfitColor.EMERALD,
            backdrop = AvatarBackdrop.AURORA_TEAL,
            frameShape = AvatarFrameShape.CIRCLE,
            ringStyle = AvatarRingStyle.PERSONA_GLOW,
        ),
    ),
    AvatarQuickPreset(
        id = "leo_custom",
        label = "Leo",
        config = ChatAvatarConfig(
            mode = AvatarMode.CUSTOM_HUMAN,
            displayName = "Leo",
            skinTone = AvatarSkinTone.WARM_IVORY,
            hairStyle = AvatarHairStyle.SHORT_TEXTURED,
            hairColor = AvatarHairColor.CHESTNUT,
            eyeColor = AvatarEyeColor.SAPPHIRE,
            expression = AvatarExpression.CONFIDENT_GRIN,
            accessory = AvatarAccessory.STUDIO_HEADPHONES,
            outfitColor = AvatarOutfitColor.NAVY,
            backdrop = AvatarBackdrop.COSMIC_SLATE,
            frameShape = AvatarFrameShape.SQUIRCLE,
            ringStyle = AvatarRingStyle.PRISM_GRADIENT,
        ),
    ),
    AvatarQuickPreset(
        id = "sora_custom",
        label = "Sora",
        config = ChatAvatarConfig(
            mode = AvatarMode.CUSTOM_HUMAN,
            displayName = "Sora",
            skinTone = AvatarSkinTone.PORCELAIN,
            hairStyle = AvatarHairStyle.SLEEK_BOB,
            hairColor = AvatarHairColor.MIDNIGHT_BLUE,
            eyeColor = AvatarEyeColor.EMERALD,
            expression = AvatarExpression.PLAYFUL_WINK,
            accessory = AvatarAccessory.TECH_FRAMES,
            outfitColor = AvatarOutfitColor.INDIGO,
            backdrop = AvatarBackdrop.VIOLET_NEBULA,
            frameShape = AvatarFrameShape.CIRCLE,
            ringStyle = AvatarRingStyle.PRISM_GRADIENT,
        ),
    ),
)
