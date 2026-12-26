package com.ejemplo.hnopls.api

import android.util.Base64
import com.ejemplo.hnopls.i18n.AppStrings
import com.ejemplo.hnopls.model.AiSummaryResult
import com.ejemplo.hnopls.model.AppSettings
import com.ejemplo.hnopls.model.GeminiModels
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

class AiException(message: String) : Exception(message)

/**
 * Native port of SubLyter Voice's battle-tested Groq Whisper & Gemini send/receive pipeline:
 * - WAV PCM16 peak normalization
 * - Groq Whisper verbose_json (word + segment granularities) with Whisper hallucination filtering
 *   and uncovered-word recovery
 * - Retry with exponential backoff + jitter on 429 / 502 / 503 / transient network failures
 * - SubLyter Groq JSON summarizer (openai/gpt-oss-20b -> openai/gpt-oss-120b -> llama-3.3-70b-versatile)
 * - Gemini v1beta via x-goog-api-key header, no temperature parameter (Gemini Helium / 3.x-4 compatible),
 *   thought-part filtering, and automatic Groq <-> Gemini provider fallback.
 */
object AiClient {

    private val GROQ_JSON_MODELS = listOf(
        "openai/gpt-oss-20b",
        "openai/gpt-oss-120b",
        "llama-3.3-70b-versatile"
    )

    private val WHISPER_HALLUCINATION_PHRASES = setOf(
        "thank you",
        "thank you.",
        "thanks for watching",
        "thanks for watching.",
        "thank you for watching",
        "thank you for watching.",
        "subscribe",
        "bye",
        "bye.",
        "you",
        "спасибо за просмотр",
        "спасибо за просмотр.",
        "субтитры сделал",
        "продолжение следует",
        "подписывайтесь на канал"
    )

    data class PipelineOutput(
        val transcript: String,
        val engineUsed: String,
        val summary: AiSummaryResult
    )

    private data class HttpResult(
        val status: Int,
        val body: String,
        val retryAfterSec: Int
    )

    fun processRecording(
        audioFile: File,
        settings: AppSettings,
        strings: AppStrings,
        styleOverride: SummaryStyle? = null,
        onStage: (String) -> Unit
    ): PipelineOutput {
        val style = styleOverride ?: settings.summaryStyle
        val groqKey = settings.groqApiKey.trim()
        val geminiKey = settings.geminiApiKey.trim()
        val hasGroq = groqKey.isNotBlank()
        val hasGemini = geminiKey.isNotBlank()

        if (!hasGroq && !hasGemini) {
            throw AiException(strings.errNoKeys)
        }

        // Step 1: Transcription with automatic Groq <-> Gemini fallback
        val preferGroq = when (settings.transcriptionEngine) {
            TranscriptionEngine.GROQ_WHISPER -> hasGroq
            TranscriptionEngine.GEMINI_AUDIO -> !hasGemini && hasGroq
        }

        val (transcript, engineUsed) = runTranscriptionWithFallback(
            audioFile = audioFile,
            preferGroq = preferGroq,
            groqKey = groqKey,
            geminiKey = geminiKey,
            geminiModel = settings.geminiModel,
            languageCode = settings.languageCode,
            strings = strings,
            onStage = onStage
        )

        if (transcript.isBlank()) {
            throw AiException(strings.errEmptySpeech)
        }

        // Step 2: Structured Summary with automatic Gemini <-> Groq fallback
        val summary = runSummaryWithFallback(
            transcript = transcript,
            groqKey = groqKey,
            geminiKey = geminiKey,
            geminiModel = settings.geminiModel,
            style = style,
            strings = strings,
            onStage = onStage
        )

        return PipelineOutput(transcript, engineUsed, summary)
    }

    fun summarizeOnly(
        transcript: String,
        settings: AppSettings,
        strings: AppStrings,
        style: SummaryStyle,
        onStage: (String) -> Unit
    ): AiSummaryResult {
        val groqKey = settings.groqApiKey.trim()
        val geminiKey = settings.geminiApiKey.trim()
        if (groqKey.isBlank() && geminiKey.isBlank()) {
            throw AiException(strings.errNoKeys)
        }
        return runSummaryWithFallback(
            transcript = transcript,
            groqKey = groqKey,
            geminiKey = geminiKey,
            geminiModel = settings.geminiModel,
            style = style,
            strings = strings,
            onStage = onStage
        )
    }

