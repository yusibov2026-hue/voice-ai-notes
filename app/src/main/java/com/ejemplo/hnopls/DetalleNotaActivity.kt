package com.ejemplo.hnopls

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.ejemplo.hnopls.api.AiClient
import com.ejemplo.hnopls.audio.VoicePlayer
import com.ejemplo.hnopls.i18n.AppStrings
import com.ejemplo.hnopls.model.ActionItem
import com.ejemplo.hnopls.model.AppSettings
import com.ejemplo.hnopls.model.RecordingNote
import com.ejemplo.hnopls.model.SummaryStyle
import com.ejemplo.hnopls.storage.NoteRepository
import com.ejemplo.hnopls.storage.SettingsStore
import com.ejemplo.hnopls.theme.ThemeTokens
import com.ejemplo.hnopls.ui.UiKit
import com.ejemplo.hnopls.ui.WaveformView
import java.io.File
import java.util.concurrent.Executors

class DetalleNotaActivity : Activity() {

    private enum class DetailSection { SUMMARY, TRANSCRIPT }

    private lateinit var repository: NoteRepository
    private lateinit var settingsStore: SettingsStore
    private lateinit var settings: AppSettings
    private lateinit var theme: ThemeTokens
    private lateinit var str: AppStrings
    private val player = VoicePlayer()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private var noteId: String = ""
    private var note: RecordingNote? = null
    private var activeSection = DetailSection.SUMMARY
    private var isProcessing = false
    private var statusMessage = ""
    private var playbackSpeeds = listOf(1.0f, 1.25f, 1.5f, 2.0f)
    private var speedIndex = 0

    private var playerPlayIcon: ImageView? = null
    private var playerWaveform: WaveformView? = null
    private var playerPosText: TextView? = null
    private var playerDurText: TextView? = null
    private var lastPosMs: Int = 0
    private var lastDurMs: Int = 1
    private var isCurrentlyPlaying: Boolean = false

    private lateinit var rootLayout: LinearLayout
    private lateinit var heroLayout: LinearLayout
    private lateinit var scrollBody: LinearLayout
    private var topInsetPx: Int = 0
    private var bottomInsetPx: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = NoteRepository(this)
        settingsStore = SettingsStore(this)
        settings = settingsStore.load()
        theme = ThemeTokens.resolve(this, settings)
        str = AppStrings.resolve(settings.appLanguage)

        noteId = intent.getStringExtra(EXTRA_NOTE_ID).orEmpty()
        note = repository.getById(noteId)
        if (note == null) {
            Toast.makeText(this, str.noteNotFound, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        if (!note!!.hasAiSummary && note!!.hasTranscript) {
            activeSection = DetailSection.TRANSCRIPT
        }

        buildShell()
        preparePlayer()
        renderScreen(animateSection = false)

        val initialError = intent.getStringExtra(EXTRA_ERROR_MSG)
        if (!initialError.isNullOrBlank()) {
            showErrorDialog(initialError)
        }
    }

    override fun onPause() {
        super.onPause()
        player.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        player.release()
        executor.shutdownNow()
    }

    private fun buildShell() {
        topInsetPx = ThemeTokens.fallbackStatusBarHeight(this)
        bottomInsetPx = ThemeTokens.fallbackNavBarHeight(this)

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bgCanvas)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnApplyWindowInsetsListener { _, insets ->
                val (top, bottom) = ThemeTokens.extractSafeInsets(insets)
                if (top != topInsetPx || bottom != bottomInsetPx) {
                    topInsetPx = top
                    bottomInsetPx = bottom
                    heroLayout.setPadding(dp(16f), topInsetPx + dp(12f), dp(16f), dp(20f))
                    scrollBody.setPadding(dp(16f), dp(16f), dp(16f), bottomInsetPx + dp(28f))
                }
                insets
            }
        }

        heroLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        scrollBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(16f), dp(16f), bottomInsetPx + dp(28f))
        }
        scroll.addView(scrollBody)

        rootLayout.addView(heroLayout)
        rootLayout.addView(scroll)
        setContentView(rootLayout)
        theme.applySystemBars(this)
        rootLayout.requestApplyInsets()
    }

    private fun preparePlayer() {
        val n = note ?: return
        lastDurMs = n.durationMs.toInt().coerceAtLeast(1)
        player.prepare(n.audioPath) { pos, dur, playing ->
            lastPosMs = pos
            lastDurMs = dur.coerceAtLeast(1)
            isCurrentlyPlaying = playing
            updatePlayerWidgets()
        }
    }

    private fun updatePlayerWidgets() {
        playerPlayIcon?.setImageDrawable(
            ThemeTokens.tintedIcon(
                this,
                if (isCurrentlyPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                theme.white
            )
        )
        playerPosText?.text = NoteRepository.formatDuration(lastPosMs.toLong())
        playerDurText?.text = NoteRepository.formatDuration(lastDurMs.toLong())
        val frac = (lastPosMs.toFloat() / lastDurMs.toFloat()).coerceIn(0f, 1f)
        playerWaveform?.setPlaybackProgress(frac)
    }

    private fun renderScreen(animateSection: Boolean) {
        val current = note ?: return
        renderHero(current)
        renderBody(current, animateSection)
    }

    private fun renderHero(n: RecordingNote) {
        heroLayout.removeAllViews()
        heroLayout.background = theme.heroDrawable(this, 28f)
        heroLayout.setPadding(dp(16f), topInsetPx + dp(12f), dp(16f), dp(20f))
        theme.applyCardElevation(heroLayout, 4f)

        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        navRow.addView(
            UiKit.createCircleIconButton(
                context = this,
                iconRes = R.drawable.ic_back,
                iconTint = theme.white,
                bgDrawable = theme.circleDrawable(theme.whiteTranslucent),
                sizeDp = 38f,
                iconSizeDp = 20f
            ) { finish() }
        )

        navRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })

        navRow.addView(
            UiKit.createCircleIconButton(
                context = this,
                iconRes = if (n.isFavorite) R.drawable.ic_star else R.drawable.ic_star_outline,
                iconTint = if (n.isFavorite) theme.amber else theme.white,
                bgDrawable = theme.circleDrawable(theme.whiteTranslucent),
                sizeDp = 38f,
                iconSizeDp = 19f
            ) {
                val updated = n.copy(isFavorite = !n.isFavorite)
                note = updated
                repository.upsert(updated)
                renderHero(updated)
            }
        )
        navRow.addView(UiKit.hSpace(this, 8f))

        navRow.addView(
            UiKit.createCircleIconButton(
                context = this,
                iconRes = R.drawable.ic_share,
                iconTint = theme.white,
                bgDrawable = theme.circleDrawable(theme.whiteTranslucent),
                sizeDp = 38f,
                iconSizeDp = 19f
            ) { shareNote(n) }
        )
        navRow.addView(UiKit.hSpace(this, 8f))

        navRow.addView(
            UiKit.createCircleIconButton(
                context = this,
                iconRes = R.drawable.ic_delete,
                iconTint = theme.white,
                bgDrawable = theme.circleDrawable(theme.whiteTranslucent),
                sizeDp = 38f,
                iconSizeDp = 19f
            ) { confirmDelete(n) }
        )
        heroLayout.addView(navRow)
        heroLayout.addView(UiKit.vSpace(this, 14f))

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { promptRenameTitle(n) }
        }
        titleRow.addView(TextView(this).apply {
            text = n.title
            setTextColor(theme.white)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = -0.02f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        titleRow.addView(ImageView(this).apply {
            setImageDrawable(ThemeTokens.tintedIcon(this@DetalleNotaActivity, R.drawable.ic_edit, theme.whiteMuted))
            layoutParams = LinearLayout.LayoutParams(dp(18f), dp(18f)).apply { marginStart = dp(8f) }
        })
        heroLayout.addView(titleRow)
        heroLayout.addView(UiKit.vSpace(this, 8f))

        val metaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val catChip = UiKit.createBadge(this, theme, str.categoryDisplay(n.category), theme.whiteTranslucent, theme.white).apply {
            setOnClickListener { promptChangeCategory(n) }
        }
        metaRow.addView(catChip)
        metaRow.addView(UiKit.hSpace(this, 8f))
        metaRow.addView(TextView(this).apply {
            text = "${NoteRepository.formatDate(n.createdAt, str)} · ${NoteRepository.formatDuration(n.durationMs)}"
            setTextColor(theme.whiteMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        })
        heroLayout.addView(metaRow)
    }

    private fun renderBody(n: RecordingNote, animateSection: Boolean) {
        scrollBody.removeAllViews()

        scrollBody.addView(buildPlayerCard(n))
        scrollBody.addView(UiKit.vSpace(this, 14f))

        if (isProcessing) {
            val procCard = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 16f)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val spinner = ProgressBar(this).apply {
                isIndeterminate = true
                layoutParams = LinearLayout.LayoutParams(dp(24f), dp(24f)).apply { marginEnd = dp(12f) }
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(this).apply {
                text = str.aiWorkingTitle
                setTextColor(theme.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            col.addView(TextView(this).apply {
                text = statusMessage.ifBlank { str.aiWorkingFallback }
                setTextColor(theme.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(0, dp(2f), 0, 0)
            })
            row.addView(spinner)
            row.addView(col)
            procCard.addView(row)
            scrollBody.addView(procCard)
            scrollBody.addView(UiKit.vSpace(this, 14f))
        } else if (!n.hasTranscript) {
            scrollBody.addView(
                UiKit.createPrimaryButton(this, theme, str.transcribeAndSummarizeBtn, R.drawable.ic_sparkle) {
                    runFullAiPipeline(n)
                }
            )
            scrollBody.addView(UiKit.vSpace(this, 14f))
        }

        val segContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = theme.surfaceBoxDrawable(this@DetalleNotaActivity, 14f)
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
        }

        val tabs = listOf(
            DetailSection.SUMMARY to str.tabSummary,
            DetailSection.TRANSCRIPT to str.tabTranscript
        )
        tabs.forEach { (sec, label) ->
            val active = activeSection == sec
            val tabBtn = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(if (active) theme.white else theme.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", if (active) Typeface.BOLD else Typeface.NORMAL)
                if (active) {
                    background = theme.badgeDrawable(this@DetalleNotaActivity, theme.accentPrimary, 11f)
                }
                setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    if (activeSection != sec) {
                        activeSection = sec
                        renderBody(n, animateSection = true)
                    }
                }
            }
            segContainer.addView(tabBtn)
        }
        scrollBody.addView(segContainer)
        scrollBody.addView(UiKit.vSpace(this, 14f))

        val sectionView = when (activeSection) {
            DetailSection.SUMMARY -> buildSummarySection(n)
            DetailSection.TRANSCRIPT -> buildTranscriptSection(n)
        }
        scrollBody.addView(sectionView)

        if (animateSection) {
            sectionView.alpha = 0f
            sectionView.translationY = dp(8f).toFloat()
            sectionView.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(190L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun buildPlayerCard(n: RecordingNote): LinearLayout {
        val card = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 14f, radiusDp = 18f)

        val mainRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val playIcon = ImageView(this).apply {
            setImageDrawable(
                ThemeTokens.tintedIcon(
                    this@DetalleNotaActivity,
                    if (isCurrentlyPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                    theme.white
                )
            )
            layoutParams = FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER)
        }
        playerPlayIcon = playIcon

        val playBtn = FrameLayout(this).apply {
            background = theme.gradientCircleDrawable()
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(46f), dp(46f)).apply { marginEnd = dp(12f) }
            addView(playIcon)
            setOnClickListener {
                if (!File(n.audioPath).exists()) {
                    Toast.makeText(this@DetalleNotaActivity, str.audioNotFound, Toast.LENGTH_SHORT).show()
                } else {
                    player.togglePlay()
                }
            }
        }

        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val wf = WaveformView(this).apply {
            configureColors(theme.accentPrimary, theme.border)
            val frac = (lastPosMs.toFloat() / lastDurMs.toFloat()).coerceIn(0f, 1f)
            setStaticWaveform(n.waveformPeaks, frac) { seekFrac ->
                player.seekToFraction(seekFrac)
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38f))
        }
        playerWaveform = wf
        rightCol.addView(wf)
        rightCol.addView(UiKit.vSpace(this, 4f))

        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val posTv = TextView(this).apply {
            text = NoteRepository.formatDuration(lastPosMs.toLong())
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        }
        val durTv = TextView(this).apply {
            text = NoteRepository.formatDuration(lastDurMs.toLong())
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        playerPosText = posTv
        playerDurText = durTv

        val speedBtn = TextView(this).apply {
            val sp = playbackSpeeds[speedIndex]
            text = if (sp == 1.0f) "1x" else "${sp}x"
            setTextColor(theme.accentPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = theme.badgeDrawable(this@DetalleNotaActivity, theme.accentSoft, 8f)
            setPadding(dp(8f), dp(3f), dp(8f), dp(3f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(10f) }
            setOnClickListener {
                speedIndex = (speedIndex + 1) % playbackSpeeds.size
                val next = playbackSpeeds[speedIndex]
                player.setSpeed(next)
                text = if (next == 1.0f) "1x" else "${next}x"
            }
        }

        timeRow.addView(posTv)
        timeRow.addView(durTv)
        timeRow.addView(speedBtn)
        rightCol.addView(timeRow)

        mainRow.addView(playBtn)
        mainRow.addView(rightCol)
        card.addView(mainRow)
        return card
    }

    private fun buildSummarySection(n: RecordingNote): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        if (!n.hasAiSummary) {
            val emptyCard = UiKit.createCard(this, theme, paddingH = 20f, paddingV = 24f)
            emptyCard.gravity = Gravity.CENTER_HORIZONTAL
            emptyCard.addView(ImageView(this).apply {
                setImageDrawable(ThemeTokens.tintedIcon(this@DetalleNotaActivity, R.drawable.ic_sparkle, theme.amber))
                layoutParams = LinearLayout.LayoutParams(dp(34f), dp(34f))
            })
            emptyCard.addView(UiKit.vSpace(this, 10f))
            emptyCard.addView(TextView(this).apply {
                text = str.noSummaryTitle
                setTextColor(theme.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            emptyCard.addView(UiKit.vSpace(this, 4f))
            emptyCard.addView(TextView(this).apply {
                text = str.noSummaryBody
                setTextColor(theme.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
            })
            if (n.hasTranscript && !isProcessing) {
                emptyCard.addView(UiKit.vSpace(this, 16f))
                emptyCard.addView(UiKit.createPrimaryButton(this, theme, str.createSummaryBtn, R.drawable.ic_sparkle, 46f) {
                    runResummarize(n, settings.summaryStyle)
                })
            }
            col.addView(emptyCard)
            return col
        }

        if (n.summary.isNotBlank()) {
            val sumCard = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 16f)
            sumCard.addView(UiKit.createSectionHeader(this, theme, str.sectionSummary, str.copyAction) {
                copyToClipboard(NoteRepository.buildExportMarkdown(n, str), str.copiedSummaryToast)
            })
            if (n.summaryStyleUsed.isNotBlank()) {
                val styleDisplay = SummaryStyle.values()
                    .firstOrNull { it.id == n.summaryStyleUsed }
                    ?.let { str.summaryStyleLabel(it) }
                    ?: n.summaryStyleUsed
                sumCard.addView(UiKit.vSpace(this, 6f))
                val badgeWrap = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                badgeWrap.addView(
                    UiKit.createBadge(this, theme, str.styleBadge(styleDisplay), theme.amberSoft, theme.amber, R.drawable.ic_sparkle)
                )
                sumCard.addView(badgeWrap)
            }
            sumCard.addView(UiKit.vSpace(this, 10f))
            sumCard.addView(TextView(this).apply {
                text = n.summary
                setTextColor(theme.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setLineSpacing(dp(4.5f).toFloat(), 1f)
            })
            col.addView(sumCard)
            col.addView(UiKit.vSpace(this, 12f))
        }

        if (n.keyPoints.isNotEmpty()) {
            val kpCard = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 16f)
            kpCard.addView(UiKit.createSectionHeader(this, theme, str.sectionKeyPoints))
            kpCard.addView(UiKit.vSpace(this, 10f))
            n.keyPoints.forEachIndexed { idx, point ->
                if (idx > 0) kpCard.addView(UiKit.vSpace(this, 9f))
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.TOP
                }
                val dot = View(this).apply {
                    background = theme.circleDrawable(theme.accentPrimary, android.graphics.Color.TRANSPARENT)
                    layoutParams = LinearLayout.LayoutParams(dp(7f), dp(7f)).apply {
                        topMargin = dp(7f)
                        marginEnd = dp(10f)
                    }
                }
                row.addView(dot)
                row.addView(TextView(this).apply {
                    text = point
                    setTextColor(theme.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setLineSpacing(dp(3.5f).toFloat(), 1f)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                kpCard.addView(row)
            }
            col.addView(kpCard)
            col.addView(UiKit.vSpace(this, 12f))
        }

        if (n.actionItems.isNotEmpty()) {
            val actCard = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 16f)
            val doneCount = n.actionItems.count { it.done }
            actCard.addView(UiKit.createSectionHeader(this, theme, str.sectionTasks(doneCount, n.actionItems.size)))
            actCard.addView(UiKit.vSpace(this, 10f))

            n.actionItems.forEachIndexed { idx, item ->
                if (idx > 0) actCard.addView(UiKit.vSpace(this, 8f))
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = theme.surfaceBoxDrawable(this@DetalleNotaActivity, 12f)
                    setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                    setOnClickListener {
                        val updatedItems = n.actionItems.toMutableList()
                        updatedItems[idx] = item.copy(done = !item.done)
                        val updated = n.copy(actionItems = updatedItems)
                        note = updated
                        repository.upsert(updated)
                        renderBody(updated, animateSection = false)
                    }
                }

                val checkBox = FrameLayout(this).apply {
                    background = if (item.done) {
                        theme.badgeDrawable(this@DetalleNotaActivity, theme.accentPrimary, 7f)
                    } else {
                        theme.cardDrawable(this@DetalleNotaActivity, 7f, 1.5f)
                    }
                    layoutParams = LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { marginEnd = dp(10f) }
                    if (item.done) {
                        addView(ImageView(this@DetalleNotaActivity).apply {
                            setImageDrawable(ThemeTokens.tintedIcon(this@DetalleNotaActivity, R.drawable.ic_check, theme.white))
                            layoutParams = FrameLayout.LayoutParams(dp(14f), dp(14f), Gravity.CENTER)
                        })
                    }
                }

                val tv = TextView(this).apply {
                    text = item.text
                    setTextColor(if (item.done) theme.textSecondary else theme.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    if (item.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }

                row.addView(checkBox)
                row.addView(tv)
                actCard.addView(row)
            }
            col.addView(actCard)
            col.addView(UiKit.vSpace(this, 12f))
        }

        if (n.hasTranscript && !isProcessing) {
            val regenCard = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 14f)
            regenCard.addView(TextView(this).apply {
                text = str.regenerateStyleTitle
                setTextColor(theme.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            })
            regenCard.addView(UiKit.vSpace(this, 10f))
            val styleScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val styleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            SummaryStyle.values().forEachIndexed { idx, st ->
                if (idx > 0) styleRow.addView(UiKit.hSpace(this, 8f))
                val active = n.summaryStyleUsed == st.id
                styleRow.addView(UiKit.createPill(this, theme, str.summaryStyleLabel(st), active) {
                    runResummarize(n, st)
                })
            }
            styleScroll.addView(styleRow)
            regenCard.addView(styleScroll)
            col.addView(regenCard)
        }

        return col
    }

    private fun buildTranscriptSection(n: RecordingNote): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        if (!n.hasTranscript) {
            val emptyCard = UiKit.createCard(this, theme, paddingH = 20f, paddingV = 24f)
            emptyCard.gravity = Gravity.CENTER_HORIZONTAL
            emptyCard.addView(TextView(this).apply {
                text = str.noTranscriptTitle
                setTextColor(theme.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            emptyCard.addView(UiKit.vSpace(this, 4f))
            emptyCard.addView(TextView(this).apply {
                text = str.noTranscriptBody
                setTextColor(theme.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
            })
            col.addView(emptyCard)
            return col
        }

        val card = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 16f)
        val words = n.transcript.trim().split(Regex("\\s+")).count { it.isNotBlank() }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val engLabel = n.transcriptionEngineUsed.ifBlank { "AI" }
        topRow.addView(UiKit.createBadge(this, theme, engLabel, theme.accentSoft, theme.accentPrimary, R.drawable.ic_mic))
        topRow.addView(UiKit.hSpace(this, 6f))
        topRow.addView(UiKit.createBadge(this, theme, str.wordCount(words), theme.surfaceFill, theme.textSecondary))
        topRow.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })

        topRow.addView(
            UiKit.createCircleIconButton(
                context = this,
                iconRes = R.drawable.ic_edit,
                iconTint = theme.accentPrimary,
                bgDrawable = theme.circleDrawable(theme.accentSoft, theme.rippleLight),
                sizeDp = 34f,
                iconSizeDp = 16f
            ) { promptEditTranscript(n) }
        )
        topRow.addView(UiKit.hSpace(this, 6f))
        topRow.addView(
            UiKit.createCircleIconButton(
                context = this,
                iconRes = R.drawable.ic_copy,
                iconTint = theme.accentPrimary,
                bgDrawable = theme.circleDrawable(theme.accentSoft, theme.rippleLight),
                sizeDp = 34f,
                iconSizeDp = 16f
            ) { copyToClipboard(n.transcript, str.copiedTranscriptToast) }
        )
        card.addView(topRow)
        card.addView(UiKit.vSpace(this, 12f))

        card.addView(TextView(this).apply {
            text = n.transcript
            setTextColor(theme.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setLineSpacing(dp(5f).toFloat(), 1f)
            setTextIsSelectable(true)
        })
        col.addView(card)

        if (!isProcessing) {
            col.addView(UiKit.vSpace(this, 12f))
            col.addView(UiKit.createSecondaryButton(this, theme, str.retranscribeBtn, R.drawable.ic_mic, theme.textPrimary) {
                runFullAiPipeline(n)
            })
        }

        return col
    }

    // -------------------------------------------------------------------------
    // AI PIPELINES
    // -------------------------------------------------------------------------

    private fun runFullAiPipeline(n: RecordingNote) {
        if (isProcessing) return
        settings = settingsStore.load()
        str = AppStrings.resolve(settings.appLanguage)
        isProcessing = true
        statusMessage = str.stagePreparing
        renderScreen(animateSection = false)

        val snapStrings = str
        executor.execute {
            try {
                val out = AiClient.processRecording(
                    audioFile = File(n.audioPath),
                    settings = settings,
                    strings = snapStrings,
                    onStage = { stage ->
                        mainHandler.post {
                            statusMessage = stage
                            if (!isFinishing) renderBody(n, animateSection = false)
                        }
                    }
                )
                val updated = n.copy(
                    title = out.summary.title.ifBlank { n.title },
                    category = out.summary.category,
                    transcript = out.transcript,
                    summary = out.summary.summary,
                    keyPoints = out.summary.keyPoints,
                    actionItems = out.summary.actionItems.map { ActionItem(it, false) },
                    transcriptionEngineUsed = out.engineUsed,
                    summaryStyleUsed = settings.summaryStyle.id
                )
                repository.upsert(updated)
                mainHandler.post {
                    note = updated
                    isProcessing = false
                    statusMessage = ""
                    activeSection = DetailSection.SUMMARY
                    if (!isFinishing) {
                        Toast.makeText(this, snapStrings.toastAiDone, Toast.LENGTH_SHORT).show()
                        renderScreen(animateSection = true)
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    isProcessing = false
                    statusMessage = ""
                    if (!isFinishing) {
                        renderScreen(animateSection = false)
                        showErrorDialog(e.message ?: snapStrings.toastAiErrorFallback)
                    }
                }
            }
        }
    }

    private fun runResummarize(n: RecordingNote, style: SummaryStyle) {
        if (isProcessing || n.transcript.isBlank()) return
        settings = settingsStore.load()
        str = AppStrings.resolve(settings.appLanguage)
        isProcessing = true
        statusMessage = str.stageStyle(style)
        renderBody(n, animateSection = false)

        val snapStrings = str
        executor.execute {
            try {
                val res = AiClient.summarizeOnly(
                    transcript = n.transcript,
                    settings = settings,
                    strings = snapStrings,
                    style = style,
                    onStage = { stage ->
                        mainHandler.post {
                            statusMessage = stage
                            if (!isFinishing) renderBody(n, animateSection = false)
                        }
                    }
                )
                val updated = n.copy(
                    title = res.title.ifBlank { n.title },
                    category = res.category,
                    summary = res.summary,
                    keyPoints = res.keyPoints,
                    actionItems = res.actionItems.map { ActionItem(it, false) },
                    summaryStyleUsed = style.id
                )
                repository.upsert(updated)
                mainHandler.post {
                    note = updated
                    isProcessing = false
                    statusMessage = ""
                    activeSection = DetailSection.SUMMARY
                    if (!isFinishing) {
                        Toast.makeText(this, snapStrings.toastSummaryUpdated, Toast.LENGTH_SHORT).show()
                        renderScreen(animateSection = true)
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    isProcessing = false
                    statusMessage = ""
                    if (!isFinishing) {
                        renderBody(n, animateSection = false)
                        showErrorDialog(e.message ?: snapStrings.toastAiErrorFallback)
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // DIALOGS & UTILITIES
    // -------------------------------------------------------------------------

    private fun promptRenameTitle(n: RecordingNote) {
        val input = EditText(this).apply {
            setText(n.title)
            setSelection(text.length)
            setPadding(dp(20f), dp(14f), dp(20f), dp(14f))
        }
        AlertDialog.Builder(this)
            .setTitle(str.dialogRenameTitle)
            .setView(input)
            .setPositiveButton(str.save) { _, _ ->
                val newTitle = input.text.toString().trim()
                if (newTitle.isNotEmpty()) {
                    val updated = n.copy(title = newTitle)
                    note = updated
                    repository.upsert(updated)
                    renderHero(updated)
                }
            }
            .setNegativeButton(str.cancel, null)
            .show()
    }

    private fun promptChangeCategory(n: RecordingNote) {
        val catIds = AppStrings.NOTE_CATEGORY_IDS
        val labels = catIds.map { str.categoryDisplay(it) }.toTypedArray()
        val currentIdx = catIds.indexOf(AppStrings.normalizeCategory(n.category)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(str.dialogCategoryTitle)
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                val updated = n.copy(category = catIds[which])
                note = updated
                repository.upsert(updated)
                renderHero(updated)
                dialog.dismiss()
            }
            .setNegativeButton(str.cancel, null)
            .show()
    }

    private fun promptEditTranscript(n: RecordingNote) {
        val input = EditText(this).apply {
            setText(n.transcript)
            minLines = 6
            maxLines = 14
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(18f), dp(14f), dp(18f), dp(14f))
        }
        AlertDialog.Builder(this)
            .setTitle(str.dialogEditTranscriptTitle)
            .setView(input)
            .setPositiveButton(str.save) { _, _ ->
                val updated = n.copy(transcript = input.text.toString().trim())
                note = updated
                repository.upsert(updated)
                renderBody(updated, animateSection = false)
            }
            .setNegativeButton(str.cancel, null)
            .show()
    }

    private fun confirmDelete(n: RecordingNote) {
        AlertDialog.Builder(this)
            .setTitle(str.dialogDeleteTitle)
            .setMessage(str.dialogDeleteBody)
            .setPositiveButton(str.delete) { _, _ ->
                player.release()
                repository.delete(n.id)
                Toast.makeText(this, str.toastDeleted, Toast.LENGTH_SHORT).show()
                finish()
            }
            .setNegativeButton(str.cancel, null)
            .show()
    }

    private fun shareNote(n: RecordingNote) {
        val md = NoteRepository.buildExportMarkdown(n, str)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, n.title)
            putExtra(Intent.EXTRA_TEXT, md)
        }
        startActivity(Intent.createChooser(shareIntent, str.shareChooserTitle))
    }

    private fun copyToClipboard(text: String, toastMsg: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(str.appTitle, text))
        Toast.makeText(this, toastMsg, Toast.LENGTH_SHORT).show()
    }

    private fun showErrorDialog(message: String) {
        AlertDialog.Builder(this)
            .setTitle(str.dialogAiErrorTitle)
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun dp(v: Float): Int = UiKit.dp(this, v)

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
        const val EXTRA_ERROR_MSG = "extra_error_msg"
    }
}
