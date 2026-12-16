package com.example.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TAG = "AiProviderPrefs"
private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
private const val KEY_ALIAS = "grokbot_openrouter_api_key_v1"
private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
private const val GCM_TAG_BITS = 128
private const val PLACEHOLDER_OPENROUTER_KEY = "MY_OPENROUTER_API_KEY"
private const val PLACEHOLDER_OMNIROUTER_KEY = "MY_OMNIROUTER_API_KEY"

const val DEFAULT_OPENROUTER_MODEL = "x-ai/grok-3-mini"
const val DEFAULT_OMNIROUTER_BASE_URL = "https://omnirouter.app/api/v1"
const val DEFAULT_OMNIROUTER_MODEL = "gpt-4o-mini"

private val ROUTER_MODEL_ID_REGEX = Regex("^[a-zA-Z0-9._:/-]{2,120}$")
private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

fun isValidOpenRouterModelId(modelId: String): Boolean =
    ROUTER_MODEL_ID_REGEX.matches(modelId.trim())

fun isValidOmniRouterModelId(modelId: String): Boolean =
    ROUTER_MODEL_ID_REGEX.matches(modelId.trim())

/**
 * Validates and normalizes an OmniRouter base URL.
 * Enforces HTTPS on public hosts only (no cleartext HTTP, no credentials in URL,
 * no query/fragment, and no loopback/private/link-local hosts).
 */
fun normalizeOmniRouterBaseUrl(rawUrl: String): String? {
    val trimmed = rawUrl.trim().trimEnd('/')
    if (trimmed.isEmpty() || trimmed.length > 240) return null

    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    if (!uri.userInfo.isNullOrEmpty() || uri.rawQuery != null || uri.rawFragment != null) return null

    val host = uri.host?.lowercase()?.trim()?.trimEnd('.') ?: return null
    if (host.isEmpty() || !host.contains('.')) return null
    if (isRestrictedHost(host)) return null

    val port = uri.port
    if (port != -1 && (port !in 1..65535)) return null

    val path = uri.rawPath.orEmpty().trimEnd('/')
    val portSegment = if (port == -1 || port == 443) "" else ":$port"
    return "https://$host$portSegment$path"
}

fun isValidOmniRouterBaseUrl(rawUrl: String): Boolean =
    normalizeOmniRouterBaseUrl(rawUrl) != null

private fun isRestrictedHost(host: String): Boolean {
    if (host == "localhost" ||
        host.endsWith(".localhost") ||
        host.endsWith(".local") ||
        host.endsWith(".internal") ||
        host.contains(':')
    ) {
        return true
    }

    val ipv4Match = IPV4_REGEX.matchEntire(host)
    if (ipv4Match != null) {
        val octets = ipv4Match.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return true
        val (a, b, _, _) = octets
        if (a == 0 || a == 10 || a == 127) return true
        if (a == 169 && b == 254) return true
        if (a == 172 && b in 16..31) return true
        if (a == 192 && b == 168) return true
        if (a == 100 && b in 64..127) return true
    }
    return false
}

data class RouterModelPreset(
    val id: String,
    val label: String,
    val isFree: Boolean = false,
)

data class OmniRouterEndpointPreset(
    val baseUrl: String,
    val label: String,
)

val OpenRouterPresetModels = listOf(
    // Free tier models
    RouterModelPreset(id = "openrouter/free", label = "Auto Free Router", isFree = true),
    RouterModelPreset(id = "nvidia/nemotron-3-ultra-550b-a55b:free", label = "Nemotron 3 Ultra", isFree = true),
    RouterModelPreset(id = "nvidia/nemotron-3.5-super-vl:free", label = "Nemotron 3.5 Vision", isFree = true),
    RouterModelPreset(id = "nvidia/nemotron-3.5-lightning:free", label = "Nemotron 3.5 Lightning", isFree = true),
    RouterModelPreset(id = "qwen/qwen3-next-80b-a3b-instruct:free", label = "Qwen 3 Next 80B", isFree = true),
    RouterModelPreset(id = "qwen/qwen3.8-27b:free", label = "Qwen 3.8 27B", isFree = true),
    RouterModelPreset(id = "google/gemma-4-31b-it:free", label = "Gemma 4 31B", isFree = true),
    RouterModelPreset(id = "meta-llama/llama-3.3-70b-instruct:free", label = "Llama 3.3 70B", isFree = true),
    RouterModelPreset(id = "deepseek/deepseek-r1:free", label = "DeepSeek R1", isFree = true),
    RouterModelPreset(id = "mistralai/mistral-small-3.1-24b-instruct:free", label = "Mistral Small 3.1", isFree = true),
    // Standard paid models
    RouterModelPreset(id = "x-ai/grok-3-mini", label = "Grok 3 Mini"),
    RouterModelPreset(id = "x-ai/grok-3", label = "Grok 3"),
    RouterModelPreset(id = "anthropic/claude-sonnet-4", label = "Claude Sonnet 4"),
    RouterModelPreset(id = "openai/gpt-4o-mini", label = "GPT-4o Mini"),
    RouterModelPreset(id = "google/gemini-2.5-flash", label = "Gemini 2.5 Flash"),
)

