package com.ejemplo.hnopls.api

import android.util.Base64
import com.ejemplo.hnopls.i18n.AppStrings
import com.ejemplo.hnopls.model.AiSummaryResult
import com.ejemplo.hnopls.model.AppSettings
import com.ejemplo.hnopls.model.SummaryStyle
import com.ejemplo.hnopls.model.TranscriptionEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class AiException(message: String) : Exception(message)

object AiClient {

    data class PipelineOutput(
        val transcript: String,
        val engineUsed: String,
        val summary: AiSummaryResult
    )

    fun processRecording(
        audioFile: File,
        settings: AppSettings,
        strings: AppStrings,
        styleOverride: SummaryStyle? = null,
        onStage: (String) -> Unit
    ): PipelineOutput {
        val style = styleOverride ?: settings.summaryStyle
        val hasGroq = settings.groqApiKey.isNotBlank()
        val hasGemini = settings.geminiApiKey.isNotBlank()

        if (!hasGroq && !hasGemini) {
            throw AiException(strings.errNoKeys)
        }

        val useGroq = when (settings.transcriptionEngine) {
            TranscriptionEngine.GROQ_WHISPER -> hasGroq
            TranscriptionEngine.GEMINI_AUDIO -> !hasGemini && hasGroq
        }

        val transcript: String
        val engineUsed: String
        if (useGroq) {
            onStage(strings.stageGroqWhisper)
            val groqResult = try {
                transcribeWithGroqWhisper(
                    audioFile = audioFile,
                    apiKey = settings.groqApiKey.trim(),
                    languageCode = settings.languageCode,
                    strings = strings
                ) to "Groq Whisper"
            } catch (groqErr: Exception) {
                if (hasGemini) {
                    onStage(strings.stageGeminiAudio)
                    transcribeWithGemini(
                        audioFile = audioFile,
                        apiKey = settings.geminiApiKey.trim(),
                        model = settings.geminiModel,
                        languageCode = settings.languageCode,
                        strings = strings
                    ) to "Gemini Audio"
                } else {
                    throw groqErr
                }
            }
            transcript = groqResult.first
            engineUsed = groqResult.second
        } else {
            onStage(strings.stageGeminiAudio)
            val geminiResult = try {
                transcribeWithGemini(
                    audioFile = audioFile,
                    apiKey = settings.geminiApiKey.trim(),
                    model = settings.geminiModel,
                    languageCode = settings.languageCode,
                    strings = strings
                ) to "Gemini Audio"
            } catch (geminiErr: Exception) {
                if (hasGroq) {
                    onStage(strings.stageGroqWhisper)
                    transcribeWithGroqWhisper(
                        audioFile = audioFile,
                        apiKey = settings.groqApiKey.trim(),
                        languageCode = settings.languageCode,
                        strings = strings
                    ) to "Groq Whisper"
                } else {
                    throw geminiErr
                }
            }
            transcript = geminiResult.first
            engineUsed = geminiResult.second
        }

        if (transcript.isBlank()) {
            throw AiException(strings.errEmptySpeech)
        }

        val summary = if (hasGemini) {
            onStage(strings.stageGeminiSummary)
            try {
                summarizeWithGemini(
                    transcript = transcript,
                    apiKey = settings.geminiApiKey.trim(),
                    model = settings.geminiModel,
                    style = style,
                    strings = strings
                )
            } catch (geminiErr: Exception) {
                if (hasGroq) {
                    onStage(strings.stageGroqSummary)
                    summarizeWithGroqLlm(
                        transcript = transcript,
                        apiKey = settings.groqApiKey.trim(),
                        style = style,
                        strings = strings
                    )
                } else {
                    throw geminiErr
                }
            }
        } else {
            onStage(strings.stageGroqSummary)
            summarizeWithGroqLlm(
                transcript = transcript,
                apiKey = settings.groqApiKey.trim(),
                style = style,
                strings = strings
            )
        }

        return PipelineOutput(transcript, engineUsed, summary)
    }

    fun summarizeOnly(
        transcript: String,
        settings: AppSettings,
        strings: AppStrings,
        style: SummaryStyle,
        onStage: (String) -> Unit
    ): AiSummaryResult {
        val hasGemini = settings.geminiApiKey.isNotBlank()
        val hasGroq = settings.groqApiKey.isNotBlank()
        if (hasGemini) {
            onStage(strings.stageUpdatingGemini)
            return try {
                summarizeWithGemini(transcript, settings.geminiApiKey.trim(), settings.geminiModel, style, strings)
            } catch (geminiErr: Exception) {
                if (hasGroq) {
                    onStage(strings.stageUpdatingGroq)
                    summarizeWithGroqLlm(transcript, settings.groqApiKey.trim(), style, strings)
                } else {
                    throw geminiErr
                }
            }
        }
        if (hasGroq) {
            onStage(strings.stageUpdatingGroq)
            return summarizeWithGroqLlm(transcript, settings.groqApiKey.trim(), style, strings)
        }
        throw AiException(strings.errNoKeys)
    }

