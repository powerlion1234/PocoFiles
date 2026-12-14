package com.pocofiles.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pocofiles.app.data.model.SortMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "pocofiles_prefs")

enum class AiProviderType(val label: String) {
    GEMINI("Gemini"),
    OPENAI("OpenAI"),
    CLAUDE("Claude")
}

data class AppSettings(
    val sortMode: SortMode = SortMode.NAME,
    val sortAscending: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val useTrashBin: Boolean = true,
    val githubToken: String = "",
    val githubDefaultOwner: String = "",
    val aiProvider: AiProviderType = AiProviderType.GEMINI,
    val aiApiKey: String = ""
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val SORT_MODE = stringPreferencesKey("sort_mode")
        val SORT_ASCENDING = booleanPreferencesKey("sort_ascending")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val USE_TRASH = booleanPreferencesKey("use_trash")
        val GITHUB_TOKEN = stringPreferencesKey("github_token")
        val GITHUB_OWNER = stringPreferencesKey("github_owner")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val modeName = prefs[Keys.SORT_MODE] ?: SortMode.NAME.name
        val sortMode = runCatching { SortMode.valueOf(modeName) }.getOrDefault(SortMode.NAME)
        val providerName = prefs[Keys.AI_PROVIDER] ?: AiProviderType.GEMINI.name
        val aiProvider = runCatching { AiProviderType.valueOf(providerName) }
            .getOrDefault(AiProviderType.GEMINI)

        AppSettings(
            sortMode = sortMode,
            sortAscending = prefs[Keys.SORT_ASCENDING] ?: true,
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN] ?: false,
            useTrashBin = prefs[Keys.USE_TRASH] ?: true,
            githubToken = prefs[Keys.GITHUB_TOKEN] ?: "",
            githubDefaultOwner = prefs[Keys.GITHUB_OWNER] ?: "",
            aiProvider = aiProvider,
            aiApiKey = prefs[Keys.AI_API_KEY] ?: ""
        )
    }

    suspend fun setSortMode(mode: SortMode) {
        context.dataStore.edit { it[Keys.SORT_MODE] = mode.name }
    }

    suspend fun setSortAscending(ascending: Boolean) {
        context.dataStore.edit { it[Keys.SORT_ASCENDING] = ascending }
    }

    suspend fun setShowHiddenFiles(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_HIDDEN] = show }
    }

    suspend fun setUseTrashBin(useTrash: Boolean) {
        context.dataStore.edit { it[Keys.USE_TRASH] = useTrash }
    }

    suspend fun setGitHubConfig(token: String, defaultOwner: String) {
        context.dataStore.edit {
            it[Keys.GITHUB_TOKEN] = token.trim()
            it[Keys.GITHUB_OWNER] = defaultOwner.trim()
        }
    }

    suspend fun setAiConfig(provider: AiProviderType, apiKey: String) {
        context.dataStore.edit {
            it[Keys.AI_PROVIDER] = provider.name
            it[Keys.AI_API_KEY] = apiKey.trim()
        }
    }
}
