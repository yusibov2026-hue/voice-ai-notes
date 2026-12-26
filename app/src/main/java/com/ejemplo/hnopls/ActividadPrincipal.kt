package com.ejemplo.hnopls

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.ejemplo.hnopls.api.AiClient
import com.ejemplo.hnopls.audio.VoiceRecorder
import com.ejemplo.hnopls.i18n.AppStrings
import com.ejemplo.hnopls.model.AccentPalettes
import com.ejemplo.hnopls.model.ActionItem
import com.ejemplo.hnopls.model.AppLanguage
import com.ejemplo.hnopls.model.AppSettings
import com.ejemplo.hnopls.model.GeminiModels
import com.ejemplo.hnopls.model.RecordingNote
import com.ejemplo.hnopls.model.SummaryStyle
import com.ejemplo.hnopls.model.ThemeMode
import com.ejemplo.hnopls.model.TranscriptionEngine
import com.ejemplo.hnopls.storage.NoteRepository
import com.ejemplo.hnopls.storage.SettingsStore
import com.ejemplo.hnopls.theme.ThemeTokens
import com.ejemplo.hnopls.ui.UiKit
import com.ejemplo.hnopls.ui.WaveformView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

class ActividadPrincipal : Activity() {

    private enum class Tab { RECORD, HISTORY, SETTINGS }

    private lateinit var settingsStore: SettingsStore
    private lateinit var repository: NoteRepository
    private lateinit var recorder: VoiceRecorder

    private var settings = AppSettings()
    private lateinit var theme: ThemeTokens
    private lateinit var str: AppStrings
    private var currentTab = Tab.RECORD
    private var selectedCategory = "all"
    private var searchQuery = ""
    private var isProcessingAi = false
    private var processingStatusText = ""
    private var availableGeminiModels: List<String> = GeminiModels.DEFAULT_LIST

    private var topInsetPx: Int = 0
    private var bottomInsetPx: Int = 0

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private lateinit var rootFrame: FrameLayout
    private lateinit var mainColumn: LinearLayout
    private lateinit var heroContainer: LinearLayout
    private lateinit var contentContainer: FrameLayout
    private lateinit var floatingNavHost: FrameLayout

    private var waveformView: WaveformView? = null
    private var timerTextView: TextView? = null
    private var recordStatusBadge: TextView? = null
    private var recordControlsHost: LinearLayout? = null
    private var pulseRingView: View? = null
    private var pulseAnim: AnimatorSet? = null

    // Active Settings draft inputs for auto-save on tab leave / pause
    private var activeGroqKeyInput: android.widget.EditText? = null
    private var activeGeminiKeyInput: android.widget.EditText? = null
    private var activeCustomModelInput: android.widget.EditText? = null

    private val idleBreathRunnable = object : Runnable {
        override fun run() {
            if (currentTab == Tab.RECORD && recorder.state == VoiceRecorder.State.IDLE) {
                waveformView?.renderIdleBreath()
                mainHandler.postDelayed(this, 85L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsStore = SettingsStore(this)
        repository = NoteRepository(this)
        recorder = VoiceRecorder(this)
        settings = settingsStore.load()
        theme = ThemeTokens.resolve(this, settings)
        str = AppStrings.resolve(settings.appLanguage)
        topInsetPx = ThemeTokens.fallbackStatusBarHeight(this)
        bottomInsetPx = ThemeTokens.fallbackNavBarHeight(this)

        buildShell()
        renderAll(animateContent = false)
    }

    override fun onResume() {
        super.onResume()
        settings = settingsStore.load()
        theme = ThemeTokens.resolve(this, settings)
        str = AppStrings.resolve(settings.appLanguage)
        theme.applySystemBars(this)
        renderAll(animateContent = false)
        if (currentTab == Tab.RECORD && recorder.state == VoiceRecorder.State.IDLE) {
            mainHandler.removeCallbacks(idleBreathRunnable)
            mainHandler.post(idleBreathRunnable)
        }
    }

    override fun onPause() {
        super.onPause()
        persistSettingsDraftIfActive()
        mainHandler.removeCallbacks(idleBreathRunnable)
        stopPulseAnimation()
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(idleBreathRunnable)
        stopPulseAnimation()
        if (recorder.state != VoiceRecorder.State.IDLE) {
            recorder.cancel()
        }
        executor.shutdownNow()
    }

    private fun buildShell() {
        rootFrame = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnApplyWindowInsetsListener { _, insets ->
                val (top, bottom) = ThemeTokens.extractSafeInsets(insets)
                if (top != topInsetPx || bottom != bottomInsetPx) {
                    topInsetPx = top
                    bottomInsetPx = bottom
                    renderHeroHeader()
                    renderCurrentTab(animate = false)
                    renderFloatingNav()
                }
                insets
            }
        }

        mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        heroContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        contentContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        floatingNavHost = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            )
        }

        mainColumn.addView(heroContainer)
        mainColumn.addView(contentContainer)
        rootFrame.addView(mainColumn)
        rootFrame.addView(floatingNavHost)
        setContentView(rootFrame)
        rootFrame.requestApplyInsets()
    }

    private fun renderAll(animateContent: Boolean) {
        theme = ThemeTokens.resolve(this, settings)
        str = AppStrings.resolve(settings.appLanguage)
        theme.applySystemBars(this)
        rootFrame.setBackgroundColor(theme.bgCanvas)
        renderHeroHeader()
        renderCurrentTab(animateContent)
        renderFloatingNav()
    }

