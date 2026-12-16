package com.example.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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

private const val TAG = "NeuralMemoryPrefs"
private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
private const val NEURAL_MEMORY_KEY_ALIAS = "grokbot_neural_memory_api_key_v1"
private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
private const val GCM_TAG_BITS = 128
private const val PLACEHOLDER_NEURAL_MEMORY_KEY = "MY_NEURAL_MEMORY_API_KEY"

const val DEFAULT_NEURAL_MEMORY_BRAIN_ID = "default"
const val DEFAULT_NEURAL_MEMORY_MAX_TOKENS = 500
const val MIN_NEURAL_MEMORY_MAX_TOKENS = 100
const val MAX_NEURAL_MEMORY_MAX_TOKENS = 2000

private val BRAIN_ID_REGEX = Regex("^[a-zA-Z0-9._-]{1,64}$")
private val NEURAL_IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

/**
 * NeuralMemory (nhadaututtheky/neural-memory) spreading-activation recall depths.
 */
enum class NeuralMemoryDepth(
    val level: Int,
    val label: String,
    val description: String,
) {
    INSTANT(0, "Instant (0)", "Direct activation lookup"),
    CONTEXT(1, "Context (1)", "Balanced spreading activation"),
    HABIT(2, "Habit (2)", "Cross-time patterns & routines"),
    DEEP(3, "Deep (3)", "Full associative & causal chains"),
    ;

    companion object {
        fun fromLevel(level: Int?): NeuralMemoryDepth =
            entries.firstOrNull { it.level == level } ?: CONTEXT
    }
}

/**
 * Typed memory categories supported by NeuralMemory's encoder.
 */
enum class NeuralMemoryType(
    val apiValue: String,
    val label: String,
) {
    FACT("fact", "Fact"),
    DECISION("decision", "Decision"),
    PREFERENCE("preference", "Preference"),
    INSIGHT("insight", "Insight"),
    WORKFLOW("workflow", "Workflow"),
    ERROR("error", "Error"),
    TODO("todo", "Todo"),
    REFERENCE("reference", "Reference"),
    CONTEXT("context", "Context"),
}

/**
 * Validates and normalizes a NeuralMemory (`nmem serve`) server base URL.
 * Enforces HTTPS on public hosts (supports custom ports like :8000 and path prefixes;
 * rejects cleartext HTTP, userinfo, query/fragment, and loopback/private/link-local hosts).
 */
fun normalizeNeuralMemoryBaseUrl(rawUrl: String): String? {
    val trimmed = rawUrl.trim().trimEnd('/')
    if (trimmed.isEmpty() || trimmed.length > 240) return null

    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    if (!uri.userInfo.isNullOrEmpty() || uri.rawQuery != null || uri.rawFragment != null) return null

    val host = uri.host?.lowercase()?.trim()?.trimEnd('.') ?: return null
    if (host.isEmpty() || !host.contains('.')) return null
    if (isRestrictedNeuralHost(host)) return null

    val port = uri.port
    if (port != -1 && port !in 1..65535) return null

    val path = uri.rawPath.orEmpty().trimEnd('/')
    val portSegment = if (port == -1 || port == 443) "" else ":$port"
    return "https://$host$portSegment$path"
}

fun isValidNeuralMemoryBaseUrl(rawUrl: String): Boolean =
    normalizeNeuralMemoryBaseUrl(rawUrl) != null

fun isValidNeuralBrainId(rawId: String): Boolean {
    val trimmed = rawId.trim()
    return trimmed.isNotEmpty() && BRAIN_ID_REGEX.matches(trimmed)
}

