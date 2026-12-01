package com.example.herdmanagementmobile.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.reminderDataStore by preferencesDataStore(name = "reminders")

/**
 * @property enabled codzienne przypomnienia o terminach zgłoszeń i końcu karencji.
 * @property permissionAsked czy aplikacja zapytała już o zgodę na powiadomienia
 *   (Android 13+) — pytanie przy starcie pada tylko raz.
 */
data class ReminderSettings(
    val enabled: Boolean = true,
    val permissionAsked: Boolean = false,
)

@Singleton
class ReminderSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val enabledKey = booleanPreferencesKey("enabled")
    private val askedKey = booleanPreferencesKey("permission_asked")

    val settings: Flow<ReminderSettings> = context.reminderDataStore.data.map { prefs ->
        ReminderSettings(
            enabled = prefs[enabledKey] ?: true,
            permissionAsked = prefs[askedKey] ?: false,
        )
    }

    suspend fun current(): ReminderSettings = settings.first()

    suspend fun setEnabled(enabled: Boolean) {
        context.reminderDataStore.edit { it[enabledKey] = enabled }
    }

    suspend fun markPermissionAsked() {
        context.reminderDataStore.edit { it[askedKey] = true }
    }
}
