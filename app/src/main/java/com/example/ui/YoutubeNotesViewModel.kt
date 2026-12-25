package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiProvider
import com.example.data.ai.GeminiService
import com.example.service.YoutubeNotesService
import com.example.util.NotesDoc
import com.example.util.NotesExport
import com.example.util.NotesFont
import com.example.util.NotesFormat
import com.example.util.NotesHistoryItem
import com.example.util.NotesPalette
import com.example.util.NotesParser
import com.example.util.NotesStore
import com.example.util.NotesStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class NotesSourceMode(val label: String) {
    AUTO_TRANSCRIPT("Auto (Transcript → Video)"),
    TRANSCRIPT_ONLY("Transcript Only (Low tokens)"),
    GEMINI_VIDEO("Gemini Video Only")
}

data class NotesPipelineConfig(
    val sourceMode: NotesSourceMode = NotesSourceMode.AUTO_TRANSCRIPT,
    val writerProvider: AiProvider = AiProvider.GROQ,
    val writerModel: String = AiProvider.GROQ.defaultModel,
    val reviewerProvider: AiProvider? = null,
    val reviewerModel: String = "",
    val includeVisualGemini: Boolean = false,
    val autoFallback: Boolean = true
)

class YoutubeNotesViewModel(
    app: Application,
    private val gemini: GeminiService
) : AndroidViewModel(app) {

    private val store = NotesStore(app)
    private val prefs = app.getSharedPreferences("yt_notes_prefs", Context.MODE_PRIVATE)

    val jobState: StateFlow<NotesJobSnapshot> = YoutubeNotesJobBus.snapshot

    private val _current = MutableStateFlow<NotesDoc?>(null)
    val current: StateFlow<NotesDoc?> = _current.asStateFlow()

    private val _pipelineInfo = MutableStateFlow("")
    val pipelineInfo: StateFlow<String> = _pipelineInfo.asStateFlow()

    private val _history = MutableStateFlow<List<NotesHistoryItem>>(emptyList())
    val history: StateFlow<List<NotesHistoryItem>> = _history.asStateFlow()

    private val _keys = MutableStateFlow<List<GeminiService.GeminiKeyStatus>>(emptyList())
    val keys: StateFlow<List<GeminiService.GeminiKeyStatus>> = _keys.asStateFlow()

    private val _configuredProviders = MutableStateFlow<List<AiProvider>>(emptyList())
    val configuredProviders: StateFlow<List<AiProvider>> = _configuredProviders.asStateFlow()

    private val _style = MutableStateFlow(loadStyle())
    val style: StateFlow<NotesStyle> = _style.asStateFlow()

    private val _pipeline = MutableStateFlow(loadPipeline())
    val pipeline: StateFlow<NotesPipelineConfig> = _pipeline.asStateFlow()

    init {
        refreshKeys()
        reloadHistory()
        observeBackgroundJob()
    }

    private fun observeBackgroundJob() {
        viewModelScope.launch {
            var lastHandledDocRef: NotesDoc? = null
            YoutubeNotesJobBus.snapshot.collect { snap ->
                when (snap.status) {
                    NotesJobStatus.DONE -> {
                        val completed = snap.completedDoc
                        if (completed != null && completed !== lastHandledDocRef) {
                            lastHandledDocRef = completed
                            _current.value = completed
                            _pipelineInfo.value = snap.pipelineInfo
                            reloadHistory()
                            refreshKeys()
                        }
                    }
                    NotesJobStatus.FAILED -> {
                        refreshKeys()
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun reloadHistory() {
        viewModelScope.launch {
            _history.value = withContext(Dispatchers.IO) { store.list() }
        }
    }

    // ------------------------------------------------------------------ saved choices

    private fun loadStyle(): NotesStyle {
        val font = try {
            NotesFont.valueOf(prefs.getString("font", NotesFont.SANS.name) ?: NotesFont.SANS.name)
        } catch (_: IllegalArgumentException) {
            NotesFont.SANS
        }
        return NotesStyle(
            fontScale = prefs.getFloat("scale", 1f),
            font = font,
            accent = prefs.getInt("accent", NotesPalette.BLUE)
        )
    }

    fun setStyle(style: NotesStyle) {
        _style.value = style
        prefs.edit()
            .putFloat("scale", style.fontScale)
            .putString("font", style.font.name)
            .putInt("accent", style.accent)
            .apply()
    }

    private fun loadPipeline(): NotesPipelineConfig {
        val mode = runCatching {
            NotesSourceMode.valueOf(prefs.getString("pipe_mode", NotesSourceMode.AUTO_TRANSCRIPT.name)!!)
        }.getOrDefault(NotesSourceMode.AUTO_TRANSCRIPT)

        val configured = gemini.getConfiguredProviders()
        val defaultWriter = configured.firstOrNull { it == AiProvider.GROQ }
            ?: configured.firstOrNull { it == AiProvider.DEEPSEEK }
            ?: configured.firstOrNull { it == AiProvider.OPENROUTER }
            ?: configured.firstOrNull()
            ?: AiProvider.GROQ

        val writer = runCatching {
            AiProvider.valueOf(prefs.getString("pipe_writer", defaultWriter.name)!!)
        }.getOrDefault(defaultWriter)

        val writerModel = prefs.getString("pipe_writer_model", "")
            ?.takeIf { it.isNotBlank() } ?: gemini.getSavedModelFor(writer)

        val revRaw = prefs.getString("pipe_reviewer", "NONE").orEmpty()
        val reviewer = if (revRaw == "NONE" || revRaw.isBlank()) null else {
            runCatching { AiProvider.valueOf(revRaw) }.getOrNull()
        }
        val reviewerModel = prefs.getString("pipe_reviewer_model", "").orEmpty()
            .ifBlank { reviewer?.let { gemini.getSavedModelFor(it) }.orEmpty() }

        return NotesPipelineConfig(
            sourceMode = mode,
            writerProvider = writer,
            writerModel = writerModel,
            reviewerProvider = reviewer,
            reviewerModel = reviewerModel,
            includeVisualGemini = prefs.getBoolean("pipe_visual_gemini", false),
            autoFallback = prefs.getBoolean("pipe_auto_fallback", true)
        )
    }

    fun setPipeline(cfg: NotesPipelineConfig) {
        _pipeline.value = cfg
        prefs.edit()
            .putString("pipe_mode", cfg.sourceMode.name)
            .putString("pipe_writer", cfg.writerProvider.name)
            .putString("pipe_writer_model", cfg.writerModel.trim())
            .putString("pipe_reviewer", cfg.reviewerProvider?.name ?: "NONE")
            .putString("pipe_reviewer_model", cfg.reviewerModel.trim())
            .putBoolean("pipe_visual_gemini", cfg.includeVisualGemini)
            .putBoolean("pipe_auto_fallback", cfg.autoFallback)
            .apply()
    }

    fun savedString(key: String, default: String): String = prefs.getString(key, default) ?: default
    fun savedInt(key: String, default: Int): Int = prefs.getInt(key, default)
    fun savedBool(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)

    fun saveChoice(language: String, kind: Int, quiz: Boolean, format: NotesFormat) {
        prefs.edit()
            .putString("language", language)
            .putInt("kind", kind)
            .putBoolean("quiz", quiz)
            .putString("format", format.name)
            .apply()
    }

    // ------------------------------------------------------------------ API keys

    fun refreshKeys() {
        _keys.value = gemini.geminiKeyStatus()
        _configuredProviders.value = gemini.getConfiguredProviders()
    }

    fun getSavedKeyFor(provider: AiProvider): String = gemini.getSavedKeyFor(provider)
    fun getSavedModelFor(provider: AiProvider): String = gemini.getSavedModelFor(provider)

    fun saveProviderCredentials(provider: AiProvider, key: String, model: String): String? {
        val cleanKey = key.trim()
        val cleanModel = model.trim().ifBlank { provider.defaultModel }
        if (cleanKey.isNotEmpty() && (cleanKey.length < 15 || cleanKey.contains(" "))) {
            return "Ye ${provider.displayName} API key sahi nahi lag rahi."
        }
        gemini.saveKeyFor(provider, cleanKey)
        gemini.saveModelFor(provider, cleanModel)
        refreshKeys()
        return null
    }

    fun addKey(raw: String): String? {
        val key = raw.trim()
        if (key.length < 20 || key.contains(" ")) {
            return "Ye Gemini API key jaisi nahi lag rahi. Poori key copy karke paste karein."
        }
        val pool = gemini.getGeminiKeyPool()
        if (pool.contains(key)) return "Ye key pehle se saved hai."
        if (pool.size >= GeminiService.MAX_GEMINI_KEYS) {
            return "Zyada se zyada ${GeminiService.MAX_GEMINI_KEYS} keys save ho sakti hain."
        }
        gemini.saveGeminiKeyPool(pool + key)
        refreshKeys()
        return null
    }

    fun removeKey(index: Int) {
        val pool = gemini.getGeminiKeyPool().toMutableList()
        if (index in pool.indices) {
            pool.removeAt(index)
            gemini.saveGeminiKeyPool(pool)
            refreshKeys()
        }
    }

    // ------------------------------------------------------------------ start / cancel background job

    fun generate(
        url: String,
        language: String,
        kind: Int,
        quiz: Boolean,
        startText: String,
        endText: String,
        sharp: Boolean
    ) {
        if (jobState.value.status == NotesJobStatus.RUNNING) return
        val id = NotesParser.extractVideoId(url)
        if (id == null) {
            YoutubeNotesJobBus.markFailed("Ye YouTube video ka link nahi lag raha. youtube.com ya youtu.be ka poora link paste karein.")
            return
        }
        val pipe = _pipeline.value
        val configured = gemini.getConfiguredProviders()
        if (configured.isEmpty()) {
            YoutubeNotesJobBus.markFailed("Pehle kam az kam ek API key add karein (neeche '4. API Keys' me — Groq, OpenRouter, DeepSeek, Gemini, ChatGPT ya Claude).")
            return
        }
        if (pipe.sourceMode == NotesSourceMode.GEMINI_VIDEO && gemini.getGeminiKeyPool().isEmpty()) {
            YoutubeNotesJobBus.markFailed("'Gemini Video Only' mode ke liye Gemini API key zaroori hai. Ya mode ko 'Auto (Transcript → Video)' rakhein.")
            return
        }

        val start = if (startText.isBlank()) null else NotesParser.parseTimeToSeconds(startText)
        val end = if (endText.isBlank()) null else NotesParser.parseTimeToSeconds(endText)
        if ((startText.isNotBlank() && start == null) || (endText.isNotBlank() && end == null)) {
            YoutubeNotesJobBus.markFailed("Time sahi likhein, jaise 5:30 ya 1:02:00.")
            return
        }
        if (start != null && end != null && end <= start) {
            YoutubeNotesJobBus.markFailed("End time, start time se bada hona chahiye.")
            return
        }

        YoutubeNotesService.start(
            context = getApplication(),
            canonicalUrl = NotesParser.canonicalUrl(id),
            videoId = id,
            language = language,
            kind = kind,
            quiz = quiz,
            startSec = start,
            endSec = end,
            sharp = sharp,
            pipeline = pipe
        )
    }

    fun cancel() {
        YoutubeNotesService.cancelJob(getApplication())
    }

    fun clearError() {
        YoutubeNotesJobBus.clearError()
    }

    fun open(item: NotesHistoryItem) {
        _current.value = NotesParser.build(item.cover, item.markup)
        _pipelineInfo.value = "Loaded from history"
        YoutubeNotesJobBus.clearError()
    }

    fun deleteHistory(item: NotesHistoryItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.delete(item.id) }
            _history.value = withContext(Dispatchers.IO) { store.list() }
        }
    }

    suspend fun exportFile(format: NotesFormat): File = withContext(Dispatchers.IO) {
        val doc = _current.value ?: throw IllegalStateException("Notes are not ready yet.")
        NotesExport.build(getApplication(), doc, _style.value, format)
    }
}