private fun isRestrictedNeuralHost(host: String): Boolean {
    if (host == "localhost" ||
        host.endsWith(".localhost") ||
        host.endsWith(".local") ||
        host.endsWith(".internal") ||
        host.contains(':')
    ) {
        return true
    }
    val ipv4Match = NEURAL_IPV4_REGEX.matchEntire(host)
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

data class NeuralMemoryConfig(
    val enabled: Boolean = false,
    val baseUrl: String = "",
    val apiKey: String = "",
    val brainId: String = DEFAULT_NEURAL_MEMORY_BRAIN_ID,
    val recallDepth: NeuralMemoryDepth = NeuralMemoryDepth.CONTEXT,
    val maxTokens: Int = DEFAULT_NEURAL_MEMORY_MAX_TOKENS,
    val autoRecall: Boolean = true,
    val autoEncode: Boolean = true,
) {
    val hasEnvironmentKey: Boolean
        get() = environmentApiKey().isNotEmpty()

    val normalizedBaseUrl: String?
        get() = normalizeNeuralMemoryBaseUrl(baseUrl)

    val isConfiguredAndEnabled: Boolean
        get() = enabled && normalizedBaseUrl != null

    fun resolveEffectiveApiKey(): String {
        val local = apiKey.trim()
        if (local.isNotEmpty()) return local
        return environmentApiKey()
    }

    fun resolvedBrainId(): String =
        brainId.trim().takeIf(::isValidNeuralBrainId) ?: DEFAULT_NEURAL_MEMORY_BRAIN_ID

    fun resolvedMaxTokens(): Int =
        maxTokens.coerceIn(MIN_NEURAL_MEMORY_MAX_TOKENS, MAX_NEURAL_MEMORY_MAX_TOKENS)

    companion object {
        fun environmentApiKey(): String {
            val raw = BuildConfig.NEURAL_MEMORY_API_KEY.trim()
            return if (raw.isEmpty() || raw == PLACEHOLDER_NEURAL_MEMORY_KEY) "" else raw
        }
    }
}

private val Context.neuralMemoryDataStore by preferencesDataStore(name = "grokbot_neural_memory_prefs")

class NeuralMemoryPreferences(private val context: Context) {
    private val enabledKey = booleanPreferencesKey("neural_memory_enabled")
    private val baseUrlKey = stringPreferencesKey("neural_memory_base_url")
    private val encryptedApiKeyKey = stringPreferencesKey("neural_memory_api_key_enc")
    private val brainIdKey = stringPreferencesKey("neural_memory_brain_id")
    private val depthKey = intPreferencesKey("neural_memory_recall_depth")
    private val maxTokensKey = intPreferencesKey("neural_memory_max_tokens")
    private val autoRecallKey = booleanPreferencesKey("neural_memory_auto_recall")
    private val autoEncodeKey = booleanPreferencesKey("neural_memory_auto_encode")

    val configFlow: Flow<NeuralMemoryConfig> = context.neuralMemoryDataStore.data.map { prefs ->
        val encryptedKey = prefs[encryptedApiKeyKey].orEmpty()
        val decryptedKey = if (encryptedKey.isNotEmpty()) {
            NeuralMemoryKeystoreCrypto.decrypt(encryptedKey).orEmpty()
        } else {
            ""
        }
        val storedUrl = prefs[baseUrlKey]?.let(::normalizeNeuralMemoryBaseUrl).orEmpty()
        val storedBrain = prefs[brainIdKey]?.trim().orEmpty()
            .takeIf(::isValidNeuralBrainId) ?: DEFAULT_NEURAL_MEMORY_BRAIN_ID

        NeuralMemoryConfig(
            enabled = prefs[enabledKey] ?: false,
            baseUrl = storedUrl,
            apiKey = decryptedKey,
            brainId = storedBrain,
            recallDepth = NeuralMemoryDepth.fromLevel(prefs[depthKey]),
            maxTokens = (prefs[maxTokensKey] ?: DEFAULT_NEURAL_MEMORY_MAX_TOKENS)
                .coerceIn(MIN_NEURAL_MEMORY_MAX_TOKENS, MAX_NEURAL_MEMORY_MAX_TOKENS),
            autoRecall = prefs[autoRecallKey] ?: true,
            autoEncode = prefs[autoEncodeKey] ?: true,
        )
    }

    suspend fun saveConfig(config: NeuralMemoryConfig) {
        val cleanUrl = normalizeNeuralMemoryBaseUrl(config.baseUrl).orEmpty()
        val cleanKey = config.apiKey.trim()
        val encryptedKey = if (cleanKey.isNotEmpty()) {
            NeuralMemoryKeystoreCrypto.encrypt(cleanKey)
                ?: throw IllegalStateException("Could not securely store NeuralMemory API key on this device.")
        } else {
            ""
        }
        val cleanBrainId = config.resolvedBrainId()
        val safeMaxTokens = config.resolvedMaxTokens()
        val safeEnabled = config.enabled && cleanUrl.isNotEmpty()

        context.neuralMemoryDataStore.edit { prefs ->
            prefs[enabledKey] = safeEnabled
            if (cleanUrl.isNotEmpty()) {
                prefs[baseUrlKey] = cleanUrl
            } else {
                prefs.remove(baseUrlKey)
            }
            if (encryptedKey.isNotEmpty()) {
                prefs[encryptedApiKeyKey] = encryptedKey
            } else {
                prefs.remove(encryptedApiKeyKey)
            }
            prefs[brainIdKey] = cleanBrainId
            prefs[depthKey] = config.recallDepth.level
            prefs[maxTokensKey] = safeMaxTokens
            prefs[autoRecallKey] = config.autoRecall
            prefs[autoEncodeKey] = config.autoEncode
        }
    }
}

private object NeuralMemoryKeystoreCrypto {
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(NEURAL_MEMORY_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            NEURAL_MEMORY_KEY_ALIAS,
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
            Log.e(TAG, "Failed encrypting NeuralMemory API key", e)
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
            Log.e(TAG, "Failed decrypting NeuralMemory API key", e)
            null
        }
    }
}
