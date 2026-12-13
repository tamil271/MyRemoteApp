package com.universalremote.core.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "remote_settings")

enum class ThemePreference {
    SYSTEM, LIGHT, DARK
}

data class UserPreferences(
    val onboardingCompleted: Boolean = false,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val hapticFeedbackEnabled: Boolean = true,
    val lastSelectedDeviceId: String? = null,
    val lastSelectedRoomId: String? = null,
    val cloudBackupEnabled: Boolean = false
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val preferences: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val themeName = prefs[KEY_THEME] ?: ThemePreference.SYSTEM.name
        val theme = runCatching { ThemePreference.valueOf(themeName) }
            .getOrDefault(ThemePreference.SYSTEM)
        UserPreferences(
            onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: false,
            themePreference = theme,
            hapticFeedbackEnabled = prefs[KEY_HAPTIC_ENABLED] ?: true,
            lastSelectedDeviceId = prefs[KEY_LAST_DEVICE_ID],
            lastSelectedRoomId = prefs[KEY_LAST_ROOM_ID],
            cloudBackupEnabled = prefs[KEY_CLOUD_BACKUP_ENABLED] ?: false
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[KEY_ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        context.dataStore.edit { it[KEY_THEME] = theme.name }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HAPTIC_ENABLED] = enabled }
    }

    suspend fun setLastSelectedDeviceId(deviceId: String?) {
        context.dataStore.edit {
            if (deviceId == null) it.remove(KEY_LAST_DEVICE_ID) else it[KEY_LAST_DEVICE_ID] = deviceId
        }
    }

    suspend fun setLastSelectedRoomId(roomId: String?) {
        context.dataStore.edit {
            if (roomId == null) it.remove(KEY_LAST_ROOM_ID) else it[KEY_LAST_ROOM_ID] = roomId
        }
    }

    suspend fun setCloudBackupEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_CLOUD_BACKUP_ENABLED] = enabled }
    }

    private companion object {
        val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val KEY_THEME = stringPreferencesKey("theme_preference")
        val KEY_HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val KEY_LAST_DEVICE_ID = stringPreferencesKey("last_device_id")
        val KEY_LAST_ROOM_ID = stringPreferencesKey("last_room_id")
        val KEY_CLOUD_BACKUP_ENABLED = booleanPreferencesKey("cloud_backup_enabled")
    }
}