    fun transcribeWithGroqWhisper(
        audioFile: File,
        apiKey: String,
        languageCode: String,
        strings: AppStrings
    ): String {
        if (!audioFile.exists() || audioFile.length() == 0L) {
            throw AiException(strings.errEmptyAudio)
        }
        if (audioFile.length() > 24L * 1024L * 1024L) {
            throw AiException(strings.errGroqLimit)
        }

        val boundary = "----VoiceNoteBoundary${System.currentTimeMillis()}"
        val url = URL("https://api.groq.com/openai/v1/audio/transcriptions")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 25_000
            readTimeout = 120_000
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }

        val mime = guessAudioMime(audioFile)
        val audioBytes = audioFile.readBytes()

        DataOutputStream(conn.outputStream).use { out ->
            fun writeField(name: String, value: String) {
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                out.write(value.toByteArray(Charsets.UTF_8))
                out.writeBytes("\r\n")
            }

            writeField("model", "whisper-large-v3-turbo")
            writeField("response_format", "json")
            writeField("temperature", "0")
            if (languageCode.isNotBlank() && languageCode != "auto") {
                writeField("language", languageCode)
            }

            out.writeBytes("--$boundary\r\n")
            out.writeBytes(
                "Content-Disposition: form-data; name=\"file\"; filename=\"${audioFile.name}\"\r\n"
            )
            out.writeBytes("Content-Type: $mime\r\n\r\n")
            out.write(audioBytes)
            out.writeBytes("\r\n--$boundary--\r\n")
            out.flush()
        }

