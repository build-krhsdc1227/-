package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.SupportedLanguages
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "jimaku_preferences")

data class UserPreferences(
    val defaultSourceLanguage: String = SupportedLanguages.AUTO_CODE,
    val defaultTargetLanguage: String = "ja",
    val subtitleFontSizeSp: Float = 15f,
    val showSubtitleBackground: Boolean = true,
    val whisperPromptHint: String = "",
    val useOnDeviceTranslation: Boolean = false,
    val liveAiEngine: String = "CLOUD_GEMINI",
    val liveOverlayEnabled: Boolean = true,
    val transcriptionOnly: Boolean = false
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val DEFAULT_SOURCE_LANG = stringPreferencesKey("default_source_lang")
        val DEFAULT_TARGET_LANG = stringPreferencesKey("default_target_lang")
        val SUBTITLE_FONT_SIZE = floatPreferencesKey("subtitle_font_size")
        val SHOW_SUBTITLE_BG = booleanPreferencesKey("show_subtitle_bg")
        val WHISPER_PROMPT_HINT = stringPreferencesKey("whisper_prompt_hint")
        val USE_ON_DEVICE_TRANSLATION = booleanPreferencesKey("use_on_device_translation")
        val LIVE_AI_ENGINE = stringPreferencesKey("live_ai_engine")
        val LIVE_OVERLAY_ENABLED = booleanPreferencesKey("live_overlay_enabled")
        val TRANSCRIPTION_ONLY = booleanPreferencesKey("transcription_only")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            defaultSourceLanguage = prefs[Keys.DEFAULT_SOURCE_LANG] ?: SupportedLanguages.AUTO_CODE,
            defaultTargetLanguage = prefs[Keys.DEFAULT_TARGET_LANG] ?: "ja",
            subtitleFontSizeSp = (prefs[Keys.SUBTITLE_FONT_SIZE] ?: 15f).coerceIn(11f, 24f),
            showSubtitleBackground = prefs[Keys.SHOW_SUBTITLE_BG] ?: true,
            whisperPromptHint = prefs[Keys.WHISPER_PROMPT_HINT] ?: "",
            useOnDeviceTranslation = prefs[Keys.USE_ON_DEVICE_TRANSLATION] ?: false,
            liveAiEngine = prefs[Keys.LIVE_AI_ENGINE] ?: "CLOUD_GEMINI",
            liveOverlayEnabled = prefs[Keys.LIVE_OVERLAY_ENABLED] ?: true,
            transcriptionOnly = prefs[Keys.TRANSCRIPTION_ONLY] ?: false
        )
    }

    suspend fun setDefaultSourceLanguage(code: String) {
        context.dataStore.edit { it[Keys.DEFAULT_SOURCE_LANG] = code }
    }

    suspend fun setDefaultTargetLanguage(code: String) {
        context.dataStore.edit { it[Keys.DEFAULT_TARGET_LANG] = code }
    }

    suspend fun setSubtitleFontSize(sizeSp: Float) {
        context.dataStore.edit { it[Keys.SUBTITLE_FONT_SIZE] = sizeSp.coerceIn(11f, 24f) }
    }

    suspend fun setShowSubtitleBackground(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_SUBTITLE_BG] = show }
    }

    suspend fun setWhisperPromptHint(hint: String) {
        context.dataStore.edit { it[Keys.WHISPER_PROMPT_HINT] = hint.trim().take(240) }
    }

    suspend fun setUseOnDeviceTranslation(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_ON_DEVICE_TRANSLATION] = enabled }
    }

    suspend fun setLiveAiEngine(engineName: String) {
        context.dataStore.edit { it[Keys.LIVE_AI_ENGINE] = engineName }
    }

    suspend fun setLiveOverlayEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LIVE_OVERLAY_ENABLED] = enabled }
    }

    suspend fun setTranscriptionOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TRANSCRIPTION_ONLY] = enabled }
    }
}
