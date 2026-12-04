package com.nexaforge.studio.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nexaforge.studio.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.nexaPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nexaforge_preferences"
)

class AppPreferencesStore(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.nexaPreferencesDataStore)

    private object Keys {
        val ACTIVE_PROJECT_ID = stringPreferencesKey("active_project_id")
        val SAVE_HISTORY = booleanPreferencesKey("save_history_enabled")
        val EXPORT_MEDIASTORE_DEFAULT = booleanPreferencesKey("export_mediastore_default")
        val EXCLUDE_PHOTOS_CODE_EXPORT = booleanPreferencesKey("exclude_photos_code_export")
        val LOW_MEMORY_PROFILE = booleanPreferencesKey("low_memory_profile_enabled")
        val SAVED_PROMPT_POSITIVE = stringPreferencesKey("saved_prompt_positive")
        val SAVED_PROMPT_NEGATIVE = stringPreferencesKey("saved_prompt_negative")
        val PROMPT_HISTORY_JSON = stringPreferencesKey("prompt_history_json")
    }

    val preferencesFlow: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserPreferences(
                activeProjectId = prefs[Keys.ACTIVE_PROJECT_ID],
                saveHistoryEnabled = prefs[Keys.SAVE_HISTORY] ?: true,
                exportToMediaStoreByDefault = prefs[Keys.EXPORT_MEDIASTORE_DEFAULT] ?: false,
                excludePersonalPhotosFromCodeExports = prefs[Keys.EXCLUDE_PHOTOS_CODE_EXPORT] ?: true,
                lowMemoryProfileEnabled = prefs[Keys.LOW_MEMORY_PROFILE] ?: true,
                savedPositivePrompt = prefs[Keys.SAVED_PROMPT_POSITIVE] ?: "",
                savedNegativePrompt = prefs[Keys.SAVED_PROMPT_NEGATIVE] ?: "",
                promptHistoryJson = prefs[Keys.PROMPT_HISTORY_JSON] ?: "[]"
            )
        }

    suspend fun getSnapshot(): UserPreferences = preferencesFlow.first()

    suspend fun setActiveProjectId(projectId: String?) {
        dataStore.edit { prefs ->
            if (projectId.isNullOrBlank()) {
                prefs.remove(Keys.ACTIVE_PROJECT_ID)
            } else {
                prefs[Keys.ACTIVE_PROJECT_ID] = projectId
            }
        }
    }

    suspend fun setSaveHistoryEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[Keys.SAVE_HISTORY] = enabled }
    }

    suspend fun setExportToMediaStoreByDefault(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[Keys.EXPORT_MEDIASTORE_DEFAULT] = enabled }
    }

    suspend fun setExcludePersonalPhotosFromCodeExports(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[Keys.EXCLUDE_PHOTOS_CODE_EXPORT] = enabled }
    }

    suspend fun setLowMemoryProfileEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[Keys.LOW_MEMORY_PROFILE] = enabled }
    }

    suspend fun saveStudioPrompt(positive: String, negative: String, historyJson: String) {
        dataStore.edit { prefs ->
            prefs[Keys.SAVED_PROMPT_POSITIVE] = positive
            prefs[Keys.SAVED_PROMPT_NEGATIVE] = negative
            prefs[Keys.PROMPT_HISTORY_JSON] = historyJson
        }
    }
}