    private fun runTranscriptionWithFallback(
        audioFile: File,
        preferGroq: Boolean,
        groqKey: String,
        geminiKey: String,
        geminiModel: String,
        languageCode: String,
        strings: AppStrings,
        onStage: (String) -> Unit
    ): Pair<String, String> {
        val hasGroq = groqKey.isNotBlank()
        val hasGemini = geminiKey.isNotBlank()

        if (preferGroq) {
            try {
                onStage(strings.stageGroqWhisper)
                val text = transcribeWithGroqWhisper(audioFile, groqKey, languageCode, strings, onStage)
                if (text.isNotBlank()) return text to "Groq Whisper"
                throw AiException(strings.errEmptySpeech)
            } catch (primaryErr: Exception) {
                if (!hasGemini) throw primaryErr
                onStage(strings.stageFallbackGemini)
                return try {
                    val text = transcribeWithGemini(audioFile, geminiKey, geminiModel, languageCode, strings)
                    text to "Gemini Audio (fallback)"
                } catch (fallbackErr: Exception) {
                    throw AiException("Groq: ${primaryErr.message}\n\nGemini fallback: ${fallbackErr.message}")
                }
            }
        } else {
            try {
                onStage(strings.stageGeminiAudio)
                val text = transcribeWithGemini(audioFile, geminiKey, geminiModel, languageCode, strings)
                if (text.isNotBlank()) return text to "Gemini Audio"
                throw AiException(strings.errEmptySpeech)
            } catch (primaryErr: Exception) {
                if (!hasGroq) throw primaryErr
                onStage(strings.stageFallbackGroq)
                return try {
                    val text = transcribeWithGroqWhisper(audioFile, groqKey, languageCode, strings, onStage)
                    text to "Groq Whisper (fallback)"
                } catch (fallbackErr: Exception) {
                    throw AiException("Gemini: ${primaryErr.message}\n\nGroq fallback: ${fallbackErr.message}")
                }
            }
        }
    }

    private fun runSummaryWithFallback(
        transcript: String,
        groqKey: String,
        geminiKey: String,
        geminiModel: String,
        style: SummaryStyle,
        strings: AppStrings,
        onStage: (String) -> Unit
    ): AiSummaryResult {
        val hasGroq = groqKey.isNotBlank()
        val hasGemini = geminiKey.isNotBlank()

        if (hasGemini) {
            try {
                onStage(strings.stageGeminiSummary)
                return summarizeWithGemini(transcript, geminiKey, geminiModel, style, strings)
            } catch (primaryErr: Exception) {
                if (!hasGroq) throw primaryErr
                onStage(strings.stageFallbackGroq)
                return try {
                    summarizeWithGroqLlm(transcript, groqKey, style, strings)
                } catch (fallbackErr: Exception) {
                    throw AiException("Gemini: ${primaryErr.message}\n\nGroq fallback: ${fallbackErr.message}")
                }
            }
        } else {
            onStage(strings.stageGroqSummary)
            return summarizeWithGroqLlm(transcript, groqKey, style, strings)
        }
    }

    // -------------------------------------------------------------------------
    // SUBLYTER VOICE: GROQ WHISPER SEND / RECEIVE + HALLUCINATION FILTER
    // -------------------------------------------------------------------------

