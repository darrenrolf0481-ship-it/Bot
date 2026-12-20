package com.example.agent

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.officeBackgroundDataStore by preferencesDataStore(name = "grokbot_office_background")

/**
 * Persists Darren's opt-in preference for keeping GrokBot Office alive in the background
 * overnight so Mama and Seven's scheduled tasks can reach active 127.0.0.1 lanes & Sister Notepad.
 *
 * Strictly OFF by default. Never stores Office ports or tokens (those remain RAM-only).
 */
internal class OfficeBackgroundPreferences(private val context: Context) {
    private val alwaysOnKey = booleanPreferencesKey("always_on_background_enabled")

    val alwaysOnEnabledFlow: Flow<Boolean> = context.officeBackgroundDataStore.data.map { prefs ->
        prefs[alwaysOnKey] ?: false
    }

    suspend fun setAlwaysOnEnabled(enabled: Boolean) {
        context.officeBackgroundDataStore.edit { prefs ->
            prefs[alwaysOnKey] = enabled
        }
    }
}
