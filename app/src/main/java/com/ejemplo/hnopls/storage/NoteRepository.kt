package com.ejemplo.hnopls.storage

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.ejemplo.hnopls.i18n.AppStrings
import com.ejemplo.hnopls.model.RecordingNote
import org.json.JSONArray
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class NoteRepository(private val context: Context) {

    private val lock = Any()
    private val notesFile: File get() = File(context.filesDir, "notes_db.json")
    val recordingsDir: File
        get() = File(context.filesDir, "recordings").apply { if (!exists()) mkdirs() }

    fun newAudioFile(): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(recordingsDir, "rec_${stamp}_${UUID.randomUUID().toString().take(6)}.m4a")
    }

    fun getAll(): List<RecordingNote> = synchronized(lock) {
        if (!notesFile.exists()) return emptyList()
        try {
            val raw = notesFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) return emptyList()
            val arr = JSONArray(raw)
            val result = mutableListOf<RecordingNote>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                if (obj != null) result.add(RecordingNote.fromJson(obj))
            }
            result.sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getById(id: String): RecordingNote? = getAll().firstOrNull { it.id == id }

    fun upsert(note: RecordingNote) = synchronized(lock) {
        val list = getAll().toMutableList()
        val idx = list.indexOfFirst { it.id == note.id }
        if (idx >= 0) {
            list[idx] = note
        } else {
            list.add(0, note)
        }
        persist(list)
    }

    fun delete(id: String) = synchronized(lock) {
        val list = getAll().toMutableList()
        val removed = list.firstOrNull { it.id == id }
        if (removed != null) {
            list.removeAll { it.id == id }
            persist(list)
            try {
                val f = File(removed.audioPath)
                if (f.exists()) f.delete()
            } catch (_: Exception) {
            }
        }
    }

    fun importAudioFromUri(uri: Uri, fallbackName: String): RecordingNote? {
        return try {
            val ext = resolveExtension(uri)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val dest = File(recordingsDir, "imp_${stamp}_${UUID.randomUUID().toString().take(6)}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            val duration = probeDurationMs(dest)
            val note = RecordingNote(
                id = UUID.randomUUID().toString(),
                title = fallbackName.substringBeforeLast('.').ifBlank { "Imported audio" },
                audioPath = dest.absolutePath,
                createdAt = System.currentTimeMillis(),
                durationMs = duration,
                category = "general"
            )
            upsert(note)
            note
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveExtension(uri: Uri): String {
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.US)
        return when {
            mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
            mime.contains("wav") -> "wav"
            mime.contains("ogg") || mime.contains("opus") -> "ogg"
            mime.contains("webm") -> "webm"
            mime.contains("flac") -> "flac"
            else -> "m4a"
        }
    }

    private fun probeDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun persist(list: List<RecordingNote>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val tmp = File(context.filesDir, "notes_db.json.tmp")
        tmp.writeText(arr.toString(2), Charsets.UTF_8)
        tmp.renameTo(notesFile)
    }

    companion object {
        fun formatDuration(ms: Long): String {
            val totalSec = (ms / 1000L).coerceAtLeast(0L)
            val h = totalSec / 3600
            val m = (totalSec % 3600) / 60
            val s = totalSec % 60
            return if (h > 0) {
                String.format(Locale.US, "%d:%02d:%02d", h, m, s)
            } else {
                String.format(Locale.US, "%02d:%02d", m, s)
            }
        }

        fun formatDate(timestamp: Long, strings: AppStrings): String {
            val sdf = SimpleDateFormat("d MMM, HH:mm", strings.locale)
            return sdf.format(Date(timestamp))
        }

        fun buildExportMarkdown(note: RecordingNote, strings: AppStrings): String = buildString {
            appendLine("# ${note.title}")
            appendLine("_${formatDate(note.createdAt, strings)} · ${formatDuration(note.durationMs)} · ${strings.categoryDisplay(note.category)}_")
            appendLine()
            if (note.summary.isNotBlank()) {
                appendLine("## ${strings.sectionSummary}")
                appendLine(note.summary)
                appendLine()
            }
            if (note.keyPoints.isNotEmpty()) {
                appendLine("## ${strings.sectionKeyPoints}")
                note.keyPoints.forEach { appendLine("- $it") }
                appendLine()
            }
            if (note.actionItems.isNotEmpty()) {
                appendLine("## ${if (strings.isRussian) "Задачи и действия" else "Action Items"}")
                note.actionItems.forEach {
                    val mark = if (it.done) "x" else " "
                    appendLine("- [$mark] ${it.text}")
                }
                appendLine()
            }
            if (note.transcript.isNotBlank()) {
                appendLine("## ${strings.tabTranscript}")
                appendLine(note.transcript)
            }
        }.trim()
    }
}
