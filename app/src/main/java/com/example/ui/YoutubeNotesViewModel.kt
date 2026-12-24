package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiProvider
import com.example.data.ai.AiResult
import com.example.data.ai.GeminiService
import com.example.util.NotesCover
import com.example.util.NotesDoc
import com.example.util.NotesExport
import com.example.util.NotesFont
import com.example.util.NotesFormat
import com.example.util.NotesHistoryItem
import com.example.util.NotesPalette
import com.example.util.NotesParser
import com.example.util.NotesStore
import com.example.util.NotesStyle
import com.example.util.PdfExtraEngine
import com.example.util.TranscriptResult
import com.example.util.YoutubeTranscriptHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import kotlin.math.ceil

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

sealed interface NotesPhase {
    object Idle : NotesPhase
    data class Working(val text: String) : NotesPhase
    data class Failed(val message: String) : NotesPhase
}

class YoutubeNotesViewModel(
    app: Application,
    private val gemini: GeminiService
) : AndroidViewModel(app) {

    private val store = NotesStore(app)
    private val prefs = app.getSharedPreferences("yt_notes_prefs", Context.MODE_PRIVATE)

    private val _phase = MutableStateFlow<NotesPhase>(NotesPhase.Idle)
    val phase: StateFlow<NotesPhase> = _phase.asStateFlow()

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

    private var job: Job? = null

    init {
        refreshKeys()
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

    // ------------------------------------------------------------------ helpers

    private suspend fun fetchVideoInfo(canonical: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        try {
            val u = "https://www.youtube.com/oembed?format=json&url=" + URLEncoder.encode(canonical, "UTF-8")
            val o = JSONObject(PdfExtraEngine.fetchUrlText(u))
            val title = o.optString("title").trim()
            val channel = o.optString("author_name").trim()
            if (title.isEmpty() && channel.isEmpty()) null else Pair(title, channel)
        } catch (_: Exception) {
            null
        }
    }

    private fun isTooLong(f: AiResult.Failure): Boolean =
        f.message.contains("input token count", ignoreCase = true) &&
            f.message.contains("exceed", ignoreCase = true)

    private fun isRateLimit(f: AiResult.Failure): Boolean =
        f.code == 429 || f.message.contains("quota", ignoreCase = true) ||
            f.message.contains("rate limit", ignoreCase = true) ||
            f.message.contains("limit khatam", ignoreCase = true)

    private fun friendly(f: AiResult.Failure): String =
        if (isTooLong(f)) {
            "Ye video itni lambi hai ke ek hissa bhi Gemini ki limit se bada ho gaya. " +
                "'Auto (Transcript → Video)' mode use karein ya 'Only a part of the video' chalu karein."
        } else {
            f.message
        }

    private suspend fun fetchDurationSeconds(videoId: String): Int? = withContext(Dispatchers.IO) {
        try {
            val html = PdfExtraEngine.fetchUrlText(
                "https://www.youtube.com/watch?v=$videoId",
                mapOf("Cookie" to "CONSENT=YES+1; SOCS=CAI", "Accept-Language" to "en-US,en;q=0.9")
            )
            val m = Regex("\"lengthSeconds\":\"(\\d+)\"").find(html)
            m?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun callGeminiVideoWithRetry(
        url: String,
        prompt: String,
        startSec: Int?,
        endSec: Int?,
        lowRes: Boolean,
        label: String
    ): AiResult {
        var attempt = 0
        val prefix = if (label.isNotEmpty()) "$label: " else ""
        while (true) {
            val r = gemini.generateYoutubeNotesResult(url, prompt, startSec, endSec, lowRes) { i, n ->
                _phase.value = NotesPhase.Working(prefix + "Gemini key $i / $n se video padh raha hoon...")
            }
            if (r is AiResult.Failure && attempt < 2 && isRateLimit(r) && !isTooLong(r)) {
                attempt++
                _phase.value = NotesPhase.Working(prefix + "Gemini limit puri hai. 70 second ruk kar retry ($attempt/2)...")
                delay(70_000L)
                continue
            }
            return r
        }
    }

    private suspend fun callTextAiWithFallback(
        primary: AiProvider,
        primaryModel: String?,
        prompt: String,
        allowFallback: Boolean,
        stepLabel: String
    ): Pair<AiResult, String> {
        val candidates = ArrayList<Pair<AiProvider, String?>>()
        candidates.add(primary to primaryModel?.takeIf { it.isNotBlank() })
        if (allowFallback) {
            val priority = listOf(
                AiProvider.GROQ,
                AiProvider.OPENROUTER,
                AiProvider.DEEPSEEK,
                AiProvider.GEMINI,
                AiProvider.OPENAI,
                AiProvider.CLAUDE
            )
            val saved = gemini.getConfiguredProviders().toSet()
            priority.forEach { p ->
                if (p in saved && p != primary) {
                    candidates.add(p to null)
                }
            }
        }

        var lastFail: AiResult.Failure = AiResult.Failure("Koi API key configured nahi hai.")
        val savedNow = gemini.getConfiguredProviders().toSet()
        for ((idx, pair) in candidates.withIndex()) {
            val (prov, mdl) = pair
            if (prov !in savedNow) continue
            val shownModel = mdl ?: gemini.getSavedModelFor(prov)
            val isFallback = idx > 0

            _phase.value = NotesPhase.Working(
                "$stepLabel: ${prov.displayName} (${shownModel.substringAfterLast('/')})" +
                    (if (isFallback) " [fallback]" else "") + " se chal raha hai..."
            )
            val res = gemini.generateTextWithProviderResult(prov, mdl, prompt) { ki, kn ->
                _phase.value = NotesPhase.Working("$stepLabel: Gemini key $ki/$kn se chal raha hai...")
            }
            if (res is AiResult.Success) {
                return res to "${prov.displayName} (${shownModel.substringAfterLast('/')})"
            } else if (res is AiResult.Failure) {
                lastFail = res
                if (!allowFallback) return res to prov.displayName
            }
        }
        return lastFail to primary.displayName
    }

    private fun chunkTranscript(text: String, maxChars: Int = 24000): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (para in text.split("\n\n")) {
            if (cur.isNotEmpty() && cur.length + para.length + 2 > maxChars) {
                out.add(cur.toString())
                cur.setLength(0)
            }
            if (para.length > maxChars) {
                para.chunked(maxChars).forEach { out.add(it) }
            } else {
                if (cur.isNotEmpty()) cur.append("\n\n")
                cur.append(para)
            }
        }
        if (cur.isNotBlank()) out.add(cur.toString())
        return out
    }

    private fun stripDuplicateHeaderLines(text: String): String =
        text.lines().filter { line ->
            val u = line.trim().uppercase()
            !(u.startsWith("TOPIC:") || u.startsWith("TITLE:"))
        }.joinToString("\n")

    // ------------------------------------------------------------------ generate

    fun generate(
        url: String,
        language: String,
        kind: Int,
        quiz: Boolean,
        startText: String,
        endText: String,
        sharp: Boolean
    ) {
        if (job?.isActive == true) return
        val id = NotesParser.extractVideoId(url)
        if (id == null) {
            _phase.value = NotesPhase.Failed("Ye YouTube video ka link nahi lag raha. youtube.com ya youtu.be ka poora link paste karein.")
            return
        }
        val pipe = _pipeline.value
        val configured = gemini.getConfiguredProviders()
        if (configured.isEmpty()) {
            _phase.value = NotesPhase.Failed("Pehle kam az kam ek API key add karein (neeche '3. API keys' me — Groq, OpenRouter, DeepSeek, Gemini, ChatGPT ya Claude).")
            return
        }
        if (pipe.sourceMode == NotesSourceMode.GEMINI_VIDEO && gemini.getGeminiKeyPool().isEmpty()) {
            _phase.value = NotesPhase.Failed("'Gemini Video Only' mode ke liye Gemini API key zaroori hai. Ya mode ko 'Auto (Transcript → Video)' rakhein.")
            return
        }

        val start = if (startText.isBlank()) null else NotesParser.parseTimeToSeconds(startText)
        val end = if (endText.isBlank()) null else NotesParser.parseTimeToSeconds(endText)
        if ((startText.isNotBlank() && start == null) || (endText.isNotBlank() && end == null)) {
            _phase.value = NotesPhase.Failed("Time sahi likhein, jaise 5:30 ya 1:02:00.")
            return
        }
        if (start != null && end != null && end <= start) {
            _phase.value = NotesPhase.Failed("End time, start time se bada hona chahiye.")
            return
        }

        val canonical = NotesParser.canonicalUrl(id)
        job = viewModelScope.launch {
            _pipelineInfo.value = ""
            val stepsUsed = ArrayList<String>()
            var videoTitle = ""
            var channel = ""
            var duration: Int? = null
            var finalMarkup: String? = null
            var failureMsg: String? = null

            val tryTranscript = pipe.sourceMode != NotesSourceMode.GEMINI_VIDEO
            var transcriptData: TranscriptResult.Success? = null

            if (tryTranscript) {
                _phase.value = NotesPhase.Working("Step 1: YouTube captions / transcript nikaal raha hoon (free)...")
                when (val tr = YoutubeTranscriptHelper.fetchTranscript(id, language, start, end)) {
                    is TranscriptResult.Success -> {
                        transcriptData = tr
                        videoTitle = tr.meta.title
                        channel = tr.meta.channel
                        duration = tr.meta.durationSeconds
                        stepsUsed.add("Transcript (${tr.languageCode}${if (tr.isAutoGenerated) " auto" else ""})")
                    }
                    is TranscriptResult.Unavailable -> {
                        videoTitle = tr.meta.title
                        channel = tr.meta.channel
                        duration = tr.meta.durationSeconds
                        if (pipe.sourceMode == NotesSourceMode.TRANSCRIPT_ONLY) {
                            _phase.value = NotesPhase.Failed(
                                "${tr.reason}\n\nTip: Mode ko 'Auto (Transcript → Video)' ya 'Gemini Video Only' karein."
                            )
                            return@launch
                        }
                        if (gemini.getGeminiKeyPool().isEmpty()) {
                            _phase.value = NotesPhase.Failed(
                                "${tr.reason}\n\nIs video par fallback ke liye ek Gemini API key add karein."
                            )
                            return@launch
                        }
                        stepsUsed.add("No captions → Gemini Video")
                    }
                }
            }

            if (videoTitle.isBlank() || channel.isBlank()) {
                val info = fetchVideoInfo(canonical)
                if (info != null) {
                    if (videoTitle.isBlank()) videoTitle = info.first
                    if (channel.isBlank()) channel = info.second
                }
            }

            val tr = transcriptData
            val hasReviewer = pipe.reviewerProvider != null &&
                pipe.reviewerProvider in gemini.getConfiguredProviders()

            if (tr != null) {
                // -------------------- PATH A: Multi-AI Transcript Pipeline --------------------
                var visualNotes: String? = null
                if (pipe.includeVisualGemini && gemini.getGeminiKeyPool().isNotEmpty()) {
                    _phase.value = NotesPhase.Working("Step 2: Gemini se slides / board points nikaal raha hoon...")
                    val vr = gemini.generateYoutubeNotesResult(
                        youtubeUrl = canonical,
                        prompt = NotesParser.buildVisualHighlightsPrompt(language),
                        startSec = start,
                        endSec = end,
                        lowRes = true
                    ) { i, n ->
                        _phase.value = NotesPhase.Working("Slides (Gemini key $i/$n)...")
                    }
                    if (vr is AiResult.Success && vr.text.isNotBlank()) {
                        visualNotes = vr.text
                        stepsUsed.add("Slides: Gemini")
                    } else {
                        stepsUsed.add("Slides: skipped")
                    }
                }

                val chunks = chunkTranscript(tr.text, maxChars = 24000)
                val draftResult: String? = if (chunks.size == 1) {
                    val prompt = NotesParser.buildTranscriptPrompt(
                        language = language,
                        kind = kind,
                        withQuiz = quiz && !hasReviewer,
                        transcript = chunks[0],
                        visualHighlights = visualNotes,
                        includeClosing = !hasReviewer
                    )
                    val (res, used) = callTextAiWithFallback(
                        pipe.writerProvider, pipe.writerModel, prompt, pipe.autoFallback, "Notes Writer"
                    )
                    when (res) {
                        is AiResult.Success -> {
                            stepsUsed.add("Writer: $used")
                            res.text
                        }
                        is AiResult.Failure -> {
                            failureMsg = res.message
                            null
                        }
                    }
                } else {
                    val sb = StringBuilder()
                    var okAll = true
                    var lastWriterUsed = ""
                    for (ci in chunks.indices) {
                        val p = NotesParser.buildTranscriptPartPrompt(language, kind, ci + 1, chunks.size, chunks[ci])
                        val (res, used) = callTextAiWithFallback(
                            pipe.writerProvider, pipe.writerModel, p, pipe.autoFallback,
                            "Writer Part ${ci + 1}/${chunks.size}"
                        )
                        when (res) {
                            is AiResult.Success -> {
                                lastWriterUsed = used
                                val partText = if (ci == 0) res.text else stripDuplicateHeaderLines(res.text)
                                sb.append(partText.trim()).append("\n\n")
                            }
                            is AiResult.Failure -> {
                                failureMsg = res.message
                                okAll = false
                                break
                            }
                        }
                    }
                    if (!okAll) null else {
                        stepsUsed.add("Writer (${chunks.size} parts): $lastWriterUsed")
                        if (!hasReviewer) {
                            val closingPrompt = NotesParser.buildClosingPrompt(language, sb.toString(), quiz)
                            val (cr, _) = callTextAiWithFallback(
                                pipe.writerProvider, pipe.writerModel, closingPrompt, pipe.autoFallback, "Summary & Key Terms"
                            )
                            if (cr is AiResult.Success) sb.append(cr.text.trim()).append("\n")
                        }
                        sb.toString()
                    }
                }

                if (draftResult != null) {
                    if (hasReviewer && pipe.reviewerProvider != null) {
                        val polishPrompt = NotesParser.buildPolishAndQuizPrompt(language, draftResult, quiz)
                        val (revRes, revUsed) = callTextAiWithFallback(
                            pipe.reviewerProvider,
                            pipe.reviewerModel.takeIf { it.isNotBlank() },
                            polishPrompt,
                            pipe.autoFallback,
                            "Reviewer & Quiz AI"
                        )
                        if (revRes is AiResult.Success && NotesParser.parse(revRes.text).blocks.size >= 2) {
                            stepsUsed.add("Reviewer: $revUsed")
                            finalMarkup = revRes.text
                        } else {
                            stepsUsed.add("Reviewer skipped → draft kept")
                            finalMarkup = draftResult
                        }
                    } else {
                        finalMarkup = draftResult
                    }
                }
            } else {
                // -------------------- PATH B: Gemini Direct Video URL --------------------
                if (duration == null) duration = fetchDurationSeconds(id)
                val lowRes = !sharp
                val segLen = if (sharp) 720 else 1800
                val tokensPerSecond = if (sharp) 290 else 98
                val rangeStart = start ?: 0
                val rangeEnd: Int? = end ?: duration
                val total: Int? = rangeEnd?.let { it - rangeStart }

                suspend fun runSegments(from: Int, to: Int, lastOpen: Boolean): String? {
                    val parts = ceil((to - from).toDouble() / segLen).toInt().coerceAtLeast(1)
                    if (parts > 14) {
                        failureMsg = "Video bahut lambi hai (lagbhag ${(to - from) / 3600 + 1} ghante). 'Only a part of the video' se hissa chunein."
                        return null
                    }
                    val sb = StringBuilder()
                    for (i in 0 until parts) {
                        val s0 = from + i * segLen
                        val e0: Int? = if (i == parts - 1) (if (lastOpen) null else to) else s0 + segLen
                        val label = "Part ${i + 1}/$parts"
                        _phase.value = NotesPhase.Working("$label (${NotesParser.timeLabel(s0)} se ${if (e0 != null) NotesParser.timeLabel(e0) else "end"} tak) ban raha hai...")
                        val p = NotesParser.buildPartPrompt(
                            language, kind, i + 1, parts,
                            NotesParser.timeLabel(s0),
                            if (e0 != null) NotesParser.timeLabel(e0) else "the end of the video"
                        )
                        val r = callGeminiVideoWithRetry(canonical, p, s0, e0, lowRes, label)
                        when (r) {
                            is AiResult.Failure -> {
                                failureMsg = friendly(r)
                                return null
                            }
                            is AiResult.Success -> {
                                val cleaned = if (i == 0) r.text else stripDuplicateHeaderLines(r.text)
                                sb.append(cleaned.trim()).append("\n\n")
                            }
                        }
                    }
                    val closingProv = pipe.reviewerProvider ?: pipe.writerProvider
                    val closingModel = if (pipe.reviewerProvider != null) {
                        pipe.reviewerModel.takeIf { it.isNotBlank() }
                    } else {
                        pipe.writerModel.takeIf { it.isNotBlank() }
                    }
                    val closingPrompt = NotesParser.buildClosingPrompt(language, sb.toString(), quiz)
                    val (closing, closingUsed) = callTextAiWithFallback(
                        closingProv, closingModel, closingPrompt, allowFallback = true, stepLabel = "Key Terms & Summary"
                    )
                    if (closing is AiResult.Success) {
                        sb.append(closing.text.trim()).append("\n")
                        stepsUsed.add("Closing: $closingUsed")
                    }
                    return sb.toString()
                }

                var rawVideoNotes: String? = null
                if (total != null && total > segLen) {
                    rawVideoNotes = runSegments(rangeStart, rangeEnd ?: (rangeStart + total), lastOpen = false)
                } else {
                    _phase.value = NotesPhase.Working("Gemini video dekh kar notes bana raha hai. 1 se 5 minute lag sakte hain...")
                    val prompt = NotesParser.buildPrompt(language, kind, quiz)
                    val r = callGeminiVideoWithRetry(canonical, prompt, start, end, lowRes, "")
                    when (r) {
                        is AiResult.Success -> rawVideoNotes = r.text
                        is AiResult.Failure -> {
                            val n = Regex("input token count[^0-9]*(\\d+)", RegexOption.IGNORE_CASE)
                                .find(r.message)?.groupValues?.get(1)?.toIntOrNull()
                            if (isTooLong(r) && total == null && n != null) {
                                val estSeconds = rangeStart + ceil(n.toDouble() / tokensPerSecond).toInt()
                                rawVideoNotes = runSegments(rangeStart, estSeconds, lastOpen = true)
                            } else {
                                failureMsg = friendly(r)
                            }
                        }
                    }
                }
                if (rawVideoNotes != null) {
                    stepsUsed.add("Video: Gemini")
                    if (hasReviewer && pipe.reviewerProvider != null && pipe.reviewerProvider != AiProvider.GEMINI) {
                        val polishPrompt = NotesParser.buildPolishAndQuizPrompt(language, rawVideoNotes, quiz)
                        val (revRes, revUsed) = callTextAiWithFallback(
                            pipe.reviewerProvider,
                            pipe.reviewerModel.takeIf { it.isNotBlank() },
                            polishPrompt,
                            pipe.autoFallback,
                            "Reviewer & Quiz AI"
                        )
                        finalMarkup = if (revRes is AiResult.Success && NotesParser.parse(revRes.text).blocks.size >= 2) {
                            stepsUsed.add("Reviewer: $revUsed")
                            revRes.text
                        } else rawVideoNotes
                    } else {
                        finalMarkup = rawVideoNotes
                    }
                }
            }

            // -------------------- Finalize & Save --------------------
            val textOut = finalMarkup
            if (textOut == null) {
                _phase.value = NotesPhase.Failed(failureMsg ?: "Notes nahi ban sake. Dobara try karein.")
            } else {
                val safeTitle = videoTitle.ifBlank { "YouTube lecture" }
                val safeChannel = channel.ifBlank { "YouTube" }
                val cover = NotesCover(safeChannel, safeTitle, safeTitle, canonical, language, NotesParser.todayText())
                val doc = NotesParser.build(cover, textOut)
                if (doc.blocks.size < 2) {
                    _phase.value = NotesPhase.Failed("AI ne sahi format me notes nahi diye. Dobara try karein ya doosra model chunein.")
                } else {
                    _current.value = doc
                    _pipelineInfo.value = stepsUsed.joinToString("  →  ")
                    _phase.value = NotesPhase.Idle
                    val item = NotesHistoryItem(System.currentTimeMillis(), doc.cover, doc.title, doc.markup, System.currentTimeMillis())
                    withContext(Dispatchers.IO) { store.save(item) }
                    _history.value = withContext(Dispatchers.IO) { store.list() }
                }
            }
            refreshKeys()
        }
    }

    fun cancel() {
        job?.cancel()
        _phase.value = NotesPhase.Idle
    }

    fun clearError() {
        if (_phase.value is NotesPhase.Failed) _phase.value = NotesPhase.Idle
    }

    fun open(item: NotesHistoryItem) {
        _current.value = NotesParser.build(item.cover, item.markup)
        _pipelineInfo.value = "Loaded from history"
        _phase.value = NotesPhase.Idle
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
