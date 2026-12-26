package com.ejemplo.hnopls.i18n

import com.ejemplo.hnopls.model.AppLanguage
import com.ejemplo.hnopls.model.SummaryStyle
import com.ejemplo.hnopls.model.ThemeMode
import com.ejemplo.hnopls.model.TranscriptionEngine
import java.util.Locale

class AppStrings(val isRussian: Boolean) {

    val locale: Locale = if (isRussian) Locale.forLanguageTag("ru") else Locale.US

    // App & Tabs
    val appTitle: String get() = "Voice AI"
    val tabRecord: String get() = if (isRussian) "Запись" else "Record"
    val tabHistory: String get() = if (isRussian) "История" else "History"
    val tabSettings: String get() = if (isRussian) "Настройки" else "Settings"

    val screenHistory: String get() = if (isRussian) "История записей" else "Recording History"
    val screenSettings: String get() = if (isRussian) "Настройки" else "Settings"
    val subtitleRecording: String get() = if (isRussian) "Идёт запись аудио…" else "Recording audio…"
    val subtitlePaused: String get() = if (isRussian) "Запись на паузе" else "Recording paused"
    val subtitleSettings: String get() = if (isRussian) "Язык, тема, акцент и ключи Groq / Gemini" else "Language, theme, accent & Groq / Gemini APIs"

    fun subtitleRecordStats(total: Int, summaries: Int): String =
        if (isRussian) "Записей: $total · Конспектов: $summaries" else "Notes: $total · AI summaries: $summaries"

    fun subtitleHistoryStats(total: Int, summaries: Int): String =
        if (isRussian) "Найдено заметок: $total · ИИ-конспектов: $summaries" else "Total notes: $total · AI summaries: $summaries"

    // Setup banner & Record studio
    val connectApiTitle: String get() = if (isRussian) "Подключите Groq или Gemini API" else "Connect Groq or Gemini API"
    val connectApiSubtitle: String get() = if (isRussian) "Чтобы автоматически расшифровывать речь и делать конспекты" else "Enable fast speech transcription and structured AI summaries"
    val setupAction: String get() = if (isRussian) "Настроить" else "Setup"
    val processingFallback: String get() = if (isRussian) "Обработка записи ИИ…" else "Processing recording with AI…"

    val statusReady: String get() = if (isRussian) "Готов к записи" else "Ready to record"
    val statusPaused: String get() = if (isRussian) "Пауза" else "Paused"
    val statusRecording: String get() = if (isRussian) "● Идёт запись" else "● Recording"
    val tapToRecord: String get() = if (isRussian) "Нажмите для начала записи" else "Tap to start recording"
    val importAudioBtn: String get() = if (isRussian) "Импортировать аудиофайл" else "Import audio file"
    val cancel: String get() = if (isRussian) "Отмена" else "Cancel"
    val pause: String get() = if (isRussian) "Пауза" else "Pause"
    val resume: String get() = if (isRussian) "Продолжить" else "Resume"
    val done: String get() = if (isRussian) "Готово" else "Done"
    val save: String get() = if (isRussian) "Сохранить" else "Save"
    val delete: String get() = if (isRussian) "Удалить" else "Delete"
    val show: String get() = if (isRussian) "Показать" else "Show"
    val hide: String get() = if (isRussian) "Скрыть" else "Hide"

    val summaryStyleHeader: String get() = if (isRussian) "Стиль конспекта" else "Summary Style"
    val latestRecordingHeader: String get() = if (isRussian) "Последняя запись" else "Latest Recording"
    val seeAllHistory: String get() = if (isRussian) "Вся история" else "See All"
    val howItWorksTitle: String get() = if (isRussian) "Как это работает" else "How it works"
    val howItWorksBody: String get() = if (isRussian) {
        "1. Нажмите на микрофон или загрузите готовое аудио.\n2. Groq Whisper быстро расшифрует речь в текст.\n3. Gemini соберёт аккуратный конспект с тезисами и задачами."
    } else {
        "1. Tap the microphone or import an existing audio file.\n2. Groq Whisper transcribes your speech in seconds.\n3. Gemini creates a clean summary with key points and action items."
    }

