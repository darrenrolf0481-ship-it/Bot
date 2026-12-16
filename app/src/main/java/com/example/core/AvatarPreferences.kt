package com.example.core

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ChatAvatarConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.avatarDataStore by preferencesDataStore(name = "grokbot_avatar_prefs")

class AvatarPreferences(private val context: Context) {

    private val avatarJsonKey = stringPreferencesKey("chat_avatar_config_json")

    val configFlow: Flow<ChatAvatarConfig> = context.avatarDataStore.data.map { prefs ->
        ChatAvatarConfig.fromJsonString(prefs[avatarJsonKey])
    }

    suspend fun saveConfig(config: ChatAvatarConfig) {
        context.avatarDataStore.edit { prefs ->
            prefs[avatarJsonKey] = config.toJsonString()
        }
    }

    suspend fun resetConfig() {
        context.avatarDataStore.edit { prefs ->
            prefs.remove(avatarJsonKey)
        }
    }
}
