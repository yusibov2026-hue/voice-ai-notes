package com.ejemplo.hnopls.model

import org.json.JSONArray
import org.json.JSONObject

enum class AppLanguage(val id: String) {
    AUTO("auto"),
    ENGLISH("en"),
    RUSSIAN("ru");

    companion object {
        fun fromId(id: String?): AppLanguage = values().firstOrNull { it.id == id } ?: AUTO
    }
}

enum class ThemeMode(val id: String) {
    LIGHT("light"),
    DARK("dark"),
    SYSTEM("system");

    companion object {
        fun fromId(id: String?): ThemeMode = values().firstOrNull { it.id == id } ?: LIGHT
    }
}

enum class TranscriptionEngine(val id: String) {
    GROQ_WHISPER("groq"),
    GEMINI_AUDIO("gemini");

    companion object {
        fun fromId(id: String?): TranscriptionEngine = values().firstOrNull { it.id == id } ?: GROQ_WHISPER
    }
}

enum class SummaryStyle(val id: String) {
    BALANCED("balanced"),
    BRIEF("brief"),
    DETAILED("detailed"),
    LECTURE("lecture"),
    MEETING("meeting");

    companion object {
        fun fromId(id: String?): SummaryStyle = values().firstOrNull { it.id == id } ?: BALANCED
    }
}

data class AccentPalette(
    val id: String,
    val startColor: Int,
    val endColor: Int,
    val darkAccent: Int
)

object AccentPalettes {
    val ALL = listOf(
        AccentPalette("olive", 0xFF658425.toInt(), 0xFF465E16.toInt(), 0xFF8AB03A.toInt()),
        AccentPalette("sage", 0xFF2D7D6E.toInt(), 0xFF1D594E.toInt(), 0xFF48A997.toInt()),
        AccentPalette("slate", 0xFF3B6790.toInt(), 0xFF264666.toInt(), 0xFF6096C7.toInt()),
        AccentPalette("terracotta", 0xFFC26438.toInt(), 0xFF964823.toInt(), 0xFFDF8255.toInt()),
        AccentPalette("plum", 0xFF7D4E7A.toInt(), 0xFF593457.toInt(), 0xFFA974A6.toInt()),
        AccentPalette("amber", 0xFFD47D22.toInt(), 0xFFA35C14.toInt(), 0xFFEB9B45.toInt())
    )

    fun byId(id: String?): AccentPalette = ALL.firstOrNull { it.id == id } ?: ALL.first()
}

data class ActionItem(
    val text: String,
    val done: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("text", text)
        put("done", done)
    }

    companion object {
        fun fromJson(obj: JSONObject): ActionItem = ActionItem(
            text = obj.optString("text", ""),
            done = obj.optBoolean("done", false)
        )
    }
}

data class RecordingNote(
    val id: String,
    val title: String,
    val audioPath: String,
    val createdAt: Long,
    val durationMs: Long,
    val category: String = "general",
    val isFavorite: Boolean = false,
    val transcript: String = "",
    val summary: String = "",
    val keyPoints: List<String> = emptyList(),
    val actionItems: List<ActionItem> = emptyList(),
    val transcriptionEngineUsed: String = "",
    val summaryStyleUsed: String = "",
    val waveformPeaks: List<Float> = emptyList()
) {
    val hasAiSummary: Boolean
        get() = summary.isNotBlank() || keyPoints.isNotEmpty() || actionItems.isNotEmpty()

    val hasTranscript: Boolean
        get() = transcript.isNotBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("audioPath", audioPath)
        put("createdAt", createdAt)
        put("durationMs", durationMs)
        put("category", category)
        put("isFavorite", isFavorite)
        put("transcript", transcript)
        put("summary", summary)
        put("keyPoints", JSONArray().apply { keyPoints.forEach { put(it) } })
        put("actionItems", JSONArray().apply { actionItems.forEach { put(it.toJson()) } })
        put("transcriptionEngineUsed", transcriptionEngineUsed)
        put("summaryStyleUsed", summaryStyleUsed)
        put("waveformPeaks", JSONArray().apply { waveformPeaks.forEach { put(it.toDouble()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): RecordingNote {
            val kpArr = obj.optJSONArray("keyPoints")
            val keyPoints = mutableListOf<String>()
            if (kpArr != null) {
                for (i in 0 until kpArr.length()) {
                    val v = kpArr.optString(i).trim()
                    if (v.isNotEmpty()) keyPoints.add(v)
                }
            }
            val aiArr = obj.optJSONArray("actionItems")
            val actions = mutableListOf<ActionItem>()
            if (aiArr != null) {
                for (i in 0 until aiArr.length()) {
                    val item = aiArr.optJSONObject(i)
                    if (item != null) actions.add(ActionItem.fromJson(item))
                }
            }
            val wfArr = obj.optJSONArray("waveformPeaks")
            val peaks = mutableListOf<Float>()
            if (wfArr != null) {
                for (i in 0 until wfArr.length()) {
                    peaks.add(wfArr.optDouble(i, 0.15).toFloat().coerceIn(0.05f, 1f))
                }
            }
            return RecordingNote(
                id = obj.optString("id"),
                title = obj.optString("title", "Voice Note"),
                audioPath = obj.optString("audioPath", ""),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                durationMs = obj.optLong("durationMs", 0L),
                category = obj.optString("category", "general"),
                isFavorite = obj.optBoolean("isFavorite", false),
                transcript = obj.optString("transcript", ""),
                summary = obj.optString("summary", ""),
                keyPoints = keyPoints,
                actionItems = actions,
                transcriptionEngineUsed = obj.optString("transcriptionEngineUsed", ""),
                summaryStyleUsed = obj.optString("summaryStyleUsed", ""),
                waveformPeaks = peaks
            )
        }
    }
}

data class AiSummaryResult(
    val title: String,
    val category: String,
    val summary: String,
    val keyPoints: List<String>,
    val actionItems: List<String>
)

object GeminiModels {
    val DEFAULT_LIST = listOf(
        "gemini-helium",
        "gemini-3.5-flash-lite",
        "gemini-3.1-flash-lite",
        "gemini-4-neon",
        "gemini-4-carbon",
        "gemini-3.8-flash"
    )
    const val DEFAULT = "gemini-helium"
}

data class AppSettings(
    val appLanguage: AppLanguage = AppLanguage.AUTO,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val accentId: String = "olive",
    val groqApiKey: String = "",
    val geminiApiKey: String = "",
    val transcriptionEngine: TranscriptionEngine = TranscriptionEngine.GROQ_WHISPER,
    val geminiModel: String = GeminiModels.DEFAULT,
    val summaryStyle: SummaryStyle = SummaryStyle.BALANCED,
    val languageCode: String = "auto",
    val autoProcessAfterRecord: Boolean = true
)
