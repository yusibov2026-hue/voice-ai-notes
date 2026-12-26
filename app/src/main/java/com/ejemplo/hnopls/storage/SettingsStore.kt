package com.ejemplo.hnopls.storage

import android.content.Context
import com.ejemplo.hnopls.model.AppLanguage
import com.ejemplo.hnopls.model.AppSettings
import com.ejemplo.hnopls.model.GeminiModels
import com.ejemplo.hnopls.model.SummaryStyle
import com.ejemplo.hnopls.model.ThemeMode
import com.ejemplo.hnopls.model.TranscriptionEngine

class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("voice_ai_prefs", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        appLanguage = AppLanguage.fromId(prefs.getString(KEY_APP_LANG, AppLanguage.AUTO.id)),
        themeMode = ThemeMode.fromId(prefs.getString(KEY_THEME, ThemeMode.LIGHT.id)),
        accentId = prefs.getString(KEY_ACCENT, "olive") ?: "olive",
        groqApiKey = prefs.getString(KEY_GROQ, "") ?: "",
        geminiApiKey = prefs.getString(KEY_GEMINI, "") ?: "",
        transcriptionEngine = TranscriptionEngine.fromId(
            prefs.getString(KEY_ENGINE, TranscriptionEngine.GROQ_WHISPER.id)
        ),
        geminiModel = prefs.getString(KEY_GEMINI_MODEL, GeminiModels.DEFAULT) ?: GeminiModels.DEFAULT,
        summaryStyle = SummaryStyle.fromId(prefs.getString(KEY_STYLE, SummaryStyle.BALANCED.id)),
        languageCode = prefs.getString(KEY_LANG, "auto") ?: "auto",
        autoProcessAfterRecord = prefs.getBoolean(KEY_AUTO_PROCESS, true)
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_APP_LANG, settings.appLanguage.id)
            .putString(KEY_THEME, settings.themeMode.id)
            .putString(KEY_ACCENT, settings.accentId)
            .putString(KEY_GROQ, settings.groqApiKey.trim())
            .putString(KEY_GEMINI, settings.geminiApiKey.trim())
            .putString(KEY_ENGINE, settings.transcriptionEngine.id)
            .putString(KEY_GEMINI_MODEL, settings.geminiModel)
            .putString(KEY_STYLE, settings.summaryStyle.id)
            .putString(KEY_LANG, settings.languageCode)
            .putBoolean(KEY_AUTO_PROCESS, settings.autoProcessAfterRecord)
            .apply()
    }

    companion object {
        private const val KEY_APP_LANG = "app_language"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_ACCENT = "accent_id"
        private const val KEY_GROQ = "groq_api_key"
        private const val KEY_GEMINI = "gemini_api_key"
        private const val KEY_ENGINE = "transcription_engine"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_STYLE = "summary_style"
        private const val KEY_LANG = "language_code"
        private const val KEY_AUTO_PROCESS = "auto_process"
    }
}
