package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.JarvisSettings
import com.example.model.JarvisVoice
import com.example.model.LanguagePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "jarvis_preferences"
)

class SettingsManager(private val context: Context) {

    private object Keys {
        val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
        val VOICE_NAME = stringPreferencesKey("voice_name")
        val LIVE_MODEL_NAME = stringPreferencesKey("live_model_name")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val SHOW_LIVE_TRANSCRIPTS = booleanPreferencesKey("show_live_transcripts")
    }

    val settingsFlow: Flow<JarvisSettings> = context.jarvisDataStore.data.map { prefs ->
        val languageName = prefs[Keys.PREFERRED_LANGUAGE] ?: LanguagePreference.AUTO.name
        val language = LanguagePreference.entries.firstOrNull { it.name == languageName }
            ?: LanguagePreference.AUTO
        val voice = JarvisVoice.fromApiName(
            prefs[Keys.VOICE_NAME] ?: JarvisVoice.FENRIR.apiName
        )
        val liveModel = prefs[Keys.LIVE_MODEL_NAME]
            ?.takeIf { it in JarvisSettings.SUPPORTED_LIVE_MODELS }
            ?: JarvisSettings.DEFAULT_LIVE_MODEL

        JarvisSettings(
            preferredLanguage = language,
            voice = voice,
            liveModelName = liveModel,
            memoryEnabled = prefs[Keys.MEMORY_ENABLED] ?: true,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            showLiveTranscripts = prefs[Keys.SHOW_LIVE_TRANSCRIPTS] ?: true
        )
    }

    suspend fun setPreferredLanguage(language: LanguagePreference) {
        context.jarvisDataStore.edit { prefs ->
            prefs[Keys.PREFERRED_LANGUAGE] = language.name
        }
    }

    suspend fun setVoice(voice: JarvisVoice) {
        context.jarvisDataStore.edit { prefs ->
            prefs[Keys.VOICE_NAME] = voice.apiName
        }
    }

    suspend fun setLiveModel(modelName: String) {
        val validated = modelName.takeIf { it in JarvisSettings.SUPPORTED_LIVE_MODELS }
            ?: JarvisSettings.DEFAULT_LIVE_MODEL
        context.jarvisDataStore.edit { prefs ->
            prefs[Keys.LIVE_MODEL_NAME] = validated
        }
    }

    suspend fun setMemoryEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { prefs ->
            prefs[Keys.MEMORY_ENABLED] = enabled
        }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.jarvisDataStore.edit { prefs ->
            prefs[Keys.AUTO_RECONNECT] = enabled
        }
    }

    suspend fun setShowLiveTranscripts(show: Boolean) {
        context.jarvisDataStore.edit { prefs ->
            prefs[Keys.SHOW_LIVE_TRANSCRIPTS] = show
        }
    }
}
