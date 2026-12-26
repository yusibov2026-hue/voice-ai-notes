package com.ejemplo.hnopls.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.ejemplo.hnopls.theme.ThemeTokens
import kotlin.math.max
import kotlin.math.sin

class WaveformView(context: Context) : View(context) {

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val inactivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()

    private var barCount = 42
    private var liveAmplitudes = FloatArray(barCount) { 0.14f }
    private var displayAmplitudes = FloatArray(barCount) { 0.14f }
    private var staticPeaks: List<Float>? = null
    private var progressFraction: Float = 0f
    private var interactiveSeek = false
    private var onSeekListener: ((Float) -> Unit)? = null
    private var isRecordingMode = true
    private var idlePhase = 0f

    fun configureColors(activeColor: Int, inactiveColor: Int) {
        activePaint.color = activeColor
        inactivePaint.color = inactiveColor
        invalidate()
    }

    fun setStaticWaveform(peaks: List<Float>, progress: Float = 0f, onSeek: ((Float) -> Unit)? = null) {
        isRecordingMode = false
        staticPeaks = if (peaks.isEmpty()) {
            List(42) { i -> (0.22f + 0.55f * kotlin.math.abs(sin(i * 0.45))).toFloat().coerceIn(0.15f, 0.92f) }
        } else {
            peaks
        }
        progressFraction = progress.coerceIn(0f, 1f)
        interactiveSeek = onSeek != null
        onSeekListener = onSeek
        invalidate()
    }

    fun setPlaybackProgress(progress: Float) {
        progressFraction = progress.coerceIn(0f, 1f)
        invalidate()
    }

    fun resetLive() {
        isRecordingMode = true
        staticPeaks = null
        interactiveSeek = false
        for (i in 0 until barCount) {
            liveAmplitudes[i] = 0.12f
            displayAmplitudes[i] = 0.12f
        }
        invalidate()
    }

    fun pushLiveAmplitude(amp: Float) {
        isRecordingMode = true
        staticPeaks = null
        val clamped = amp.coerceIn(0.08f, 1f)
        for (i in 0 until barCount - 1) {
            liveAmplitudes[i] = liveAmplitudes[i + 1]
        }
        liveAmplitudes[barCount - 1] = clamped
        for (i in 0 until barCount) {
            displayAmplitudes[i] = displayAmplitudes[i] + (liveAmplitudes[i] - displayAmplitudes[i]) * 0.55f
        }
        invalidate()
    }

    fun renderIdleBreath() {
        isRecordingMode = true
        idlePhase += 0.12f
        for (i in 0 until barCount) {
            val wave = 0.14f + 0.08f * ((sin((i * 0.35 + idlePhase).toDouble()) + 1.0) * 0.5).toFloat()
            displayAmplitudes[i] = wave
        }
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactiveSeek || width <= 0) return super.onTouchEvent(event)
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val frac = (event.x / width.toFloat()).coerceIn(0f, 1f)
                progressFraction = frac
                onSeekListener?.invoke(frac)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val bars = staticPeaks ?: displayAmplitudes.toList()
        val count = bars.size.coerceAtLeast(1)
        val gap = ThemeTokens.dpF(context, 3.2f)
        val totalGap = gap * (count - 1)
        val barWidth = max(ThemeTokens.dpF(context, 2.5f), (w - totalGap) / count)
        val radius = barWidth / 2f
        val maxBarH = h - ThemeTokens.dpF(context, 8f)
        val minBarH = ThemeTokens.dpF(context, 6f)
        val centerY = h / 2f

        for (i in 0 until count) {
            val amp = bars[i].coerceIn(0.08f, 1f)
            val barH = minBarH + (maxBarH - minBarH) * amp
            val left = i * (barWidth + gap)
            val top = centerY - barH / 2f
            rect.set(left, top, left + barWidth, top + barH)

            val paint = if (isRecordingMode) {
                // Fade older bars slightly on the left for a sleek live-scrolling look
                val ratio = (i.toFloat() / count.toFloat())
                if (amp > 0.16f || ratio > 0.65f) activePaint else inactivePaint
            } else {
                val frac = (i + 0.5f) / count.toFloat()
                if (frac <= progressFraction) activePaint else inactivePaint
            }
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }
}