    // History tab
    val searchHint: String get() = if (isRussian) "Поиск заметок и задач…" else "Search notes & tasks…"
    val metricTotalNotes: String get() = if (isRussian) "Всего записей" else "Total notes"
    val metricTotalDuration: String get() = if (isRussian) "Общая длина" else "Total time"
    val emptyHistoryTitle: String get() = if (isRussian) "История пока пуста" else "No recordings yet"
    val emptySearchTitle: String get() = if (isRussian) "Ничего не найдено" else "Nothing found"
    val emptyHistoryBody: String get() = if (isRussian) {
        "Запишите голосовую заметку или импортируйте аудио — она появится здесь."
    } else {
        "Record a voice note or import an audio file and it will appear here."
    }
    val emptySearchBody: String get() = if (isRussian) {
        "Попробуйте изменить поисковый запрос или выбрать другую категорию."
    } else {
        "Try adjusting your search query or selecting another category."
    }
    val startRecordingBtn: String get() = if (isRussian) "Начать запись" else "Start Recording"
    val badgeAiSummary: String get() = if (isRussian) "ИИ конспект" else "AI Summary"
    val badgeTranscript: String get() = if (isRussian) "Текст" else "Transcript"
    val badgeAudio: String get() = if (isRussian) "Аудио" else "Audio"
    fun tasksProgress(done: Int, total: Int): String =
        if (isRussian) "$done/$total задач" else "$done/$total tasks"

    // Settings tab
    val sectionAppearance: String get() = if (isRussian) "Оформление и язык" else "Appearance & Language"
    val labelAppLanguage: String get() = if (isRussian) "Язык приложения" else "App language"
    val labelTheme: String get() = if (isRussian) "Тема интерфейса" else "Theme"
    val labelAccent: String get() = if (isRussian) "Акцентный цвет" else "Accent color"

    val groqCardSubtitle: String get() = if (isRussian) {
        "Молниеносная расшифровка речи через whisper-large-v3-turbo"
    } else {
        "Ultra-fast speech-to-text powered by whisper-large-v3-turbo"
    }
    val testGroqBtn: String get() = if (isRussian) "Проверить ключ Groq" else "Test Groq Key"
    val testingGroq: String get() = if (isRussian) "Проверка подключения к Groq…" else "Checking Groq connection…"

    val geminiCardSubtitle: String get() = if (isRussian) {
        "Умные конспекты, выделение тезисов, задач и прямая расшифровка аудио"
    } else {
        "Structured summaries, key takeaways, action items & direct audio transcription"
    }
    val labelGeminiModel: String get() = if (isRussian) "Модель Gemini" else "Gemini model"
    val customModelHint: String get() = if (isRussian) "Или введите ID модели (напр. gemini-helium)" else "Or enter custom model ID (e.g. gemini-helium)"
    val fetchModelsBtn: String get() = if (isRussian) "Обновить из API" else "Fetch from API"
    val fetchingModels: String get() = if (isRussian) "Загрузка списка моделей…" else "Loading available models…"
    fun fetchedModelsOk(count: Int): String = if (isRussian) "Загружено моделей из API: $count" else "Loaded $count models from API"
    val testGeminiBtn: String get() = if (isRussian) "Проверить ключ Gemini" else "Test Gemini Key"
    val testingGemini: String get() = if (isRussian) "Проверка подключения к Gemini…" else "Checking Gemini connection…"

    val sectionAiPipeline: String get() = if (isRussian) "Расшифровка и ИИ" else "Transcription & AI"
    val labelEngine: String get() = if (isRussian) "Движок расшифровки" else "Transcription engine"
    val labelSpeechLang: String get() = if (isRussian) "Язык распознавания речи" else "Speech language"
    val speechLangAuto: String get() = if (isRussian) "Авто" else "Auto"
    val labelAutoProcess: String get() = if (isRussian) "Авто-конспект после записи" else "Auto-summarize after recording"
    val subtitleAutoProcess: String get() = if (isRussian) {
        "Сразу расшифровывать и собирать конспект после остановки"
    } else {
        "Automatically transcribe and generate notes right after recording"
    }
    val saveSettingsBtn: String get() = if (isRussian) "Сохранить настройки" else "Save Settings"
    val keysStoredLocally: String get() = if (isRussian) {
        "Ключи хранятся только локально на этом устройстве."
    } else {
        "API keys are stored locally on this device only."
    }

