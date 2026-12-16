package com.example.core

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.grokSettingsDataStore by preferencesDataStore(name = "grokbot_preferences")

enum class ThemeMode(val label: String) {
    DARK("Obsidian Dark"),
    LIGHT("Editorial Light"),
    SYSTEM("System"),
    ;

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: DARK
    }
}

class ThemePreferences(private val context: Context) {
    private val themeModeKey = stringPreferencesKey("theme_mode")

    val themeMode: Flow<ThemeMode> = context.grokSettingsDataStore.data.map { prefs ->
        ThemeMode.fromRaw(prefs[themeModeKey])
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.grokSettingsDataStore.edit { prefs ->
            prefs[themeModeKey] = mode.name
        }
    }
}
