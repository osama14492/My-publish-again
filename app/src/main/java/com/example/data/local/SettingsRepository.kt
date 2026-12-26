package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AiModelOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "studio_settings"
)

data class AppSettings(
    val selectedModelId: String = AiModelOption.GEMINI_4_HYDROGEN.modelId,
    val githubToken: String = "",
    val lastProjectId: String = ""
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val SELECTED_MODEL = stringPreferencesKey("selected_model_id")
        val GITHUB_TOKEN = stringPreferencesKey("github_token")
        val LAST_PROJECT_ID = stringPreferencesKey("last_project_doc_id")
    }

    val settingsFlow: Flow<AppSettings> = context.studioDataStore.data.map { prefs ->
        AppSettings(
            selectedModelId = prefs[Keys.SELECTED_MODEL]
                ?: AiModelOption.GEMINI_4_HYDROGEN.modelId,
            githubToken = prefs[Keys.GITHUB_TOKEN].orEmpty(),
            lastProjectId = prefs[Keys.LAST_PROJECT_ID].orEmpty()
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun setSelectedModel(modelId: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.SELECTED_MODEL] = modelId
        }
    }

    suspend fun setGitHubToken(token: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.GITHUB_TOKEN] = token.trim()
        }
    }

    suspend fun setLastProjectId(projectId: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.LAST_PROJECT_ID] = projectId
        }
    }
}