    fun transcribeWithGroqWhisper(
        audioFile: File,
        apiKey: String,
        languageCode: String,
        strings: AppStrings,
        onStage: ((String) -> Unit)? = null
    ): String {
        if (!audioFile.exists() || audioFile.length() == 0L) {
            throw AiException(strings.errEmptyAudio)
        }
        if (audioFile.length() > 24L * 1024L * 1024L) {
            throw AiException(strings.errGroqLimit)
        }

        val mime = guessAudioMime(audioFile)
        val rawBytes = audioFile.readBytes()
        val audioBytes = if (audioFile.extension.equals("wav", ignoreCase = true)) {
            normalizeWavBytes(rawBytes)
        } else {
            rawBytes
        }

        val res = executeWithRetry(maxRetries = 4, onRetry = { msg -> onStage?.invoke(msg) }) {
            val boundary = "----SubLyterVoice${System.currentTimeMillis()}"
            val url = URL("https://api.groq.com/openai/v1/audio/transcriptions")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 25_000
                readTimeout = 90_000
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }

            DataOutputStream(conn.outputStream).use { out ->
                fun writeField(name: String, value: String) {
                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                    out.write(value.toByteArray(Charsets.UTF_8))
                    out.writeBytes("\r\n")
                }

                writeField("model", "whisper-large-v3-turbo")
                writeField("temperature", "0")
                writeField("response_format", "verbose_json")
                writeField("timestamp_granularities[]", "word")
                writeField("timestamp_granularities[]", "segment")
                if (languageCode.isNotBlank() && languageCode != "auto") {
                    writeField("language", languageCode)
                }

                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"${audioFile.name}\"\r\n")
                out.writeBytes("Content-Type: $mime\r\n\r\n")
                out.write(audioBytes)
                out.writeBytes("\r\n--$boundary--\r\n")
                out.flush()
            }
            readHttpResult(conn)
        }

        if (res.status !in 200..299) {
            val reason = when (res.status) {
                401 -> "Invalid Groq API key (401)."
                413 -> strings.errGroqLimit
                429 -> "Groq rate limit reached (429). Please try again shortly."
                else -> "Groq Whisper (${res.status}): ${extractErrorMessage(res.body)}"
            }
            throw AiException(reason)
        }

        return extractCleanWhisperTranscript(res.body)
    }

    private fun extractCleanWhisperTranscript(jsonBody: String): String {
        val data = JSONObject(jsonBody)
        val rawSegs = data.optJSONArray("segments")
        val rawWords = data.optJSONArray("words")

        data class Seg(val start: Double, val end: Double, val text: String)

        val validSegs = mutableListOf<Seg>()
        val rejectedSegs = mutableListOf<Seg>()

        if (rawSegs != null) {
            for (i in 0 until rawSegs.length()) {
                val s = rawSegs.optJSONObject(i) ?: continue
                val txt = s.optString("text", "").trim()
                val start = s.optDouble("start", 0.0)
                val end = s.optDouble("end", start)
                val noSpeech = s.optDouble("no_speech_prob", 0.0)
                val avgLogProb = s.optDouble("avg_logprob", 0.0)
                val seg = Seg(start, end, txt)
                if (isWhisperHallucination(txt, noSpeech, avgLogProb)) {
                    rejectedSegs.add(seg)
                } else if (txt.isNotEmpty()) {
                    validSegs.add(seg)
                }
            }
        }

        // Recover uncovered words (ported from SubLyter sendToGroq)
        if (rawWords != null && rawWords.length() > 0) {
            val uncovered = mutableListOf<String>()
            var firstStart = Double.NaN
            var lastEnd = 0.0

            fun flushUncovered() {
                if (uncovered.isNotEmpty()) {
                    val joined = uncovered.joinToString(" ").trim()
                    if (joined.isNotEmpty() && !isWhisperHallucination(joined, 0.0, 0.0)) {
                        validSegs.add(Seg(if (firstStart.isNaN()) 0.0 else firstStart, lastEnd, joined))
                    }
                    uncovered.clear()
                    firstStart = Double.NaN
                }
            }

            for (i in 0 until rawWords.length()) {
                val w = rawWords.optJSONObject(i) ?: continue
                val wt = w.optString("word", "").trim()
                val ws = w.optDouble("start", Double.NaN)
                val we = w.optDouble("end", Double.NaN)
                if (wt.isEmpty() || ws.isNaN() || we.isNaN()) continue
                val mid = (ws + we) * 0.5
                val coveredValid = validSegs.any { mid >= it.start - 0.15 && mid <= it.end + 0.15 }
                val coveredRej = rejectedSegs.any { mid >= it.start - 0.15 && mid <= it.end + 0.15 }
                if (!coveredValid && !coveredRej) {
                    if (firstStart.isNaN()) firstStart = ws
                    lastEnd = max(we, ws + 0.04)
                    uncovered.add(wt)
                } else {
                    flushUncovered()
                }
            }
            flushUncovered()
        }

        if (validSegs.isNotEmpty()) {
            return validSegs.sortedBy { it.start }
                .joinToString(" ") { it.text }
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        val fallback = data.optString("text", "").trim()
        return if (isWhisperHallucination(fallback, 0.0, 0.0)) "" else fallback
    }

    private fun isWhisperHallucination(text: String, noSpeechProb: Double, avgLogProb: Double): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return true
        if (noSpeechProb > 0.78 && avgLogProb < -1.0) return true
        val lower = clean.lowercase(Locale.getDefault())
        if (lower in WHISPER_HALLUCINATION_PHRASES) return true
        return false
    }

    /**
     * Port of SubLyter's normalizeWavBlob: boosts quiet 16-bit PCM WAV files cleanly up to 8x.
     */
    private fun normalizeWavBytes(bytes: ByteArray): ByteArray {
        return try {
            if (bytes.size < 44) return bytes
            val buf = ByteBuffer.wrap(bytes.copyOf()).order(ByteOrder.LITTLE_ENDIAN)
            // Check "RIFF"
            if (bytes[0] != 'R'.code.toByte() || bytes[1] != 'I'.code.toByte() ||
                bytes[2] != 'F'.code.toByte() || bytes[3] != 'F'.code.toByte()
            ) return bytes

            var bitsPerSample = 0
            var dataOff = -1
            var dataLen = 0
            var offset = 12
            while (offset + 8 <= bytes.size) {
                val id = String(bytes, offset, 4, Charsets.US_ASCII)
                val size = buf.getInt(offset + 4)
                val body = offset + 8
                if (id == "fmt " && body + 16 <= bytes.size) {
                    bitsPerSample = buf.getShort(body + 14).toInt() and 0xFFFF
                } else if (id == "data") {
                    dataOff = body
                    dataLen = min(size, bytes.size - body)
                    break
                }
                offset = body + size + (size and 1)
            }
            if (bitsPerSample != 16 || dataOff < 0 || dataLen < 320) return bytes
            val sampleCount = dataLen / 2
            var peak = 0
            var i = 0
            while (i < sampleCount) {
                val v = abs(buf.getShort(dataOff + i * 2).toInt())
                if (v > peak) {
                    peak = v
                    if (peak >= 3500) break
                }
                i += 8
            }
            if (peak < 8 || peak >= 3500) return bytes
            val gain = min((0.9 * 32767.0) / peak.toDouble(), 8.0)
            if (gain <= 1.05) return bytes
            for (s in 0 until sampleCount) {
                val raw = buf.getShort(dataOff + s * 2).toInt()
                val boosted = (raw * gain).toInt().coerceIn(-32768, 32767)
                buf.putShort(dataOff + s * 2, boosted.toShort())
            }
            buf.array()
        } catch (_: Exception) {
            bytes
        }
    }

    // -------------------------------------------------------------------------
    // SUBLYTER VOICE: GROQ JSON SUMMARIZER (gpt-oss-20b -> gpt-oss-120b -> llama)
    // -------------------------------------------------------------------------

    fun summarizeWithGroqLlm(
        transcript: String,
        apiKey: String,
        style: SummaryStyle,
        strings: AppStrings
    ): AiSummaryResult {
        val systemPrompt = buildSummarySystemPrompt(style, strings)
        val clipped = transcript.take(14_000)

        var lastError = "Groq AI summary failed."
        for (modelName in GROQ_JSON_MODELS) {
            val res = executeWithRetry(maxRetries = 2) {
                val url = URL("https://api.groq.com/openai/v1/chat/completions")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }

                val payload = JSONObject().apply {
                    put("model", modelName)
                    if (modelName.startsWith("openai/gpt-oss")) {
                        put("reasoning_effort", "low")
                    }
                    put("temperature", 0.2)
                    put("response_format", JSONObject().put("type", "json_object"))
                    put("messages", JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemPrompt))
                        put(JSONObject().put("role", "user").put("content", clipped))
                    })
                }
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                readHttpResult(conn)
            }

            if (res.status in 200..299) {
                val content = JSONObject(res.body)
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content", "")
                    .orEmpty()
                if (content.isNotBlank()) {
                    return parseSummaryJson(content, transcript)
                }
            } else {
                lastError = if (res.status == 401) {
                    "Invalid Groq API key (401)."
                } else {
                    "Groq AI ($modelName, HTTP ${res.status}): ${extractErrorMessage(res.body)}"
                }
                if (res.status == 401) break
            }
        }
        throw AiException(lastError)
    }

    // -------------------------------------------------------------------------
    // GEMINI API (NO temperature, x-goog-api-key header, thought filtering)
    // -------------------------------------------------------------------------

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

        val contents = JSONArray().put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().apply {
                    put(
                        JSONObject().put(
                            "inlineData",
                            JSONObject().apply {
                                put("mimeType", mime)
                                put("data", base64Audio)
                            }
                        )
                    )
                    put(JSONObject().put("text", prompt))
                })
            }
        )

        return callGeminiWithModelFallback(
            apiKey = apiKey,
            preferredModel = model,
            systemPrompt = null,
            contents = contents,
            jsonResponse = false
        ).trim()
    }

    fun summarizeWithGemini(
        transcript: String,
        apiKey: String,
        model: String,
        style: SummaryStyle,
        strings: AppStrings
    ): AiSummaryResult {
        val systemPrompt = buildSummarySystemPrompt(style, strings)
        val clipped = transcript.take(16_000)

        val contents = JSONArray().put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", clipped)))
            }
        )

        val raw = callGeminiWithModelFallback(
            apiKey = apiKey,
            preferredModel = model,
            systemPrompt = systemPrompt,
            contents = contents,
            jsonResponse = true
        )
        return parseSummaryJson(raw, transcript)
    }

    private fun callGeminiWithModelFallback(
        apiKey: String,
        preferredModel: String,
        systemPrompt: String?,
        contents: JSONArray,
        jsonResponse: Boolean
    ): String {
        val cleanPreferred = preferredModel.trim().removePrefix("models/").ifBlank { GeminiModels.DEFAULT }
        val candidates = (listOf(cleanPreferred) + listOf("gemini-helium", "gemini-3.5-flash-lite", "gemini-3.8-flash"))
            .filter { it.isNotBlank() }
            .distinct()

        var lastErr = "Failed to get response from Gemini API."

        for (modelId in candidates) {
            val payload = JSONObject().apply {
                if (!systemPrompt.isNullOrBlank()) {
                    put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                }
                put("contents", contents)
                val genCfg = JSONObject()
                if (jsonResponse) {
                    genCfg.put("responseMimeType", "application/json")
                }
                if (modelId.startsWith("gemini-4")) {
                    genCfg.put(
                        "thinkingConfig",
                        JSONObject().apply {
                            put("thinkingLevel", "LOW")
                            put("includeThoughts", false)
                        }
                    )
                }
                if (genCfg.length() > 0) {
                    put("generationConfig", genCfg)
                }
            }

            val res = executeWithRetry(maxRetries = 1) {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 25_000
                    readTimeout = 120_000
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                }
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                readHttpResult(conn)
            }

            if (res.status in 200..299) {
                val extracted = extractGeminiCandidateText(res.body)
                if (extracted.isNotBlank()) return extracted
                lastErr = "Gemini ($modelId) returned an empty response."
            } else {
                val msg = extractErrorMessage(res.body)
                lastErr = "Gemini ($modelId, HTTP ${res.status}): $msg"
                val invalidKey = (res.status == 400 && msg.contains("API key", ignoreCase = true)) ||
                    res.status == 401 || res.status == 403
                if (invalidKey) break
            }
        }
        throw AiException(lastErr)
    }

    /**
     * Port of SubLyter's extractCandidateText: skips thought parts when present.
     */
    private fun extractGeminiCandidateText(body: String): String {
        val root = JSONObject(body)
        val parts = root.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: return ""

        val nonThought = StringBuilder()
        val allText = StringBuilder()
        for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            val t = p.optString("text", "")
            if (t.isNotEmpty()) {
                allText.append(t)
                if (!p.optBoolean("thought", false)) {
                    nonThought.append(t)
                }
            }
        }
        return if (nonThought.isNotEmpty()) nonThought.toString() else allText.toString()
    }

    // -------------------------------------------------------------------------
    // KEY VALIDATION & LIVE MODEL DISCOVERY
    // -------------------------------------------------------------------------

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
        val res = readHttpResult(conn)
        if (res.status !in 200..299) {
            throw AiException("Groq (${res.status}): ${extractErrorMessage(res.body)}")
        }
        return strings.okGroqConnected
    }

    fun testGeminiKey(apiKey: String, model: String, strings: AppStrings): String {
        val clean = apiKey.trim()
        val cleanModel = model.trim().removePrefix("models/").ifBlank { GeminiModels.DEFAULT }
        if (clean.isBlank()) throw AiException(strings.errEnterGeminiKey)
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$cleanModel")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("x-goog-api-key", clean)
        }
        val res = readHttpResult(conn)
        if (res.status !in 200..299) {
            throw AiException("Gemini (${res.status}): ${extractErrorMessage(res.body)}")
        }
        return strings.okGeminiConnected(cleanModel)
    }

    fun fetchGeminiModels(apiKey: String, strings: AppStrings): List<String> {
        val clean = apiKey.trim()
        if (clean.isBlank()) throw AiException(strings.errEnterGeminiKey)
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("x-goog-api-key", clean)
        }
        val res = readHttpResult(conn)
        if (res.status !in 200..299) {
            throw AiException("Gemini (${res.status}): ${extractErrorMessage(res.body)}")
        }
        val root = JSONObject(res.body)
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
            if (supportsGen && !name.contains("embedding") && !name.contains("tts") && !name.contains("imagen")) {
                found.add(name)
            }
        }
        return found.distinct().reversed()
    }

    // -------------------------------------------------------------------------
    // SHARED PROMPTS, JSON PARSING & RETRY INFRASTRUCTURE
    // -------------------------------------------------------------------------

    private fun buildSummarySystemPrompt(style: SummaryStyle, strings: AppStrings): String = """
        You organize a spoken voice memo or lecture into a structured, actionable note.
        Preserve the speaker's language for title, summary, keyPoints, and actionItems.
        Style guidance: ${strings.summaryStyleInstruction(style)}
        Return ONLY a valid JSON object matching this exact schema (no markdown fences or commentary):
        {
          "title": "Short clear title (3-6 words)",
          "category": "Exactly one of: meetings | ideas | lectures | tasks | general",
          "summary": "Cohesive summary paragraph",
          "keyPoints": ["Key takeaway 1", "Key takeaway 2"],
          "actionItems": ["Concrete task 1 (empty array if none)"]
        }
    """.trimIndent()

    private fun parseSummaryJson(raw: String, fallbackTranscript: String): AiSummaryResult {
        val cleaned = raw.trim()
            .replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*```$"), "")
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
                .ifEmpty { extractStringList(obj.optJSONArray("points")) }
                .ifEmpty { extractStringList(obj.optJSONArray("keyDates")) }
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

    private fun executeWithRetry(
        maxRetries: Int,
        onRetry: ((String) -> Unit)? = null,
        block: () -> HttpResult
    ): HttpResult {
        var lastException: Exception? = null
        for (attempt in 0..maxRetries) {
            try {
                val res = block()
                val shouldRetry = (res.status == 429 || res.status == 502 || res.status == 503) && attempt < maxRetries
                if (!shouldRetry) return res
                val baseSec = if (res.retryAfterSec > 0) {
                    res.retryAfterSec
                } else {
                    max(1, (1.2 * 2.0.pow(attempt.toDouble())).toInt())
                }
                val sleepMs = jitterMs(baseSec * 1000L).coerceAtMost(12_000L)
                onRetry?.invoke("HTTP ${res.status} — retry ${attempt + 1}/$maxRetries…")
                Thread.sleep(sleepMs)
            } catch (e: InterruptedException) {
                throw e
            } catch (e: Exception) {
                lastException = e
                if (attempt < maxRetries) {
                    onRetry?.invoke("Network retry ${attempt + 1}/$maxRetries…")
                    try {
                        Thread.sleep(jitterMs(1800L))
                    } catch (_: InterruptedException) {
                        throw e
                    }
                }
            }
        }
        throw lastException ?: AiException("Network request failed.")
    }

    private fun jitterMs(baseMs: Long): Long {
        val factor = 0.8 + Random.nextDouble() * 0.4
        return (baseMs * factor).toLong()
    }

    private fun readHttpResult(conn: HttpURLConnection): HttpResult {
        val code = conn.responseCode
        val retryAfter = conn.getHeaderField("Retry-After")?.trim()?.toIntOrNull() ?: 0
        val stream = try {
            if (code in 200..299) conn.inputStream else conn.errorStream
        } catch (_: Exception) {
            conn.errorStream
        }
        val body = if (stream != null) {
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        } else {
            ""
        }
        return HttpResult(code, body, retryAfter)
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

    private fun extractErrorMessage(body: String): String {
        if (body.isBlank()) return "Empty server response"
        return try {
            val obj = JSONObject(body)
            val err = obj.optJSONObject("error")
            err?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
                ?: body.take(240)
        } catch (_: Exception) {
            body.take(240)
        }
    }
}