    // Detail Activity
    val noteNotFound: String get() = if (isRussian) "Запись не найдена" else "Recording not found"
    val audioNotFound: String get() = if (isRussian) "Аудиофайл не найден" else "Audio file not found"
    val aiWorkingTitle: String get() = if (isRussian) "ИИ обрабатывает запись…" else "AI is processing your note…"
    val aiWorkingFallback: String get() = if (isRussian) "Пожалуйста, подождите несколько секунд" else "Please wait a few seconds"
    val transcribeAndSummarizeBtn: String get() = if (isRussian) "Расшифровать и создать конспект" else "Transcribe & Summarize"
    val tabSummary: String get() = if (isRussian) "Конспект" else "Summary"
    val tabTranscript: String get() = if (isRussian) "Расшифровка" else "Transcript"
    val noSummaryTitle: String get() = if (isRussian) "Конспект ещё не создан" else "No summary yet"
    val noSummaryBody: String get() = if (isRussian) {
        "ИИ проанализирует запись, составит краткое резюме, ключевые тезисы и список задач."
    } else {
        "AI will analyze this note to create an executive summary, key points, and action items."
    }
    val createSummaryBtn: String get() = if (isRussian) "Создать конспект" else "Generate Summary"
    val sectionSummary: String get() = if (isRussian) "Краткое резюме" else "Summary"
    val copyAction: String get() = if (isRussian) "Копировать" else "Copy"
    val copiedSummaryToast: String get() = if (isRussian) "Конспект скопирован" else "Summary copied"
    val copiedTranscriptToast: String get() = if (isRussian) "Расшифровка скопирована" else "Transcript copied"
    fun styleBadge(styleLabel: String): String = if (isRussian) "Стиль: $styleLabel" else "Style: $styleLabel"
    val sectionKeyPoints: String get() = if (isRussian) "Ключевые тезисы" else "Key Points"
    fun sectionTasks(done: Int, total: Int): String =
        if (isRussian) "Задачи и действия ($done/$total)" else "Action Items ($done/$total)"
    val regenerateStyleTitle: String get() = if (isRussian) "Пересобрать конспект в другом стиле" else "Regenerate in another style"
    val noTranscriptTitle: String get() = if (isRussian) "Текст расшифровки отсутствует" else "No transcript yet"
    val noTranscriptBody: String get() = if (isRussian) {
        "Нажмите кнопку выше, чтобы расшифровать аудио через Groq Whisper или Gemini."
    } else {
        "Tap the button above to transcribe this recording via Groq Whisper or Gemini."
    }
    fun wordCount(n: Int): String = if (isRussian) "$n слов" else "$n words"
    val retranscribeBtn: String get() = if (isRussian) "Повторить расшифровку аудио" else "Re-transcribe audio"

    // Dialogs & Toasts
    val dialogRenameTitle: String get() = if (isRussian) "Переименовать запись" else "Rename note"
    val dialogCategoryTitle: String get() = if (isRussian) "Категория записи" else "Note category"
    val dialogEditTranscriptTitle: String get() = if (isRussian) "Редактировать расшифровку" else "Edit transcript"
    val dialogDeleteTitle: String get() = if (isRussian) "Удалить запись?" else "Delete recording?"
    val dialogErrorTitle: String get() = if (isRussian) "Ошибка обработки ИИ" else "AI Processing Error"
    val copiedErrorToast: String get() = if (isRussian) "Текст ошибки скопирован" else "Error details copied"
    val stageFallbackGemini: String get() = if (isRussian) "Переключение на резервный Gemini…" else "Switching to fallback Gemini…"
    val stageFallbackGroq: String get() = if (isRussian) "Переключение на резервный Groq…" else "Switching to fallback Groq…"
    val dialogDeleteBody: String get() = if (isRussian) {
        "Аудиофайл, расшифровка и конспект будут удалены безвозвратно."
    } else {
        "The audio file, transcript, and AI summary will be permanently removed."
    }
    val shareChooserTitle: String get() = if (isRussian) "Поделиться конспектом" else "Share note"
    val toastSavedSettings: String get() = if (isRussian) "Настройки сохранены" else "Settings saved"
    val toastDeleted: String get() = if (isRussian) "Запись удалена" else "Recording deleted"
    val toastMicFailed: String get() = if (isRussian) "Не удалось запустить запись с микрофона" else "Failed to start microphone recording"
    val toastMicPermission: String get() = if (isRussian) "Нужен доступ к микрофону для записи голоса" else "Microphone permission is required to record audio"
    val toastTooShort: String get() = if (isRussian) "Запись слишком короткая" else "Recording is too short"
    val toastFinishRecordFirst: String get() = if (isRussian) "Сначала завершите или отмените текущую запись" else "Finish or cancel the current recording first"
    val toastImportPickerError: String get() = if (isRussian) "Не удалось открыть выбор файла" else "Could not open file picker"
    val toastImportFailed: String get() = if (isRussian) "Не удалось импортировать аудиофайл" else "Failed to import audio file"
    val toastImported: String get() = if (isRussian) "Аудио импортировано" else "Audio imported"
    val toastAiDone: String get() = if (isRussian) "Готово: расшифровка и конспект созданы" else "Done: transcript and summary ready"
    val toastSummaryUpdated: String get() = if (isRussian) "Конспект обновлён" else "Summary updated"
    val toastAiErrorFallback: String get() = if (isRussian) "Ошибка ИИ — запись сохранена" else "AI error — recording was saved"
    val defaultNotePrefix: String get() = if (isRussian) "Запись" else "Note"
    val defaultImportName: String get() = if (isRussian) "Импорт аудио" else "Imported audio"