val OmniRouterEndpointPresets = listOf(
    OmniRouterEndpointPreset(baseUrl = "https://omnirouter.app/api/v1", label = "omnirouter.app"),
    OmniRouterEndpointPreset(baseUrl = "https://omnirouter-api.cc/v1", label = "omnirouter-api.cc"),
)

val OmniRouterPresetModels = listOf(
    // Free / auto-routed models
    RouterModelPreset(id = "auto/best-free", label = "Auto Best Free", isFree = true),
    RouterModelPreset(id = "auto/fast", label = "Auto Fast", isFree = true),
    RouterModelPreset(id = "auto/coding", label = "Auto Coding", isFree = true),
    RouterModelPreset(id = "openrouter/free", label = "OpenRouter Free", isFree = true),
    RouterModelPreset(
        id = "openrouter/nvidia/nemotron-3-ultra-550b-a55b:free",
        label = "Nemotron 3 Ultra",
        isFree = true,
    ),
    RouterModelPreset(id = "opencode-zen/deepseek-v4.1-flash-free", label = "DeepSeek V4.1 Flash", isFree = true),
    RouterModelPreset(id = "gemini/gemini-2.5-flash", label = "Gemini 2.5 Flash", isFree = true),
    // Standard models
    RouterModelPreset(id = "gpt-4o-mini", label = "GPT-4o Mini"),
    RouterModelPreset(id = "claude-sonnet-4", label = "Claude Sonnet 4"),
    RouterModelPreset(id = "deepseek-v4-pro", label = "DeepSeek V4 Pro"),
    RouterModelPreset(id = "grok-3-mini", label = "Grok 3 Mini"),
)

enum class AiProvider(val label: String, val badgeCode: String) {
    GEMINI("Built-in Gemini", ""),
    OPENROUTER("OpenRouter", "OR"),
    OMNIROUTER("OmniRouter", "OMNI"),
    ;

    companion object {
        fun fromRaw(raw: String?): AiProvider =
            entries.firstOrNull { it.name == raw } ?: GEMINI
    }
}

data class AiProviderConfig(
    val provider: AiProvider = AiProvider.GEMINI,
    val customApiKey: String = "",
    val modelId: String = DEFAULT_OPENROUTER_MODEL,
    val omniRouterApiKey: String = "",
    val omniRouterBaseUrl: String = DEFAULT_OMNIROUTER_BASE_URL,
    val omniRouterModelId: String = DEFAULT_OMNIROUTER_MODEL,
) {
    val hasCustomKey: Boolean
        get() = customApiKey.isNotBlank()

    val hasEnvironmentKey: Boolean
        get() = environmentOpenRouterKey().isNotEmpty()

    val hasEffectiveOpenRouterKey: Boolean
        get() = resolveEffectiveOpenRouterKey().isNotEmpty()

    val hasOmniRouterEnvironmentKey: Boolean
        get() = environmentOmniRouterKey().isNotEmpty()

    val hasEffectiveOmniRouterKey: Boolean
        get() = resolveEffectiveOmniRouterKey().isNotEmpty()

    fun resolveEffectiveOpenRouterKey(): String {
        val local = customApiKey.trim()
        if (local.isNotEmpty()) return local
        return environmentOpenRouterKey()
    }

    fun resolveEffectiveOmniRouterKey(): String {
        val local = omniRouterApiKey.trim()
        if (local.isNotEmpty()) return local
        return environmentOmniRouterKey()
    }

    fun resolvedModelId(): String =
        modelId.trim().ifBlank { DEFAULT_OPENROUTER_MODEL }

    fun resolvedOmniRouterBaseUrl(): String =
        normalizeOmniRouterBaseUrl(omniRouterBaseUrl) ?: DEFAULT_OMNIROUTER_BASE_URL

    fun resolvedOmniRouterModelId(): String =
        omniRouterModelId.trim().ifBlank { DEFAULT_OMNIROUTER_MODEL }

    fun activeExternalModelSummary(): String = when (provider) {
        AiProvider.OPENROUTER -> resolvedModelId()
        AiProvider.OMNIROUTER -> resolvedOmniRouterModelId()
        AiProvider.GEMINI -> ""
    }

    companion object {
        fun environmentOpenRouterKey(): String {
            val raw = BuildConfig.OPENROUTER_API_KEY.trim()
            return if (raw.isEmpty() || raw == PLACEHOLDER_OPENROUTER_KEY) "" else raw
        }

        fun environmentOmniRouterKey(): String {
            val raw = BuildConfig.OMNIROUTER_API_KEY.trim()
            return if (raw.isEmpty() || raw == PLACEHOLDER_OMNIROUTER_KEY) "" else raw
        }
    }
}

private val Context.aiProviderDataStore by preferencesDataStore(name = "grokbot_provider_prefs")

