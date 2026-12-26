package com.ejemplo.hnopls.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import kotlin.math.ln

class VoiceRecorder(private val context: Context) {

    enum class State { IDLE, RECORDING, PAUSED }

    var state: State = State.IDLE
        private set

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var accumulatedMs: Long = 0L
    private var segmentStartMs: Long = 0L
    private val collectedPeaks = mutableListOf<Float>()

    private val handler = Handler(Looper.getMainLooper())
    private var onTick: ((elapsedMs: Long, amplitude: Float) -> Unit)? = null

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (state != State.RECORDING) return
            val elapsed = currentElapsedMs()
            val rawAmp = try {
                recorder?.maxAmplitude ?: 0
            } catch (_: Exception) {
                0
            }
            val normalized = normalizeAmplitude(rawAmp)
            if (collectedPeaks.size < 240) {
                collectedPeaks.add(normalized)
            } else {
                // Downsample smoothly to keep array compact
                val idx = (collectedPeaks.size * 0.5).toInt()
                collectedPeaks[idx % collectedPeaks.size] = normalized
            }
            onTick?.invoke(elapsed, normalized)
            handler.postDelayed(this, 60L)
        }
    }

    fun start(file: File, listener: (elapsedMs: Long, amplitude: Float) -> Unit): Boolean {
        stopAndRelease()
        return try {
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(44100)
            mr.setAudioEncodingBitRate(96000)
            mr.setAudioChannels(1)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()

            recorder = mr
            outputFile = file
            accumulatedMs = 0L
            segmentStartMs = SystemClock.elapsedRealtime()
            collectedPeaks.clear()
            onTick = listener
            state = State.RECORDING
            handler.post(tickRunnable)
            true
        } catch (_: Exception) {
            stopAndRelease()
            try {
                if (file.exists()) file.delete()
            } catch (_: Exception) {
            }
            false
        }
    }

    fun pause(): Boolean {
        if (state != State.RECORDING) return false
        return try {
            recorder?.pause()
            accumulatedMs += (SystemClock.elapsedRealtime() - segmentStartMs).coerceAtLeast(0L)
            state = State.PAUSED
            handler.removeCallbacks(tickRunnable)
            onTick?.invoke(accumulatedMs, 0.06f)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun resume(): Boolean {
        if (state != State.PAUSED) return false
        return try {
            recorder?.resume()
            segmentStartMs = SystemClock.elapsedRealtime()
            state = State.RECORDING
            handler.post(tickRunnable)
            true
        } catch (_: Exception) {
            false
        }
    }

    data class RecordedResult(
        val file: File,
        val durationMs: Long,
        val peaks: List<Float>
    )

    fun stopAndSave(): RecordedResult? {
        if (state == State.IDLE) return null
        val duration = currentElapsedMs()
        val file = outputFile
        val peaks = resamplePeaks(collectedPeaks, 44)
        stopAndRelease()
        return if (file != null && file.exists() && file.length() > 0L) {
            RecordedResult(file, duration.coerceAtLeast(500L), peaks)
        } else {
            null
        }
    }

    fun cancel() {
        val file = outputFile
        stopAndRelease()
        try {
            if (file != null && file.exists()) file.delete()
        } catch (_: Exception) {
        }
    }

    fun currentElapsedMs(): Long {
        return when (state) {
            State.RECORDING -> accumulatedMs + (SystemClock.elapsedRealtime() - segmentStartMs).coerceAtLeast(0L)
            State.PAUSED -> accumulatedMs
            State.IDLE -> 0L
        }
    }

    fun release() {
        cancel()
    }

    private fun stopAndRelease() {
        handler.removeCallbacks(tickRunnable)
        val mr = recorder
        recorder = null
        state = State.IDLE
        onTick = null
        if (mr != null) {
            try {
                mr.stop()
            } catch (_: Exception) {
            }
            try {
                mr.reset()
            } catch (_: Exception) {
            }
            try {
                mr.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun normalizeAmplitude(raw: Int): Float {
        if (raw <= 200) return 0.08f
        val ratio = (raw.toDouble() / 32767.0).coerceIn(0.001, 1.0)
        // Logarithmic curve feels much more natural for human speech
        val db = (ln(ratio * 24.0 + 1.0) / ln(25.0)).toFloat()
        return db.coerceIn(0.08f, 1.0f)
    }

    private fun resamplePeaks(src: List<Float>, targetCount: Int): List<Float> {
        if (src.isEmpty()) return List(targetCount) { 0.2f }
        if (src.size <= targetCount) return src.toList()
        val step = src.size.toFloat() / targetCount
        return List(targetCount) { i ->
            val start = (i * step).toInt().coerceIn(0, src.lastIndex)
            val end = ((i + 1) * step).toInt().coerceIn(start + 1, src.size)
            var sum = 0f
            for (j in start until end) sum += src[j]
            (sum / (end - start)).coerceIn(0.1f, 1f)
        }
    }
}

class VoicePlayer {

    private var player: MediaPlayer? = null
    private var currentPath: String? = null
    private var speed: Float = 1.0f

    private val handler = Handler(Looper.getMainLooper())
    private var onProgress: ((positionMs: Int, durationMs: Int, playing: Boolean) -> Unit)? = null

    private val progressRunnable = object : Runnable {
        override fun run() {
            val mp = player ?: return
            if (mp.isPlaying) {
                onProgress?.invoke(mp.currentPosition, mp.duration.coerceAtLeast(1), true)
                handler.postDelayed(this, 80L)
            }
        }
    }

    val isPlaying: Boolean
        get() = try {
            player?.isPlaying == true
        } catch (_: Exception) {
            false
        }

    fun prepare(
        path: String,
        listener: (positionMs: Int, durationMs: Int, playing: Boolean) -> Unit
    ): Boolean {
        if (currentPath == path && player != null) {
            onProgress = listener
            val mp = player!!
            listener(mp.currentPosition, mp.duration.coerceAtLeast(1), mp.isPlaying)
            return true
        }
        release()
        val file = File(path)
        if (!file.exists()) return false
        return try {
            val mp = MediaPlayer().apply {
                setDataSource(path)
                prepare()
                setOnCompletionListener {
                    handler.removeCallbacks(progressRunnable)
                    onProgress?.invoke(duration, duration.coerceAtLeast(1), false)
                }
            }
            player = mp
            currentPath = path
            onProgress = listener
            listener(0, mp.duration.coerceAtLeast(1), false)
            true
        } catch (_: Exception) {
            release()
            false
        }
    }

    fun togglePlay(): Boolean {
        val mp = player ?: return false
        return try {
            if (mp.isPlaying) {
                mp.pause()
                handler.removeCallbacks(progressRunnable)
                onProgress?.invoke(mp.currentPosition, mp.duration.coerceAtLeast(1), false)
                false
            } else {
                applySpeed(mp, speed)
                mp.start()
                handler.post(progressRunnable)
                onProgress?.invoke(mp.currentPosition, mp.duration.coerceAtLeast(1), true)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun seekToFraction(fraction: Float) {
        val mp = player ?: return
        val dur = mp.duration.coerceAtLeast(1)
        val pos = (dur * fraction.coerceIn(0f, 1f)).toInt()
        try {
            mp.seekTo(pos)
            onProgress?.invoke(pos, dur, mp.isPlaying)
        } catch (_: Exception) {
        }
    }

    fun setSpeed(newSpeed: Float) {
        speed = newSpeed
        val mp = player ?: return
        if (mp.isPlaying) {
            applySpeed(mp, newSpeed)
        }
    }

    private fun applySpeed(mp: MediaPlayer, value: Float) {
        try {
            mp.playbackParams = PlaybackParams().setSpeed(value)
        } catch (_: Exception) {
        }
    }

    fun pause() {
        val mp = player ?: return
        try {
            if (mp.isPlaying) {
                mp.pause()
                handler.removeCallbacks(progressRunnable)
                onProgress?.invoke(mp.currentPosition, mp.duration.coerceAtLeast(1), false)
            }
        } catch (_: Exception) {
        }
    }

    fun release() {
        handler.removeCallbacks(progressRunnable)
        val mp = player
        player = null
        currentPath = null
        onProgress = null
        if (mp != null) {
            try {
                mp.stop()
            } catch (_: Exception) {
            }
            try {
                mp.release()
            } catch (_: Exception) {
            }
        }
    }
}