    // AI Pipeline stages & errors
    val stageSending: String get() = if (isRussian) "Отправка аудио в ИИ…" else "Sending audio to AI…"
    val stagePreparing: String get() = if (isRussian) "Подготовка аудиофайла…" else "Preparing audio file…"
    val stageGroqWhisper: String get() = if (isRussian) "Расшифровка речи через Groq Whisper…" else "Transcribing with Groq Whisper…"
    val stageGeminiAudio: String get() = if (isRussian) "Расшифровка аудио через Gemini…" else "Transcribing audio with Gemini…"
    val stageGeminiSummary: String get() = if (isRussian) "Создание конспекта через Gemini…" else "Generating summary with Gemini…"
    val stageGroqSummary: String get() = if (isRussian) "Создание конспекта через Groq AI…" else "Generating summary with Groq AI…"
    val stageUpdatingGemini: String get() = if (isRussian) "Обновление конспекта через Gemini…" else "Updating summary with Gemini…"
    val stageUpdatingGroq: String get() = if (isRussian) "Обновление конспекта через Groq AI…" else "Updating summary with Groq AI…"
    fun stageStyle(style: SummaryStyle): String =
        if (isRussian) "Создание конспекта (${summaryStyleLabel(style)})…" else "Creating summary (${summaryStyleLabel(style)})…"

    val errNoKeys: String get() = if (isRussian) "Добавьте API-ключ Groq или Gemini в разделе «Настройки»." else "Add a Groq or Gemini API key in Settings first."
    val errEmptySpeech: String get() = if (isRussian) "Не удалось распознать речь. Попробуйте записать чуть громче или чётче." else "No speech detected. Try speaking closer to the microphone."
    val errEmptyAudio: String get() = if (isRussian) "Аудиофайл пустой или не найден." else "Audio file is empty or missing."
    val errGroqLimit: String get() = if (isRussian) "Файл больше 24 МБ — ограничение Groq Whisper API." else "Audio file exceeds the 24 MB Groq Whisper limit."
    val errGeminiLimit: String get() = if (isRussian) "Файл больше 16 МБ для прямой отправки в Gemini. Используйте Groq Whisper." else "File exceeds 16 MB for inline Gemini audio. Use Groq Whisper instead."
    val errEnterGroqKey: String get() = if (isRussian) "Введите API-ключ Groq." else "Enter a Groq API key."
    val errEnterGeminiKey: String get() = if (isRussian) "Введите API-ключ Gemini." else "Enter a Gemini API key."
    val okGroqConnected: String get() = if (isRussian) "Groq подключён · Whisper готов к работе" else "Groq connected · Whisper is ready"
    fun okGeminiConnected(model: String): String =
        if (isRussian) "Gemini подключён · модель $model доступна" else "Gemini connected · $model is available"