interface ProviderSettings {
    val configFlow: Flow<AiProviderConfig>
    suspend fun saveConfig(
        provider: AiProvider, openRouterApiKey: String, openRouterModelId: String,
        omniRouterApiKey: String, omniRouterBaseUrl: String, omniRouterModelId: String,
    )
}

class AiProviderPreferences(private val context: Context) : ProviderSettings {
    private val providerKey = stringPreferencesKey("ai_provider")
    private val encryptedApiKeyKey = stringPreferencesKey("openrouter_api_key_enc")
    private val modelIdKey = stringPreferencesKey("openrouter_model_id")
    private val encryptedOmniKeyKey = stringPreferencesKey("omnirouter_api_key_enc")
    private val omniBaseUrlKey = stringPreferencesKey("omnirouter_base_url")
    private val omniModelIdKey = stringPreferencesKey("omnirouter_model_id")

    override val configFlow: Flow<AiProviderConfig> = context.aiProviderDataStore.data.map { prefs ->
        val provider = AiProvider.fromRaw(prefs[providerKey])
        val encryptedKey = prefs[encryptedApiKeyKey].orEmpty()
        val decryptedKey = if (encryptedKey.isNotEmpty()) {
            AndroidKeystoreCrypto.decrypt(encryptedKey).orEmpty()
        } else {
            ""
        }
        val model = prefs[modelIdKey]?.trim().orEmpty().ifBlank { DEFAULT_OPENROUTER_MODEL }

        val encryptedOmniKey = prefs[encryptedOmniKeyKey].orEmpty()
        val decryptedOmniKey = if (encryptedOmniKey.isNotEmpty()) {
            AndroidKeystoreCrypto.decrypt(encryptedOmniKey).orEmpty()
        } else {
            ""
        }
        val omniUrl = prefs[omniBaseUrlKey]
            ?.let(::normalizeOmniRouterBaseUrl)
            ?: DEFAULT_OMNIROUTER_BASE_URL
        val omniModel = prefs[omniModelIdKey]?.trim().orEmpty().ifBlank { DEFAULT_OMNIROUTER_MODEL }

        AiProviderConfig(
            provider = provider,
            customApiKey = decryptedKey,
            modelId = model,
            omniRouterApiKey = decryptedOmniKey,
            omniRouterBaseUrl = omniUrl,
            omniRouterModelId = omniModel,
        )
    }

    override suspend fun saveConfig(
        provider: AiProvider,
        openRouterApiKey: String,
        openRouterModelId: String,
        omniRouterApiKey: String,
        omniRouterBaseUrl: String,
        omniRouterModelId: String,
    ) {
        val cleanOpenRouterKey = openRouterApiKey.trim()
        val cleanOpenRouterModel = openRouterModelId.trim().ifBlank { DEFAULT_OPENROUTER_MODEL }
        val encryptedOpenRouter = if (cleanOpenRouterKey.isNotEmpty()) {
            AndroidKeystoreCrypto.encrypt(cleanOpenRouterKey)
                ?: throw IllegalStateException("Could not securely store OpenRouter API key on this device.")
        } else {
            ""
        }

        val cleanOmniKey = omniRouterApiKey.trim()
        val cleanOmniUrl = normalizeOmniRouterBaseUrl(omniRouterBaseUrl) ?: DEFAULT_OMNIROUTER_BASE_URL
        val cleanOmniModel = omniRouterModelId.trim().ifBlank { DEFAULT_OMNIROUTER_MODEL }
        val encryptedOmni = if (cleanOmniKey.isNotEmpty()) {
            AndroidKeystoreCrypto.encrypt(cleanOmniKey)
                ?: throw IllegalStateException("Could not securely store OmniRouter API key on this device.")
        } else {
            ""
        }

        context.aiProviderDataStore.edit { prefs ->
            prefs[providerKey] = provider.name
            prefs[modelIdKey] = cleanOpenRouterModel
            if (encryptedOpenRouter.isNotEmpty()) {
                prefs[encryptedApiKeyKey] = encryptedOpenRouter
            } else {
                prefs.remove(encryptedApiKeyKey)
            }

            prefs[omniBaseUrlKey] = cleanOmniUrl
            prefs[omniModelIdKey] = cleanOmniModel
            if (encryptedOmni.isNotEmpty()) {
                prefs[encryptedOmniKeyKey] = encryptedOmni
            } else {
                prefs.remove(encryptedOmniKeyKey)
            }
        }
    }
}

private object AndroidKeystoreCrypto {
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun encrypt(plainText: String): String? {
        return try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            val ivEncoded = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataEncoded = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
            "$ivEncoded:$dataEncoded"
        } catch (e: Exception) {
            Log.e(TAG, "Failed encrypting local API key", e)
            null
        }
    }

    fun decrypt(encodedPayload: String): String? {
        return try {
            val parts = encodedPayload.split(":")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            String(plainBytes, StandardCharsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "Failed decrypting local API key", e)
            null
        }
    }
}