    private fun renderHeroHeader() {
        heroContainer.removeAllViews()
        heroContainer.background = theme.heroDrawable(this, 28f)
        heroContainer.setPadding(dp(20f), topInsetPx + dp(14f), dp(20f), dp(20f))
        theme.applyCardElevation(heroContainer, 4f)

        val notes = repository.getAll()
        val aiCount = notes.count { it.hasAiSummary }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val screenTitle = when (currentTab) {
            Tab.RECORD -> str.appTitle
            Tab.HISTORY -> str.screenHistory
            Tab.SETTINGS -> str.screenSettings
        }

        val subtitle = when (currentTab) {
            Tab.RECORD -> when (recorder.state) {
                VoiceRecorder.State.RECORDING -> str.subtitleRecording
                VoiceRecorder.State.PAUSED -> str.subtitlePaused
                VoiceRecorder.State.IDLE -> if (isProcessingAi) processingStatusText else {
                    str.subtitleRecordStats(notes.size, aiCount)
                }
            }
            Tab.HISTORY -> str.subtitleHistoryStats(notes.size, aiCount)
            Tab.SETTINGS -> str.subtitleSettings
        }

        titleCol.addView(TextView(this).apply {
            text = screenTitle
            setTextColor(theme.white)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = -0.02f
        })

        titleCol.addView(TextView(this).apply {
            text = subtitle
            setTextColor(theme.whiteMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(0, dp(3f), 0, 0)
        })
        topRow.addView(titleCol)

        val themeIcon = if (theme.isDark) R.drawable.ic_sun else R.drawable.ic_moon
        topRow.addView(
            UiKit.createCircleIconButton(
                context = this,
                iconRes = themeIcon,
                iconTint = theme.white,
                bgDrawable = theme.circleDrawable(theme.whiteTranslucent),
                sizeDp = 40f,
                iconSizeDp = 20f
            ) {
                persistSettingsDraftIfActive()
                val nextMode = if (theme.isDark) ThemeMode.LIGHT else ThemeMode.DARK
                settings = settings.copy(themeMode = nextMode)
                settingsStore.save(settings)
                renderAll(animateContent = false)
            }
        )

        if (currentTab != Tab.SETTINGS) {
            topRow.addView(UiKit.hSpace(this, 8f))
            topRow.addView(
                UiKit.createCircleIconButton(
                    context = this,
                    iconRes = R.drawable.ic_upload,
                    iconTint = theme.white,
                    bgDrawable = theme.circleDrawable(theme.whiteTranslucent),
                    sizeDp = 40f,
                    iconSizeDp = 19f
                ) {
                    launchAudioImport()
                }
            )
        }

        heroContainer.addView(topRow)
    }

    private fun renderCurrentTab(animate: Boolean) {
        mainHandler.removeCallbacks(idleBreathRunnable)
        stopPulseAnimation()
        activeGroqKeyInput = null
        activeGeminiKeyInput = null
        activeCustomModelInput = null
        contentContainer.removeAllViews()

        val pageView: View = when (currentTab) {
            Tab.RECORD -> buildRecordTab()
            Tab.HISTORY -> buildHistoryTab()
            Tab.SETTINGS -> buildSettingsTab()
        }

        contentContainer.addView(
            pageView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        if (animate) {
            pageView.alpha = 0f
            pageView.translationY = dp(10f).toFloat()
            pageView.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(210L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun floatingBottomClearance(): Int = bottomInsetPx + dp(104f)

    // -------------------------------------------------------------------------
    // TAB 1: RECORD STUDIO
    // -------------------------------------------------------------------------

    private fun buildRecordTab(): View {
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(16f), 0, floatingBottomClearance())
        }

        val paddedTop = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), 0, dp(16f), 0)
        }

        val hasGroq = settings.groqApiKey.isNotBlank()
        val hasGemini = settings.geminiApiKey.isNotBlank()
        if (!hasGroq && !hasGemini) {
            val setupCard = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 14f, clickable = true)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val iconWrap = FrameLayout(this).apply {
                background = theme.badgeDrawable(this@ActividadPrincipal, theme.amberSoft, 12f)
                layoutParams = LinearLayout.LayoutParams(dp(42f), dp(42f)).apply { marginEnd = dp(12f) }
                addView(ImageView(this@ActividadPrincipal).apply {
                    setImageDrawable(ThemeTokens.tintedIcon(this@ActividadPrincipal, R.drawable.ic_sparkle, theme.amber))
                    layoutParams = FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER)
                })
            }
            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(this).apply {
                text = str.connectApiTitle
                setTextColor(theme.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            textCol.addView(TextView(this).apply {
                text = str.connectApiSubtitle
                setTextColor(theme.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, dp(2f), 0, 0)
            })
            row.addView(iconWrap)
            row.addView(textCol)
            row.addView(TextView(this).apply {
                text = str.setupAction
                setTextColor(theme.accentPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(dp(8f), 0, 0, 0)
            })
            setupCard.addView(row)
            setupCard.setOnClickListener { switchTab(Tab.SETTINGS) }
            paddedTop.addView(setupCard)
            paddedTop.addView(UiKit.vSpace(this, 14f))
        } else {
            val engineStrip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val transLabel = if (hasGroq && settings.transcriptionEngine == TranscriptionEngine.GROQ_WHISPER) {
                "Groq Whisper"
            } else if (hasGemini) {
                "Gemini Audio"
            } else {
                "Groq Whisper"
            }
            val sumLabel = if (hasGemini) settings.geminiModel else "Groq Llama"
            engineStrip.addView(
                UiKit.createBadge(this, theme, transLabel, theme.accentSoft, theme.accentPrimary, R.drawable.ic_mic)
            )
            engineStrip.addView(UiKit.hSpace(this, 8f))
            engineStrip.addView(
                UiKit.createBadge(this, theme, sumLabel, theme.amberSoft, theme.amber, R.drawable.ic_sparkle)
            )
            paddedTop.addView(engineStrip)
            paddedTop.addView(UiKit.vSpace(this, 12f))
        }

        if (isProcessingAi) {
            val procCard = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 14f)
            val procRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            procRow.addView(ImageView(this).apply {
                setImageDrawable(ThemeTokens.tintedIcon(this@ActividadPrincipal, R.drawable.ic_sparkle, theme.amber))
                layoutParams = LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { marginEnd = dp(10f) }
            })
            procRow.addView(TextView(this).apply {
                text = processingStatusText.ifBlank { str.processingFallback }
                setTextColor(theme.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            procCard.addView(procRow)
            paddedTop.addView(procCard)
            paddedTop.addView(UiKit.vSpace(this, 14f))
        }

        // Studio Recording Card
        val studioCard = UiKit.createCard(this, theme, paddingH = 20f, paddingV = 22f, radiusDp = 22f)
        studioCard.gravity = Gravity.CENTER_HORIZONTAL

        val statusView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        recordStatusBadge = statusView
        studioCard.addView(statusView)
        studioCard.addView(UiKit.vSpace(this, 14f))

        val timerView = TextView(this).apply {
            text = NoteRepository.formatDuration(recorder.currentElapsedMs())
            setTextColor(theme.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
            typeface = Typeface.create("sans-serif-light", Typeface.BOLD)
            letterSpacing = 0.03f
            gravity = Gravity.CENTER
        }
        timerTextView = timerView
        studioCard.addView(timerView)
        studioCard.addView(UiKit.vSpace(this, 16f))

        val wf = WaveformView(this).apply {
            configureColors(
                activeColor = if (recorder.state == VoiceRecorder.State.RECORDING) theme.error else theme.accentPrimary,
                inactiveColor = theme.border
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(88f))
        }
        waveformView = wf
        studioCard.addView(wf)
        studioCard.addView(UiKit.vSpace(this, 22f))

        val controlsHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        recordControlsHost = controlsHost
        studioCard.addView(controlsHost)
        refreshRecorderUiState()

        paddedTop.addView(studioCard)
        paddedTop.addView(UiKit.vSpace(this, 18f))
        paddedTop.addView(UiKit.createSectionHeader(this, theme, str.summaryStyleHeader))
        body.addView(paddedTop)
        body.addView(UiKit.vSpace(this, 10f))

        // Full-bleed edge-to-edge HorizontalScrollView with comfortable side padding
        val styleScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            setPadding(dp(16f), 0, dp(16f), 0)
        }
        val styleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        SummaryStyle.values().forEachIndexed { idx, st ->
            if (idx > 0) styleRow.addView(UiKit.hSpace(this, 8f))
            styleRow.addView(
                UiKit.createPill(this, theme, str.summaryStyleLabel(st), settings.summaryStyle == st) {
                    settings = settings.copy(summaryStyle = st)
                    settingsStore.save(settings)
                    renderCurrentTab(animate = false)
                }.apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
                }
            )
        }
        styleScroll.addView(styleRow)
        body.addView(styleScroll)
        body.addView(UiKit.vSpace(this, 20f))

        val paddedBottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), 0, dp(16f), 0)
        }
        val latest = repository.getAll().firstOrNull()
        if (latest != null) {
            paddedBottom.addView(UiKit.createSectionHeader(this, theme, str.latestRecordingHeader, str.seeAllHistory) {
                switchTab(Tab.HISTORY)
            })
            paddedBottom.addView(UiKit.vSpace(this, 10f))
            paddedBottom.addView(buildNoteCard(latest))
        } else {
            val hintCard = UiKit.createCard(this, theme, paddingH = 18f, paddingV = 16f)
            hintCard.addView(TextView(this).apply {
                text = str.howItWorksTitle
                setTextColor(theme.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            hintCard.addView(UiKit.vSpace(this, 6f))
            hintCard.addView(TextView(this).apply {
                text = str.howItWorksBody
                setTextColor(theme.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setLineSpacing(dp(4f).toFloat(), 1f)
            })
            paddedBottom.addView(hintCard)
        }
        body.addView(paddedBottom)

        scroll.addView(body)

        if (recorder.state == VoiceRecorder.State.IDLE) {
            mainHandler.post(idleBreathRunnable)
        }
        return scroll
    }

    private fun refreshRecorderUiState() {
        val statusView = recordStatusBadge ?: return
        val controls = recordControlsHost ?: return
        val wf = waveformView

        stopPulseAnimation()
        controls.removeAllViews()

        when (recorder.state) {
            VoiceRecorder.State.IDLE -> {
                statusView.text = str.statusReady
                statusView.setTextColor(theme.accentPrimary)
                statusView.background = theme.badgeDrawable(this, theme.accentSoft, 12f)
                wf?.configureColors(theme.accentPrimary, theme.border)

                val micWrap = FrameLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(96f), dp(96f))
                }
                val outerHalo = View(this).apply {
                    background = theme.circleDrawable(theme.accentSoft, Color.TRANSPARENT)
                    layoutParams = FrameLayout.LayoutParams(dp(92f), dp(92f), Gravity.CENTER)
                }
                val recordBtn = UiKit.createCircleIconButton(
                    context = this,
                    iconRes = R.drawable.ic_mic_filled,
                    iconTint = theme.white,
                    bgDrawable = theme.gradientCircleDrawable(),
                    sizeDp = 74f,
                    iconSizeDp = 32f
                ) {
                    onRecordButtonTapped()
                }.apply {
                    layoutParams = FrameLayout.LayoutParams(dp(74f), dp(74f), Gravity.CENTER)
                    theme.applyCardElevation(this, 6f)
                }
                micWrap.addView(outerHalo)
                micWrap.addView(recordBtn)
                controls.addView(micWrap)

                controls.addView(UiKit.vSpace(this, 10f))
                controls.addView(TextView(this).apply {
                    text = str.tapToRecord
                    setTextColor(theme.textSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                })
                controls.addView(UiKit.vSpace(this, 16f))
                controls.addView(
                    UiKit.createSecondaryButton(
                        context = this,
                        theme = theme,
                        label = str.importAudioBtn,
                        iconRes = R.drawable.ic_upload,
                        tintColor = theme.accentPrimary,
                        heightDp = 44f
                    ) {
                        launchAudioImport()
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    }
                )
            }

            VoiceRecorder.State.RECORDING, VoiceRecorder.State.PAUSED -> {
                val isPaused = recorder.state == VoiceRecorder.State.PAUSED
                statusView.text = if (isPaused) str.statusPaused else str.statusRecording
                statusView.setTextColor(if (isPaused) theme.amber else theme.error)
                statusView.background = theme.badgeDrawable(
                    this,
                    if (isPaused) theme.amberSoft else theme.errorSoft,
                    12f
                )
                wf?.configureColors(if (isPaused) theme.amber else theme.error, theme.border)

                val btnRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }

                val cancelCol = buildLabeledCircleControl(
                    iconRes = R.drawable.ic_close,
                    label = str.cancel,
                    iconTint = theme.error,
                    bg = theme.circleDrawable(theme.errorSoft, theme.rippleLight),
                    sizeDp = 52f
                ) {
                    recorder.cancel()
                    timerTextView?.text = "00:00"
                    waveformView?.resetLive()
                    renderHeroHeader()
                    refreshRecorderUiState()
                    mainHandler.post(idleBreathRunnable)
                }

                val centerWrap = FrameLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(92f), dp(92f))
                }
                val pulse = View(this).apply {
                    background = theme.circleDrawable(
                        if (isPaused) theme.amberSoft else theme.errorSoft,
                        Color.TRANSPARENT
                    )
                    layoutParams = FrameLayout.LayoutParams(dp(88f), dp(88f), Gravity.CENTER)
                }
                pulseRingView = pulse
                val centerBtn = UiKit.createCircleIconButton(
                    context = this,
                    iconRes = if (isPaused) R.drawable.ic_mic_filled else R.drawable.ic_pause,
                    iconTint = theme.white,
                    bgDrawable = theme.circleDrawable(if (isPaused) theme.amber else theme.error),
                    sizeDp = 70f,
                    iconSizeDp = 28f
                ) {
                    if (isPaused) recorder.resume() else recorder.pause()
                    renderHeroHeader()
                    refreshRecorderUiState()
                }.apply {
                    layoutParams = FrameLayout.LayoutParams(dp(70f), dp(70f), Gravity.CENTER)
                    theme.applyCardElevation(this, 6f)
                }
                centerWrap.addView(pulse)
                centerWrap.addView(centerBtn)

                val centerCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    addView(centerWrap)
                    addView(TextView(this@ActividadPrincipal).apply {
                        text = if (isPaused) str.resume else str.pause
                        setTextColor(theme.textSecondary)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    })
                }

                val finishCol = buildLabeledCircleControl(
                    iconRes = R.drawable.ic_check,
                    label = str.done,
                    iconTint = theme.white,
                    bg = theme.gradientCircleDrawable(),
                    sizeDp = 52f
                ) {
                    finishAndSaveRecording()
                }

                btnRow.addView(cancelCol)
                btnRow.addView(UiKit.hSpace(this, 22f))
                btnRow.addView(centerCol)
                btnRow.addView(UiKit.hSpace(this, 22f))
                btnRow.addView(finishCol)
                controls.addView(btnRow)

                if (!isPaused) startPulseAnimation(pulse)
            }
        }
    }

    private fun buildLabeledCircleControl(
        iconRes: Int,
        label: String,
        iconTint: Int,
        bg: android.graphics.drawable.Drawable,
        sizeDp: Float,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(
                UiKit.createCircleIconButton(
                    context = this@ActividadPrincipal,
                    iconRes = iconRes,
                    iconTint = iconTint,
                    bgDrawable = bg,
                    sizeDp = sizeDp,
                    iconSizeDp = 22f,
                    onClick = onClick
                )
            )
            addView(UiKit.vSpace(this@ActividadPrincipal, 6f))
            addView(TextView(this@ActividadPrincipal).apply {
                text = label
                setTextColor(theme.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            })
        }
    }

    private fun startPulseAnimation(target: View) {
        stopPulseAnimation()
        val sx = ObjectAnimator.ofFloat(target, View.SCALE_X, 0.92f, 1.15f, 0.92f).apply {
            repeatCount = ObjectAnimator.INFINITE
            duration = 1250L
        }
        val sy = ObjectAnimator.ofFloat(target, View.SCALE_Y, 0.92f, 1.15f, 0.92f).apply {
            repeatCount = ObjectAnimator.INFINITE
            duration = 1250L
        }
        val alpha = ObjectAnimator.ofFloat(target, View.ALPHA, 0.95f, 0.3f, 0.95f).apply {
            repeatCount = ObjectAnimator.INFINITE
            duration = 1250L
        }
        pulseAnim = AnimatorSet().apply {
            playTogether(sx, sy, alpha)
            start()
        }
    }

    private fun stopPulseAnimation() {
        pulseAnim?.cancel()
        pulseAnim = null
        pulseRingView = null
    }

    private fun onRecordButtonTapped() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_RECORD_AUDIO)
            return
        }
        startRecordingNow()
    }

    private fun startRecordingNow() {
        mainHandler.removeCallbacks(idleBreathRunnable)
        val file = repository.newAudioFile()
        waveformView?.resetLive()
        val started = recorder.start(file) { elapsedMs, amplitude ->
            timerTextView?.text = NoteRepository.formatDuration(elapsedMs)
            waveformView?.pushLiveAmplitude(amplitude)
        }
        if (!started) {
            Toast.makeText(this, str.toastMicFailed, Toast.LENGTH_SHORT).show()
            mainHandler.post(idleBreathRunnable)
            return
        }
        renderHeroHeader()
        refreshRecorderUiState()
    }

    private fun finishAndSaveRecording() {
        val result = recorder.stopAndSave()
        timerTextView?.text = "00:00"
        waveformView?.resetLive()

        if (result == null) {
            Toast.makeText(this, str.toastTooShort, Toast.LENGTH_SHORT).show()
            renderHeroHeader()
            refreshRecorderUiState()
            mainHandler.post(idleBreathRunnable)
            return
        }

        val timeTitle = SimpleDateFormat("'${str.defaultNotePrefix}' HH:mm", str.locale).format(Date())
        val note = RecordingNote(
            id = UUID.randomUUID().toString(),
            title = timeTitle,
            audioPath = result.file.absolutePath,
            createdAt = System.currentTimeMillis(),
            durationMs = result.durationMs,
            category = "general",
            waveformPeaks = result.peaks
        )
        repository.upsert(note)

        val hasAnyKey = settings.groqApiKey.isNotBlank() || settings.geminiApiKey.isNotBlank()
        if (settings.autoProcessAfterRecord && hasAnyKey) {
            runAutoAiForNote(note)
        } else {
            renderAll(animateContent = false)
            openNoteDetail(note.id)
        }
    }

    private fun runAutoAiForNote(note: RecordingNote) {
        isProcessingAi = true
        processingStatusText = str.stageSending
        renderAll(animateContent = false)

        val snapSettings = settings
        val snapStrings = str
        executor.execute {
            try {
                val out = AiClient.processRecording(
                    audioFile = File(note.audioPath),
                    settings = snapSettings,
                    strings = snapStrings,
                    onStage = { stage ->
                        mainHandler.post {
                            processingStatusText = stage
                            if (!isFinishing) renderHeroHeader()
                        }
                    }
                )
                val updated = note.copy(
                    title = out.summary.title.ifBlank { note.title },
                    category = out.summary.category,
                    transcript = out.transcript,
                    summary = out.summary.summary,
                    keyPoints = out.summary.keyPoints,
                    actionItems = out.summary.actionItems.map { ActionItem(it, false) },
                    transcriptionEngineUsed = out.engineUsed,
                    summaryStyleUsed = snapSettings.summaryStyle.id
                )
                repository.upsert(updated)
                mainHandler.post {
                    isProcessingAi = false
                    processingStatusText = ""
                    if (!isFinishing) {
                        renderAll(animateContent = false)
                        openNoteDetail(updated.id)
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    isProcessingAi = false
                    processingStatusText = ""
                    if (!isFinishing) {
                        renderAll(animateContent = false)
                        showErrorDialog(e.message ?: snapStrings.toastAiErrorFallback) {
                            openNoteDetail(note.id)
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // TAB 2: HISTORY
    // -------------------------------------------------------------------------

    private fun buildHistoryTab(): View {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14f), 0, 0)
        }

        val searchBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = theme.surfaceBoxDrawable(this@ActividadPrincipal, 14f)
            setPadding(dp(14f), dp(4f), dp(10f), dp(4f))
            minimumHeight = dp(46f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(16f)
                marginEnd = dp(16f)
            }
        }
        searchBox.addView(ImageView(this).apply {
            setImageDrawable(ThemeTokens.tintedIcon(this@ActividadPrincipal, R.drawable.ic_search, theme.textSecondary))
            layoutParams = LinearLayout.LayoutParams(dp(18f), dp(18f)).apply { marginEnd = dp(10f) }
        })

        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(6f), dp(16f), floatingBottomClearance())
        }

        val searchInput = android.widget.EditText(this).apply {
            hint = str.searchHint
            setText(searchQuery)
            setTextColor(theme.textPrimary)
            setHintTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = null
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val clearBtn = ImageView(this).apply {
            setImageDrawable(ThemeTokens.tintedIcon(this@ActividadPrincipal, R.drawable.ic_close, theme.textSecondary))
            visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
            setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
            layoutParams = LinearLayout.LayoutParams(dp(28f), dp(28f))
            setOnClickListener { searchInput.setText("") }
        }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty()
                clearBtn.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
                populateHistoryCards(listContainer)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        searchBox.addView(searchInput)
        searchBox.addView(clearBtn)
        wrapper.addView(searchBox)
        wrapper.addView(UiKit.vSpace(this, 12f))

        val catScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            setPadding(dp(16f), 0, dp(16f), 0)
        }
        val catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        AppStrings.FILTER_CATEGORY_IDS.forEachIndexed { idx, catId ->
            if (idx > 0) catRow.addView(UiKit.hSpace(this, 8f))
            catRow.addView(
                UiKit.createPill(this, theme, str.categoryDisplay(catId), selectedCategory == catId) {
                    selectedCategory = catId
                    renderCurrentTab(animate = false)
                }.apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(13f), dp(7f), dp(13f), dp(7f))
                }
            )
        }
        catScroll.addView(catRow)
        wrapper.addView(catScroll)
        wrapper.addView(UiKit.vSpace(this, 10f))

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        populateHistoryCards(listContainer)
        scroll.addView(listContainer)
        wrapper.addView(scroll)

        return wrapper
    }

    private fun populateHistoryCards(container: LinearLayout) {
        container.removeAllViews()
        val all = repository.getAll()

        if (searchQuery.isBlank() && selectedCategory == "all" && all.isNotEmpty()) {
            val statsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val totalDuration = all.sumOf { it.durationMs }
            statsRow.addView(
                buildMetricMiniCard(
                    value = all.size.toString(),
                    label = str.metricTotalNotes,
                    badgeColor = theme.accentSoft,
                    accentColor = theme.accentPrimary,
                    iconRes = R.drawable.ic_mic
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            statsRow.addView(UiKit.hSpace(this, 10f))
            statsRow.addView(
                buildMetricMiniCard(
                    value = NoteRepository.formatDuration(totalDuration),
                    label = str.metricTotalDuration,
                    badgeColor = theme.amberSoft,
                    accentColor = theme.amber,
                    iconRes = R.drawable.ic_clock
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            container.addView(statsRow)
            container.addView(UiKit.vSpace(this, 12f))
        }

        val q = searchQuery.trim().lowercase(Locale.getDefault())
        val filtered = all.filter { note ->
            val normCat = AppStrings.normalizeCategory(note.category)
            val catOk = when (selectedCategory) {
                "all" -> true
                "favorites" -> note.isFavorite
                else -> normCat == selectedCategory
            }
            val queryOk = if (q.isEmpty()) true else {
                note.title.lowercase(Locale.getDefault()).contains(q) ||
                    note.summary.lowercase(Locale.getDefault()).contains(q) ||
                    note.transcript.lowercase(Locale.getDefault()).contains(q) ||
                    note.keyPoints.any { it.lowercase(Locale.getDefault()).contains(q) } ||
                    note.actionItems.any { it.text.lowercase(Locale.getDefault()).contains(q) }
            }
            catOk && queryOk
        }

        if (filtered.isEmpty()) {
            val emptyCard = UiKit.createCard(this, theme, paddingH = 22f, paddingV = 28f)
            emptyCard.gravity = Gravity.CENTER_HORIZONTAL
            emptyCard.addView(ImageView(this).apply {
                setImageDrawable(ThemeTokens.tintedIcon(this@ActividadPrincipal, R.drawable.ic_mic, theme.textSecondary))
                alpha = 0.55f
                layoutParams = LinearLayout.LayoutParams(dp(36f), dp(36f))
            })
            emptyCard.addView(UiKit.vSpace(this, 10f))
            emptyCard.addView(TextView(this).apply {
                text = if (all.isEmpty()) str.emptyHistoryTitle else str.emptySearchTitle
                setTextColor(theme.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            emptyCard.addView(UiKit.vSpace(this, 4f))
            emptyCard.addView(TextView(this).apply {
                text = if (all.isEmpty()) str.emptyHistoryBody else str.emptySearchBody
                setTextColor(theme.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
            })
            if (all.isEmpty()) {
                emptyCard.addView(UiKit.vSpace(this, 16f))
                emptyCard.addView(UiKit.createPrimaryButton(this, theme, str.startRecordingBtn, R.drawable.ic_mic, 46f) {
                    switchTab(Tab.RECORD)
                })
            }
            container.addView(emptyCard)
            return
        }

        filtered.forEachIndexed { idx, note ->
            if (idx > 0) container.addView(UiKit.vSpace(this, 12f))
            container.addView(buildNoteCard(note))
        }
    }

    private fun buildMetricMiniCard(
        value: String,
        label: String,
        badgeColor: Int,
        accentColor: Int,
        iconRes: Int
    ): LinearLayout {
        val card = UiKit.createCard(this, theme, paddingH = 14f, paddingV = 12f, radiusDp = 16f)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iconBox = FrameLayout(this).apply {
            background = theme.badgeDrawable(this@ActividadPrincipal, badgeColor, 10f)
            layoutParams = LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginEnd = dp(10f) }
            addView(ImageView(this@ActividadPrincipal).apply {
                setImageDrawable(ThemeTokens.tintedIcon(this@ActividadPrincipal, iconRes, accentColor))
                layoutParams = FrameLayout.LayoutParams(dp(17f), dp(17f), Gravity.CENTER)
            })
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = value
            setTextColor(theme.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        col.addView(TextView(this).apply {
            text = label
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        })
        row.addView(iconBox)
        row.addView(col)
        card.addView(row)
        return card
    }

    private fun buildNoteCard(note: RecordingNote): LinearLayout {
        val card = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 15f, radiusDp = 18f, clickable = true)

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(
            UiKit.createBadge(this, theme, str.categoryDisplay(note.category), theme.surfaceFill, theme.textSecondary)
        )
        topRow.addView(UiKit.hSpace(this, 6f))
        if (note.hasAiSummary) {
            topRow.addView(
                UiKit.createBadge(this, theme, str.badgeAiSummary, theme.amberSoft, theme.amber, R.drawable.ic_sparkle)
            )
        } else if (note.hasTranscript) {
            topRow.addView(
                UiKit.createBadge(this, theme, str.badgeTranscript, theme.accentSoft, theme.accentPrimary)
            )
        } else {
            topRow.addView(
                UiKit.createBadge(this, theme, str.badgeAudio, theme.surfaceFill, theme.textSecondary)
            )
        }

        topRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })

        val starBtn = ImageView(this).apply {
            val icon = if (note.isFavorite) R.drawable.ic_star else R.drawable.ic_star_outline
            val tint = if (note.isFavorite) theme.amber else theme.textSecondary
            setImageDrawable(ThemeTokens.tintedIcon(this@ActividadPrincipal, icon, tint))
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            layoutParams = LinearLayout.LayoutParams(dp(28f), dp(28f))
            setOnClickListener {
                repository.upsert(note.copy(isFavorite = !note.isFavorite))
                renderCurrentTab(animate = false)
            }
        }
        topRow.addView(starBtn)
        card.addView(topRow)
        card.addView(UiKit.vSpace(this, 9f))

        card.addView(TextView(this).apply {
            text = note.title
            setTextColor(theme.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })

        val snippet = note.summary.ifBlank { note.transcript }
        if (snippet.isNotBlank()) {
            card.addView(UiKit.vSpace(this, 5f))
            card.addView(TextView(this).apply {
                text = snippet
                setTextColor(theme.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(dp(2.5f).toFloat(), 1f)
            })
        }

        card.addView(UiKit.vSpace(this, 12f))

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        bottomRow.addView(ImageView(this).apply {
            setImageDrawable(ThemeTokens.tintedIcon(this@ActividadPrincipal, R.drawable.ic_clock, theme.textSecondary))
            layoutParams = LinearLayout.LayoutParams(dp(13f), dp(13f)).apply { marginEnd = dp(4f) }
        })
        bottomRow.addView(TextView(this).apply {
            text = "${NoteRepository.formatDuration(note.durationMs)}  ·  ${NoteRepository.formatDate(note.createdAt, str)}"
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        if (note.actionItems.isNotEmpty()) {
            val doneCount = note.actionItems.count { it.done }
            bottomRow.addView(
                UiKit.createBadge(
                    this,
                    theme,
                    str.tasksProgress(doneCount, note.actionItems.size),
                    theme.accentSoft,
                    theme.accentPrimary
                )
            )
            bottomRow.addView(UiKit.hSpace(this, 8f))
        }

        bottomRow.addView(
            UiKit.createCircleIconButton(
                context = this,
                iconRes = R.drawable.ic_play,
                iconTint = theme.white,
                bgDrawable = theme.gradientCircleDrawable(),
                sizeDp = 34f,
                iconSizeDp = 15f
            ) {
                openNoteDetail(note.id)
            }
        )

        card.addView(bottomRow)
        card.setOnClickListener { openNoteDetail(note.id) }
        return card
    }

    // -------------------------------------------------------------------------
    // TAB 3: SETTINGS (Language, Theme, 2-Col Accents, Groq & Latest Gemini)
    // -------------------------------------------------------------------------

    private fun buildSettingsTab(): View {
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(16f), dp(16f), floatingBottomClearance())
        }

        // 1. Appearance & App Language Card
        val lookCard = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 16f)
        lookCard.addView(UiKit.createSectionHeader(this, theme, str.sectionAppearance))
        lookCard.addView(UiKit.vSpace(this, 12f))

        // App Language selector: Auto | English | Русский
        lookCard.addView(TextView(this).apply {
            text = str.labelAppLanguage
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        })
        lookCard.addView(UiKit.vSpace(this, 8f))

        val appLangRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        AppLanguage.values().forEachIndexed { idx, lang ->
            if (idx > 0) appLangRow.addView(UiKit.hSpace(this, 8f))
            appLangRow.addView(
                buildSingleLineSegmentTile(str.appLanguageLabel(lang), settings.appLanguage == lang) {
                    persistSettingsDraftIfActive()
                    settings = settings.copy(appLanguage = lang)
                    settingsStore.save(settings)
                    renderAll(animateContent = false)
                }
            )
        }
        lookCard.addView(appLangRow)
        lookCard.addView(UiKit.vSpace(this, 16f))

        // Theme selector: Light | Dark | System (guaranteed single-line, no ugly wrap!)
        lookCard.addView(TextView(this).apply {
            text = str.labelTheme
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        })
        lookCard.addView(UiKit.vSpace(this, 8f))

        val themeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        ThemeMode.values().forEachIndexed { idx, mode ->
            if (idx > 0) themeRow.addView(UiKit.hSpace(this, 8f))
            themeRow.addView(
                buildSingleLineSegmentTile(str.themeModeLabel(mode), settings.themeMode == mode) {
                    persistSettingsDraftIfActive()
                    settings = settings.copy(themeMode = mode)
                    settingsStore.save(settings)
                    renderAll(animateContent = false)
                }
            )
        }
        lookCard.addView(themeRow)
        lookCard.addView(UiKit.vSpace(this, 16f))

        // Accent color swatches: spacious 2-column x 3-row grid (borderless, zero truncation!)
        lookCard.addView(TextView(this).apply {
            text = str.labelAccent
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        })
        lookCard.addView(UiKit.vSpace(this, 10f))

        val palettes = AccentPalettes.ALL
        for (rowIdx in 0..2) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (colIdx in 0..1) {
                val p = palettes[rowIdx * 2 + colIdx]
                if (colIdx > 0) row.addView(UiKit.hSpace(this, 10f))
                val selected = settings.accentId == p.id
                val swatchTile = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = if (selected) {
                        theme.badgeDrawable(
                            this@ActividadPrincipal,
                            ThemeTokens.withAlpha(p.startColor, if (theme.isDark) 0x3A else 0x20),
                            13f
                        )
                    } else {
                        theme.surfaceBoxDrawable(this@ActividadPrincipal, 13f)
                    }
                    setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        persistSettingsDraftIfActive()
                        settings = settings.copy(accentId = p.id)
                        settingsStore.save(settings)
                        renderAll(animateContent = false)
                    }
                }
                val dot = FrameLayout(this).apply {
                    background = theme.gradientCircleDrawable(p.startColor, p.endColor)
                    layoutParams = LinearLayout.LayoutParams(dp(24f), dp(24f)).apply { marginEnd = dp(10f) }
                    if (selected) {
                        addView(ImageView(this@ActividadPrincipal).apply {
                            setImageDrawable(ThemeTokens.tintedIcon(this@ActividadPrincipal, R.drawable.ic_check, Color.WHITE))
                            layoutParams = FrameLayout.LayoutParams(dp(14f), dp(14f), Gravity.CENTER)
                        })
                    }
                }
                swatchTile.addView(dot)
                swatchTile.addView(TextView(this).apply {
                    text = str.accentName(p.id)
                    setTextColor(theme.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    typeface = Typeface.create("sans-serif-medium", if (selected) Typeface.BOLD else Typeface.NORMAL)
                    setSingleLine(true)
                    ellipsize = TextUtils.TruncateAt.END
                })
                row.addView(swatchTile)
            }
            lookCard.addView(row)
            if (rowIdx < 2) lookCard.addView(UiKit.vSpace(this, 8f))
        }
        body.addView(lookCard)
        body.addView(UiKit.vSpace(this, 14f))

        // 2. Groq Whisper API Card
        val groqCard = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 16f)
        groqCard.addView(UiKit.createSectionHeader(this, theme, "Groq API · Whisper"))
        groqCard.addView(UiKit.vSpace(this, 4f))
        groqCard.addView(TextView(this).apply {
            text = str.groqCardSubtitle
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        })
        groqCard.addView(UiKit.vSpace(this, 12f))

        val groqInput = UiKit.createInputField(
            context = this,
            theme = theme,
            hintText = "gsk_…",
            leadingIconRes = R.drawable.ic_key,
            initialValue = settings.groqApiKey,
            isSecret = true,
            showLabel = str.show,
            hideLabel = str.hide
        )
        activeGroqKeyInput = groqInput.editText
        groqCard.addView(groqInput.root)
        groqCard.addView(UiKit.vSpace(this, 10f))

        groqCard.addView(UiKit.createSecondaryButton(this, theme, str.testGroqBtn, R.drawable.ic_check, theme.accentPrimary, 42f) {
            val key = groqInput.editText.text.toString().trim()
            val snapStrings = str
            groqInput.helperText.visibility = View.VISIBLE
            groqInput.helperText.setTextColor(theme.textSecondary)
            groqInput.helperText.text = snapStrings.testingGroq
            groqInput.box.background = theme.surfaceBoxDrawable(this, 12f, isError = false)
            executor.execute {
                try {
                    val okMsg = AiClient.testGroqKey(key, snapStrings)
                    mainHandler.post {
                        groqInput.helperText.setTextColor(theme.accentPrimary)
                        groqInput.helperText.text = "✓ $okMsg"
                    }
                } catch (e: Exception) {
                    mainHandler.post {
                        groqInput.box.background = theme.surfaceBoxDrawable(this, 12f, isError = true)
                        groqInput.helperText.setTextColor(theme.error)
                        groqInput.helperText.text = e.message ?: "Error"
                    }
                }
            }
        })
        body.addView(groqCard)
        body.addView(UiKit.vSpace(this, 14f))

        // 3. Google Gemini API Card (Latest models + Live Fetch + Custom ID)
        val geminiCard = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 16f)
        geminiCard.addView(UiKit.createSectionHeader(this, theme, "Google Gemini API"))
        geminiCard.addView(UiKit.vSpace(this, 4f))
        geminiCard.addView(TextView(this).apply {
            text = str.geminiCardSubtitle
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        })
        geminiCard.addView(UiKit.vSpace(this, 12f))

        val geminiInput = UiKit.createInputField(
            context = this,
            theme = theme,
            hintText = "AIza…",
            leadingIconRes = R.drawable.ic_sparkle,
            initialValue = settings.geminiApiKey,
            isSecret = true,
            showLabel = str.show,
            hideLabel = str.hide
        )
        activeGeminiKeyInput = geminiInput.editText
        geminiCard.addView(geminiInput.root)
        geminiCard.addView(UiKit.vSpace(this, 12f))

        val modelHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        modelHeaderRow.addView(TextView(this).apply {
            text = str.labelGeminiModel
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        val customModelInput = UiKit.createInputField(
            context = this,
            theme = theme,
            hintText = str.customModelHint,
            leadingIconRes = R.drawable.ic_edit,
            initialValue = settings.geminiModel,
            isSecret = false
        )
        activeCustomModelInput = customModelInput.editText

        modelHeaderRow.addView(TextView(this).apply {
            text = str.fetchModelsBtn
            setTextColor(theme.accentPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(8f), dp(4f), 0, dp(4f))
            setOnClickListener {
                persistSettingsDraftIfActive()
                val key = geminiInput.editText.text.toString().trim()
                val snapStrings = str
                geminiInput.helperText.visibility = View.VISIBLE
                geminiInput.helperText.setTextColor(theme.textSecondary)
                geminiInput.helperText.text = snapStrings.fetchingModels
                geminiInput.box.background = theme.surfaceBoxDrawable(this@ActividadPrincipal, 12f, isError = false)
                executor.execute {
                    try {
                        val fetched = AiClient.fetchGeminiModels(key, snapStrings)
                        mainHandler.post {
                            if (fetched.isNotEmpty()) {
                                availableGeminiModels = (fetched + GeminiModels.DEFAULT_LIST).distinct()
                                val currentEntered = customModelInput.editText.text.toString().trim()
                                val resolvedModel = if (currentEntered in fetched) {
                                    currentEntered
                                } else {
                                    fetched.firstOrNull { it == "gemini-helium" }
                                        ?: fetched.firstOrNull { it.contains("flash-lite", ignoreCase = true) }
                                        ?: fetched.firstOrNull { it.contains("flash", ignoreCase = true) }
                                        ?: fetched.first()
                                }
                                settings = settings.copy(
                                    groqApiKey = groqInput.editText.text.toString().trim(),
                                    geminiApiKey = key,
                                    geminiModel = resolvedModel
                                )
                                settingsStore.save(settings)
                                Toast.makeText(this@ActividadPrincipal, snapStrings.fetchedModelsOk(fetched.size), Toast.LENGTH_SHORT).show()
                                renderCurrentTab(animate = false)
                            } else {
                                geminiInput.helperText.setTextColor(theme.textSecondary)
                                geminiInput.helperText.text = snapStrings.fetchedModelsOk(0)
                            }
                        }
                    } catch (e: Exception) {
                        mainHandler.post {
                            geminiInput.box.background = theme.surfaceBoxDrawable(this@ActividadPrincipal, 12f, isError = true)
                            geminiInput.helperText.setTextColor(theme.error)
                            geminiInput.helperText.text = e.message ?: "Error"
                        }
                    }
                }
            }
        })
        geminiCard.addView(modelHeaderRow)
        geminiCard.addView(UiKit.vSpace(this, 8f))

        val displayModels = (availableGeminiModels + settings.geminiModel).filter { it.isNotBlank() }.distinct()
        val modelScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val modelRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        displayModels.forEachIndexed { idx, m ->
            if (idx > 0) modelRow.addView(UiKit.hSpace(this, 8f))
            modelRow.addView(UiKit.createPill(this, theme, m, settings.geminiModel == m) {
                settings = settings.copy(
                    groqApiKey = groqInput.editText.text.toString().trim(),
                    geminiApiKey = geminiInput.editText.text.toString().trim(),
                    geminiModel = m
                )
                settingsStore.save(settings)
                renderCurrentTab(animate = false)
            })
        }
        modelScroll.addView(modelRow)
        geminiCard.addView(modelScroll)
        geminiCard.addView(UiKit.vSpace(this, 10f))
        geminiCard.addView(customModelInput.root)
        geminiCard.addView(UiKit.vSpace(this, 10f))

        geminiCard.addView(UiKit.createSecondaryButton(this, theme, str.testGeminiBtn, R.drawable.ic_check, theme.accentPrimary, 42f) {
            val key = geminiInput.editText.text.toString().trim()
            val modelId = customModelInput.editText.text.toString().trim().ifBlank { settings.geminiModel }
            val snapStrings = str
            geminiInput.helperText.visibility = View.VISIBLE
            geminiInput.helperText.setTextColor(theme.textSecondary)
            geminiInput.helperText.text = snapStrings.testingGemini
            geminiInput.box.background = theme.surfaceBoxDrawable(this, 12f, isError = false)
            executor.execute {
                try {
                    val okMsg = AiClient.testGeminiKey(key, modelId, snapStrings)
                    mainHandler.post {
                        geminiInput.helperText.setTextColor(theme.accentPrimary)
                        geminiInput.helperText.text = "✓ $okMsg"
                    }
                } catch (e: Exception) {
                    mainHandler.post {
                        geminiInput.box.background = theme.surfaceBoxDrawable(this, 12f, isError = true)
                        geminiInput.helperText.setTextColor(theme.error)
                        geminiInput.helperText.text = e.message ?: "Error"
                    }
                }
            }
        })
        body.addView(geminiCard)
        body.addView(UiKit.vSpace(this, 14f))

        // 4. AI Pipeline Behavior Card
        val aiCard = UiKit.createCard(this, theme, paddingH = 16f, paddingV = 16f)
        aiCard.addView(UiKit.createSectionHeader(this, theme, str.sectionAiPipeline))
        aiCard.addView(UiKit.vSpace(this, 12f))

        aiCard.addView(TextView(this).apply {
            text = str.labelEngine
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        })
        aiCard.addView(UiKit.vSpace(this, 8f))

        val engRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        TranscriptionEngine.values().forEachIndexed { idx, eng ->
            if (idx > 0) engRow.addView(UiKit.hSpace(this, 8f))
            engRow.addView(
                buildSingleLineSegmentTile(str.engineLabel(eng), settings.transcriptionEngine == eng) {
                    settings = settings.copy(
                        groqApiKey = groqInput.editText.text.toString().trim(),
                        geminiApiKey = geminiInput.editText.text.toString().trim(),
                        geminiModel = customModelInput.editText.text.toString().trim().ifBlank { settings.geminiModel },
                        transcriptionEngine = eng
                    )
                    settingsStore.save(settings)
                    renderCurrentTab(animate = false)
                }
            )
        }
        aiCard.addView(engRow)
        aiCard.addView(UiKit.vSpace(this, 14f))

        aiCard.addView(TextView(this).apply {
            text = str.labelSpeechLang
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        })
        aiCard.addView(UiKit.vSpace(this, 8f))

        val langs = listOf("auto" to str.speechLangAuto, "en" to "English", "ru" to "Русский")
        val langRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        langs.forEachIndexed { idx, (code, label) ->
            if (idx > 0) langRow.addView(UiKit.hSpace(this, 8f))
            langRow.addView(
                buildSingleLineSegmentTile(label, settings.languageCode == code) {
                    settings = settings.copy(
                        groqApiKey = groqInput.editText.text.toString().trim(),
                        geminiApiKey = geminiInput.editText.text.toString().trim(),
                        geminiModel = customModelInput.editText.text.toString().trim().ifBlank { settings.geminiModel },
                        languageCode = code
                    )
                    settingsStore.save(settings)
                    renderCurrentTab(animate = false)
                }
            )
        }
        aiCard.addView(langRow)
        aiCard.addView(UiKit.vSpace(this, 16f))

        val autoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val autoTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        autoTextCol.addView(TextView(this).apply {
            text = str.labelAutoProcess
            setTextColor(theme.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        autoTextCol.addView(TextView(this).apply {
            text = str.subtitleAutoProcess
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        })
        val autoSwitch = Switch(this).apply {
            isChecked = settings.autoProcessAfterRecord
            setOnCheckedChangeListener { _, checked ->
                settings = settings.copy(autoProcessAfterRecord = checked)
                settingsStore.save(settings)
            }
        }
        autoRow.addView(autoTextCol)
        autoRow.addView(autoSwitch)
        aiCard.addView(autoRow)
        body.addView(aiCard)
        body.addView(UiKit.vSpace(this, 18f))

        body.addView(UiKit.createPrimaryButton(this, theme, str.saveSettingsBtn, R.drawable.ic_check) {
            val enteredModel = customModelInput.editText.text.toString().trim().ifBlank { GeminiModels.DEFAULT }
            settings = settings.copy(
                groqApiKey = groqInput.editText.text.toString().trim(),
                geminiApiKey = geminiInput.editText.text.toString().trim(),
                geminiModel = enteredModel
            )
            settingsStore.save(settings)
            Toast.makeText(this, str.toastSavedSettings, Toast.LENGTH_SHORT).show()
            renderHeroHeader()
        })

        body.addView(UiKit.vSpace(this, 10f))
        body.addView(TextView(this).apply {
            text = str.keysStoredLocally
            setTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            gravity = Gravity.CENTER
        })

        scroll.addView(body)
        return scroll
    }

    private fun buildSingleLineSegmentTile(label: String, active: Boolean, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(if (active) theme.white else theme.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", if (active) Typeface.BOLD else Typeface.NORMAL)
            background = theme.pillDrawable(this@ActividadPrincipal, active, 13f)
            setPadding(dp(6f), dp(11f), dp(6f), dp(11f))
            setSingleLine(true)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setAutoSizeTextTypeUniformWithConfiguration(10, 13, 1, TypedValue.COMPLEX_UNIT_SP)
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    // -------------------------------------------------------------------------
    // FLOATING GLASS PILL NAVBAR (Icon-only, 3 items: History | Mic CTA | Settings)
    // -------------------------------------------------------------------------

    private fun renderFloatingNav() {
        floatingNavHost.removeAllViews()
        val hostLp = (floatingNavHost.layoutParams as FrameLayout.LayoutParams).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = bottomInsetPx + dp(14f)
            marginStart = dp(20f)
            marginEnd = dp(20f)
        }
        floatingNavHost.layoutParams = hostLp

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = theme.floatingPillDrawable(this@ActividadPrincipal)
            setPadding(dp(10f), dp(7f), dp(10f), dp(7f))
            clipChildren = false
            clipToPadding = false
            theme.applyFloatingElevation(this, 12f)
        }

        // Left: History (outline inactive / filled + white plate when active)
        pill.addView(
            buildFloatingSideItem(
                active = currentTab == Tab.HISTORY,
                outlineIconRes = R.drawable.ic_history,
                filledIconRes = R.drawable.ic_history_filled,
                contentDesc = str.tabHistory
            ) { switchTab(Tab.HISTORY) }
        )

        pill.addView(UiKit.hSpace(this, 18f))

        // Center: Prominent Accent Circle with white Waveform icon
        val micAccentBtn = FrameLayout(this).apply {
            background = theme.gradientCircleDrawable()
            isClickable = true
            isFocusable = true
            contentDescription = str.tabRecord
            layoutParams = LinearLayout.LayoutParams(dp(54f), dp(54f))
            theme.applyCardElevation(this, 6f)
            addView(ImageView(this@ActividadPrincipal).apply {
                setImageDrawable(
                    ThemeTokens.tintedIcon(
                        this@ActividadPrincipal,
                        R.drawable.ic_waveform,
                        theme.white
                    )
                )
                layoutParams = FrameLayout.LayoutParams(dp(24f), dp(24f), Gravity.CENTER)
            })
            setOnClickListener {
                if (currentTab != Tab.RECORD) {
                    switchTab(Tab.RECORD)
                } else if (recorder.state == VoiceRecorder.State.IDLE) {
                    onRecordButtonTapped()
                }
            }
        }
        pill.addView(micAccentBtn)

        pill.addView(UiKit.hSpace(this, 18f))

        // Right: Settings (outline inactive / filled + white plate when active)
        pill.addView(
            buildFloatingSideItem(
                active = currentTab == Tab.SETTINGS,
                outlineIconRes = R.drawable.ic_settings,
                filledIconRes = R.drawable.ic_settings_filled,
                contentDesc = str.tabSettings
            ) { switchTab(Tab.SETTINGS) }
        )

        floatingNavHost.addView(pill)
    }

    private fun buildFloatingSideItem(
        active: Boolean,
        outlineIconRes: Int,
        filledIconRes: Int,
        contentDesc: String,
        onClick: () -> Unit
    ): FrameLayout {
        return FrameLayout(this).apply {
            isClickable = true
            isFocusable = true
            contentDescription = contentDesc
            layoutParams = LinearLayout.LayoutParams(dp(48f), dp(48f))
            background = if (active) {
                theme.circleDrawable(theme.floatingActivePlate, theme.rippleLight)
            } else {
                theme.circleDrawable(Color.TRANSPARENT, theme.rippleLight)
            }
            if (active) {
                theme.applyCardElevation(this, 3f)
            }
            addView(ImageView(this@ActividadPrincipal).apply {
                val res = if (active) filledIconRes else outlineIconRes
                val tint = if (active) theme.floatingActiveIcon else theme.floatingInactiveIcon
                setImageDrawable(ThemeTokens.tintedIcon(this@ActividadPrincipal, res, tint))
                layoutParams = FrameLayout.LayoutParams(dp(22f), dp(22f), Gravity.CENTER)
            })
            setOnClickListener { onClick() }
        }
    }

    private fun persistSettingsDraftIfActive() {
        val groqEd = activeGroqKeyInput
        val geminiEd = activeGeminiKeyInput
        val modelEd = activeCustomModelInput
        if (groqEd == null && geminiEd == null && modelEd == null) return

        val nextGroq = groqEd?.text?.toString()?.trim() ?: settings.groqApiKey
        val nextGemini = geminiEd?.text?.toString()?.trim() ?: settings.geminiApiKey
        val rawModel = modelEd?.text?.toString()?.trim().orEmpty()
        val nextModel = rawModel.ifBlank { settings.geminiModel }

        if (nextGroq != settings.groqApiKey || nextGemini != settings.geminiApiKey || nextModel != settings.geminiModel) {
            settings = settings.copy(
                groqApiKey = nextGroq,
                geminiApiKey = nextGemini,
                geminiModel = nextModel
            )
            settingsStore.save(settings)
        }
    }

    private fun showErrorDialog(message: String, onDismissAction: (() -> Unit)? = null) {
        AlertDialog.Builder(this)
            .setTitle(str.dialogErrorTitle)
            .setMessage(message)
            .setPositiveButton("OK") { _, _ -> onDismissAction?.invoke() }
            .setNeutralButton(str.copyAction) { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(str.appTitle, message))
                Toast.makeText(this, str.copiedErrorToast, Toast.LENGTH_SHORT).show()
                onDismissAction?.invoke()
            }
            .setOnCancelListener { onDismissAction?.invoke() }
            .show()
    }

    private fun switchTab(tab: Tab) {
        if (currentTab == tab) return
        if (recorder.state != VoiceRecorder.State.IDLE && tab != Tab.RECORD) {
            Toast.makeText(this, str.toastFinishRecordFirst, Toast.LENGTH_SHORT).show()
            return
        }
        if (currentTab == Tab.SETTINGS) {
            persistSettingsDraftIfActive()
        }
        currentTab = tab
        renderAll(animateContent = true)
    }

    // -------------------------------------------------------------------------
    // IMPORT AUDIO & NAVIGATION
    // -------------------------------------------------------------------------

    private fun launchAudioImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_IMPORT_AUDIO)
        } catch (_: Exception) {
            Toast.makeText(this, str.toastImportPickerError, Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Framework Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_IMPORT_AUDIO && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val name = resolveDisplayName(uri)
            val snapStrings = str
            executor.execute {
                val imported = repository.importAudioFromUri(uri, name)
                mainHandler.post {
                    if (imported == null) {
                        Toast.makeText(this, snapStrings.toastImportFailed, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, snapStrings.toastImported, Toast.LENGTH_SHORT).show()
                        renderAll(animateContent = false)
                        openNoteDetail(imported.id)
                    }
                }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startRecordingNow()
            } else {
                Toast.makeText(this, str.toastMicPermission, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else str.defaultImportName
            } ?: str.defaultImportName
        } catch (_: Exception) {
            str.defaultImportName
        }
    }

    private fun openNoteDetail(noteId: String) {
        val intent = Intent(this, DetalleNotaActivity::class.java).apply {
            putExtra(DetalleNotaActivity.EXTRA_NOTE_ID, noteId)
        }
        startActivity(intent)
    }

    private fun dp(v: Float): Int = UiKit.dp(this, v)

    companion object {
        private const val REQ_RECORD_AUDIO = 101
        private const val REQ_IMPORT_AUDIO = 102
    }
}