    // Enum & Token Labels
    fun appLanguageLabel(lang: AppLanguage): String = when (lang) {
        AppLanguage.AUTO -> if (isRussian) "Авто" else "Auto"
        AppLanguage.ENGLISH -> "English"
        AppLanguage.RUSSIAN -> "Русский"
    }

    fun themeModeLabel(mode: ThemeMode): String = when (mode) {
        ThemeMode.LIGHT -> if (isRussian) "Светлая" else "Light"
        ThemeMode.DARK -> if (isRussian) "Тёмная" else "Dark"
        ThemeMode.SYSTEM -> if (isRussian) "Системная" else "System"
    }

    fun accentName(id: String): String = when (id) {
        "olive" -> if (isRussian) "Оливковый" else "Olive"
        "sage" -> if (isRussian) "Шалфей" else "Sage"
        "slate" -> if (isRussian) "Индиго" else "Indigo"
        "terracotta" -> if (isRussian) "Терракота" else "Terracotta"
        "plum" -> if (isRussian) "Слива" else "Plum"
        "amber" -> if (isRussian) "Янтарь" else "Amber"
        else -> id
    }

    fun engineLabel(engine: TranscriptionEngine): String = when (engine) {
        TranscriptionEngine.GROQ_WHISPER -> "Groq Whisper"
        TranscriptionEngine.GEMINI_AUDIO -> "Gemini Audio"
    }

    fun summaryStyleLabel(style: SummaryStyle): String = when (style) {
        SummaryStyle.BALANCED -> if (isRussian) "Сбалансированный" else "Balanced"
        SummaryStyle.BRIEF -> if (isRussian) "Краткий" else "Brief"
        SummaryStyle.DETAILED -> if (isRussian) "Подробный" else "Detailed"
        SummaryStyle.LECTURE -> if (isRussian) "Лекция / Учёба" else "Study / Lecture"
        SummaryStyle.MEETING -> if (isRussian) "Встреча / План" else "Meeting Notes"
    }

    fun summaryStyleInstruction(style: SummaryStyle): String = when (style) {
        SummaryStyle.BALANCED -> "Provide a clear 2-3 sentence executive summary, 3-6 key takeaways, and concrete action items if mentioned."
        SummaryStyle.BRIEF -> "Keep it ultra-concise: 1-2 sentence summary, top 3 key takeaways, and only essential action items."
        SummaryStyle.DETAILED -> "Provide a thorough summary preserving facts, numbers, dates, arguments, and all action items."
        SummaryStyle.LECTURE -> "Create study notes: core definitions, main concepts, conclusions, and review questions or follow-ups."
        SummaryStyle.MEETING -> "Create meeting minutes: main objective, decisions made, agreements, and clear action items."
    }

    fun categoryDisplay(canonicalId: String): String = when (normalizeCategory(canonicalId)) {
        "all" -> if (isRussian) "Все" else "All"
        "meetings" -> if (isRussian) "Встречи" else "Meetings"
        "ideas" -> if (isRussian) "Идеи" else "Ideas"
        "lectures" -> if (isRussian) "Лекции" else "Lectures"
        "tasks" -> if (isRussian) "Задачи" else "Tasks"
        "favorites" -> if (isRussian) "Избранное" else "Favorites"
        else -> if (isRussian) "Общее" else "General"
    }

    companion object {
        val FILTER_CATEGORY_IDS = listOf("all", "meetings", "ideas", "lectures", "tasks", "general", "favorites")
        val NOTE_CATEGORY_IDS = listOf("meetings", "ideas", "lectures", "tasks", "general")

        fun normalizeCategory(raw: String): String {
            return when (raw.trim().lowercase(Locale.US)) {
                "all", "все" -> "all"
                "meetings", "встречи", "meeting" -> "meetings"
                "ideas", "идеи", "idea" -> "ideas"
                "lectures", "лекции", "lecture", "study" -> "lectures"
                "tasks", "задачи", "task" -> "tasks"
                "favorites", "избранное" -> "favorites"
                else -> "general"
            }
        }

        fun resolve(appLanguage: AppLanguage): AppStrings {
            val useRu = when (appLanguage) {
                AppLanguage.RUSSIAN -> true
                AppLanguage.ENGLISH -> false
                AppLanguage.AUTO -> Locale.getDefault().language.equals("ru", ignoreCase = true)
            }
            return AppStrings(useRu)
        }
    }
}
