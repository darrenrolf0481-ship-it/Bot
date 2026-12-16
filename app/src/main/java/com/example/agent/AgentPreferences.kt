package com.example.agent

import com.example.core.*
import com.example.model.*
import com.example.ui.chat.ChatViewModel
import kotlinx.coroutines.flow.first
import org.json.JSONObject

internal fun AgentTools.registerPreferences(vm: ChatViewModel, theme: ThemePreferences) {
    tool("settings", "Read provider, profile, memory, theme and avatar. Credentials are write-only.") {
        val provider = vm.providerPreferences.configFlow.first()
        val memory = vm.neuralMemoryPreferences.configFlow.first()
        val profile = vm.repository.observeUserProfile(vm.currentUserId).first()
        json(
            "provider" to provider.provider.name,
            "openRouterModel" to provider.resolvedModelId(), "openRouterKeySet" to provider.hasEffectiveOpenRouterKey,
            "omniRouterModel" to provider.resolvedOmniRouterModelId(),
            "omniRouterUrl" to provider.resolvedOmniRouterBaseUrl(), "omniRouterKeySet" to provider.hasEffectiveOmniRouterKey,
            "defaultPersona" to profile?.defaultPersona, "instructions" to profile?.customInstructions,
            "theme" to theme.themeMode.first().name,
            "avatar" to JSONObject(vm.avatarPreferences.configFlow.first().toJsonString()),
            "memory" to json("enabled" to memory.enabled, "baseUrl" to memory.baseUrl,
                "brainId" to memory.brainId, "keySet" to memory.resolveEffectiveApiKey().isNotEmpty(),
                "depth" to memory.recallDepth.name, "maxTokens" to memory.maxTokens,
                "autoRecall" to memory.autoRecall, "autoEncode" to memory.autoEncode),
        )
    }

    tool("set_profile", "Save default persona and instructions for future chats.",
        choice<BotPersona>("defaultPersona"), string("instructions", max = 600, allowEmpty = true)) {
        val persona = enumValueOf<BotPersona>(getString("defaultPersona"))
        val text = getString("instructions").trim()
        vm.repository.updateUserPreferences(vm.currentUserId, persona, text).getOrThrow()
        vm.userProfile.first { it?.defaultPersona == persona.name && it.customInstructions == text }
        if (vm.uiState.value.activeThreadId == null) vm.setSelectedPersona(persona)
        JSONObject()
    }
    tool("set_theme", "Set appearance.", choice<ThemeMode>("theme")) {
        theme.setThemeMode(enumValueOf(getString("theme")))
        JSONObject()
    }
    tool("set_avatar", "Patch the chat companion's appearance.",
        choice<AvatarMode>("mode", false), choice<StudioPortraitPreset>("studioPortrait", false),
        choice<AvatarLightingGrade>("lightingGrade", false), string("displayName", false, MAX_AVATAR_DISPLAY_NAME_CHARS),
        choice<AvatarSkinTone>("skinTone", false), choice<AvatarHairStyle>("hairStyle", false),
        choice<AvatarHairColor>("hairColor", false), choice<AvatarEyeColor>("eyeColor", false),
        choice<AvatarExpression>("expression", false), choice<AvatarAccessory>("accessory", false),
        choice<AvatarOutfitColor>("outfitColor", false), choice<AvatarBackdrop>("backdrop", false),
        choice<AvatarFrameShape>("frameShape", false), choice<AvatarRingStyle>("ringStyle", false),
        flag("showStatusDot", false)) {
        val current = JSONObject(vm.avatarPreferences.configFlow.first().toJsonString())
        keys().forEach { current.put(it, get(it)) }
        val updated = ChatAvatarConfig.fromJsonString(current.toString())
        vm.avatarPreferences.saveConfig(updated)
        JSONObject(updated.toJsonString())
    }

    val apiKey = string("apiKey", false, 4096, allowEmpty = true)
    val baseUrl = string("baseUrl", false, 240)
    tool("set_provider", "Choose AI and optionally set its model or key. baseUrl applies to OmniRouter. Empty key clears local override.",
        choice<AiProvider>("provider"), string("model", false, 120), apiKey, baseUrl) {
        val old = vm.providerPreferences.configFlow.first()
        val provider = enumValueOf<AiProvider>(getString("provider"))
        val updated = when (provider) {
            AiProvider.GEMINI -> {
                if (vm.local) invalid("Gemini requires a Firebase build.")
                if (length() > 1) invalid("Gemini accepts no router arguments.")
                old.copy(provider = provider)
            }
            AiProvider.OPENROUTER -> {
                if (has("baseUrl")) invalid("OpenRouter uses a fixed endpoint.")
                val model = optString("model", old.modelId).trim()
                if (!isValidOpenRouterModelId(model)) invalid("Invalid model ID.")
                old.copy(provider = provider, modelId = model, customApiKey = optString("apiKey", old.customApiKey).trim())
            }
            AiProvider.OMNIROUTER -> {
                val url = normalizeOmniRouterBaseUrl(optString("baseUrl", old.omniRouterBaseUrl))
                    ?: invalid("Use a valid public HTTPS URL.")
                val model = optString("model", old.omniRouterModelId).trim()
                if (!isValidOmniRouterModelId(model)) invalid("Invalid model ID.")
                val key = optString("apiKey", old.omniRouterApiKey).trim()
                if (url != old.omniRouterBaseUrl && !has("apiKey")) invalid("Supply the new endpoint's key.")
                if (url != old.omniRouterBaseUrl && old.hasOmniRouterEnvironmentKey) {
                    invalid("Change endpoints in Settings when a build-time key is present.")
                }
                old.copy(provider = provider, omniRouterBaseUrl = url, omniRouterModelId = model, omniRouterApiKey = key)
            }
        }
        vm.providerPreferences.saveConfig(provider, updated.customApiKey, updated.modelId,
            updated.omniRouterApiKey, updated.omniRouterBaseUrl, updated.omniRouterModelId)
        json("provider" to provider.name)
    }

    tool("set_memory", "Patch NeuralMemory settings. Changing URL requires a new key (empty for anonymous).",
        flag("enabled", false), baseUrl, apiKey, string("brainId", false, 64),
        choice<NeuralMemoryDepth>("depth", false),
        count("maxTokens", MIN_NEURAL_MEMORY_MAX_TOKENS, MAX_NEURAL_MEMORY_MAX_TOKENS),
        flag("autoRecall", false), flag("autoEncode", false)) {
        val old = vm.neuralMemoryPreferences.configFlow.first()
        val url = if (has("baseUrl")) normalizeNeuralMemoryBaseUrl(getString("baseUrl"))
            ?: invalid("Use a valid public HTTPS URL.") else old.baseUrl
        val brain = optString("brainId", old.brainId).trim()
        if (!isValidNeuralBrainId(brain)) invalid("Invalid brain ID.")
        if (url != old.baseUrl && !has("apiKey")) invalid("Supply the new endpoint's key.")
        if (url != old.baseUrl && old.hasEnvironmentKey) invalid("Change endpoints in Settings when a build-time key is present.")
        val config = old.copy(enabled = optBoolean("enabled", old.enabled), baseUrl = url, brainId = brain,
            apiKey = optString("apiKey", old.apiKey).trim(), recallDepth = choice("depth", old.recallDepth),
            maxTokens = optInt("maxTokens", old.maxTokens), autoEncode = optBoolean("autoEncode", old.autoEncode),
            autoRecall = optBoolean("autoRecall", old.autoRecall))
        if (config.enabled && !config.isConfiguredAndEnabled) invalid("Set baseUrl before enabling memory.")
        vm.neuralMemoryPreferences.saveConfig(config)
        JSONObject()
    }
}