        val code = conn.responseCode
        val body = readResponseBody(conn)
        if (code !in 200..299) {
            throw AiException("Groq Whisper ($code): ${extractErrorMessage(body)}")
        }
        val json = JSONObject(body)
        return json.optString("text", "").trim()
    }

    fun transcribeWithGemini(
        audioFile: File,
        apiKey: String,
        model: String,
        languageCode: String,
        strings: AppStrings
    ): String {
        if (!audioFile.exists() || audioFile.length() == 0L) {
            throw AiException(strings.errEmptyAudio)
        }
        if (audioFile.length() > 16L * 1024L * 1024L) {
            throw AiException(strings.errGeminiLimit)
        }

        val base64Audio = Base64.encodeToString(audioFile.readBytes(), Base64.NO_WRAP)
        val mime = guessAudioMime(audioFile)
        val langHint = when (languageCode) {
            "ru" -> "Primary speech language: Russian."
            "en" -> "Primary speech language: English."
            else -> "Auto-detect the spoken language and transcribe in the original language."
        }

        val prompt = """
            Produce an accurate, clean verbatim transcript of this audio recording.
            Add proper punctuation and paragraph breaks where natural.
            Return ONLY the transcript text with no preface or commentary.
            $langHint
        """.trimIndent()

        val payload = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().apply {
                    put(JSONObject().put("text", prompt))
                    put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject().apply {
                                put("mime_type", mime)
                                put("data", base64Audio)
                            }
                        )
                    )
                })
            ))
        }

        return callGeminiText(apiKey, model, payload).trim()
    }

    fun summarizeWithGemini(
        transcript: String,
        apiKey: String,
        model: String,
        style: SummaryStyle,
        strings: AppStrings
    ): AiSummaryResult {
        val prompt = buildSummaryPrompt(transcript, style, strings)
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            ))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
            })
        }

        val raw = callGeminiText(apiKey, model, payload)
        return parseSummaryJson(raw, transcript)
    }

    fun summarizeWithGroqLlm(
        transcript: String,
        apiKey: String,
        style: SummaryStyle,
        strings: AppStrings
    ): AiSummaryResult {
        val url = URL("https://api.groq.com/openai/v1/chat/completions")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }

        val payload = JSONObject().apply {
            put("model", "llama-3.3-70b-versatile")
            put("temperature", 0.25)
            put("response_format", JSONObject().put("type", "json_object"))
            put("messages", JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("role", "system")
                        put("content", "You are a concise, accurate note-taking assistant. Always reply with strictly valid JSON in the same language as the transcript.")
                    }
                )
                put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", buildSummaryPrompt(transcript, style, strings))
                    }
                )
            })
        }

        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val body = readResponseBody(conn)
        if (code !in 200..299) {
            throw AiException("Groq AI ($code): ${extractErrorMessage(body)}")
        }
        val content = JSONObject(body)
            .optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content", "")
            .orEmpty()
        return parseSummaryJson(content, transcript)
    }

    fun testGroqKey(apiKey: String, strings: AppStrings): String {
        val clean = apiKey.trim()
        if (clean.isBlank()) throw AiException(strings.errEnterGroqKey)
        val url = URL("https://api.groq.com/openai/v1/models")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $clean")
        }
        val code = conn.responseCode
        val body = readResponseBody(conn)
        if (code !in 200..299) {
            throw AiException("Groq ($code): ${extractErrorMessage(body)}")
        }
        return strings.okGroqConnected
    }

    fun testGeminiKey(apiKey: String, model: String, strings: AppStrings): String {
        val clean = apiKey.trim()
        val cleanModel = model.trim().removePrefix("models/")
        if (clean.isBlank()) throw AiException(strings.errEnterGeminiKey)
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$cleanModel?key=$clean")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
        }
        val code = conn.responseCode
        val body = readResponseBody(conn)
        if (code !in 200..299) {
            throw AiException("Gemini ($code): ${extractErrorMessage(body)}")
        }
        return strings.okGeminiConnected(cleanModel)
    }

    fun fetchGeminiModels(apiKey: String, strings: AppStrings): List<String> {
        val clean = apiKey.trim()
        if (clean.isBlank()) throw AiException(strings.errEnterGeminiKey)
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models?key=$clean")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
        }
        val code = conn.responseCode
        val body = readResponseBody(conn)
        if (code !in 200..299) {
            throw AiException("Gemini ($code): ${extractErrorMessage(body)}")
        }
        val root = JSONObject(body)
        val arr = root.optJSONArray("models") ?: return emptyList()
        val found = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name", "").removePrefix("models/").trim()
            if (!name.startsWith("gemini-")) continue
            val methods = item.optJSONArray("supportedGenerationMethods")
            var supportsGen = false
            if (methods != null) {
                for (j in 0 until methods.length()) {
                    if (methods.optString(j) == "generateContent") {
                        supportsGen = true
                        break
                    }
                }
            }
            if (supportsGen && !name.contains("embedding") && !name.contains("tts")) {
                found.add(name)
            }
        }
        return found.distinct().reversed()
    }

    private fun callGeminiText(apiKey: String, model: String, payload: JSONObject): String {
        val cleanModel = model.trim().removePrefix("models/")
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=$apiKey")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 25_000
            readTimeout = 120_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }

        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val body = readResponseBody(conn)
        if (code !in 200..299) {
            throw AiException("Gemini ($code): ${extractErrorMessage(body)}")
        }
        val root = JSONObject(body)
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            throw AiException("Gemini returned no candidates for model $model.")
        }
        val parts = candidates.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: throw AiException("Empty Gemini response.")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val t = parts.optJSONObject(i)?.optString("text", "").orEmpty()
            if (t.isNotEmpty()) sb.append(t)
        }
        return sb.toString()
    }

    private fun buildSummaryPrompt(transcript: String, style: SummaryStyle, strings: AppStrings): String = """
        Analyze the following voice recording transcript and produce structured notes.
        Write title, summary, keyPoints, and actionItems in the SAME language as the transcript.
        Style guidance: ${strings.summaryStyleInstruction(style)}

        Return strictly a valid JSON object matching this exact schema (no markdown fences or extra text):
        {
          "title": "Short clear title (3-6 words)",
          "category": "Exactly one of: meetings | ideas | lectures | tasks | general",
          "summary": "Cohesive summary paragraph",
          "keyPoints": ["Key takeaway 1", "Key takeaway 2"],
          "actionItems": ["Concrete task 1 (empty array if none)"]
        }

        Transcript:
        $transcript
    """.trimIndent()

    private fun parseSummaryJson(raw: String, fallbackTranscript: String): AiSummaryResult {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        val jsonSlice = if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned

        return try {
            val obj = JSONObject(jsonSlice)
            val title = obj.optString("title", "").trim().ifBlank {
                fallbackTranscript.take(36).trim()
            }
            val category = AppStrings.normalizeCategory(obj.optString("category", "general"))
            val summary = obj.optString("summary", "").trim()
            val keyPoints = extractStringList(obj.optJSONArray("keyPoints"))
            val actionItems = extractStringList(obj.optJSONArray("actionItems"))
            AiSummaryResult(title, category, summary, keyPoints, actionItems)
        } catch (_: Exception) {
            AiSummaryResult(
                title = fallbackTranscript.take(36).trim().ifBlank { "Voice Note" },
                category = "general",
                summary = cleaned.ifBlank { fallbackTranscript.take(220) },
                keyPoints = emptyList(),
                actionItems = emptyList()
            )
        }
    }

    private fun extractStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }

    private fun guessAudioMime(file: File): String {
        return when (file.extension.lowercase(Locale.US)) {
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg", "opus" -> "audio/ogg"
            "webm" -> "audio/webm"
            "flac" -> "audio/flac"
            else -> "audio/mp4"
        }
    }

    private fun readResponseBody(conn: HttpURLConnection): String {
        val stream = try {
            if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        } catch (_: Exception) {
            conn.errorStream
        } ?: return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun extractErrorMessage(body: String): String {
        if (body.isBlank()) return "Empty server response"
        return try {
            val obj = JSONObject(body)
            val err = obj.optJSONObject("error")
            err?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
                ?: body.take(180)
        } catch (_: Exception) {
            body.take(180)
        }
    }
}
