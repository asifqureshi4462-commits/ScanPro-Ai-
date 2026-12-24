package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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

    private val _history = MutableStateFlow<List<NotesHistoryItem>>(emptyList())
    val history: StateFlow<List<NotesHistoryItem>> = _history.asStateFlow()

    private val _keys = MutableStateFlow<List<GeminiService.GeminiKeyStatus>>(emptyList())
    val keys: StateFlow<List<GeminiService.GeminiKeyStatus>> = _keys.asStateFlow()

    private val _style = MutableStateFlow(loadStyle())
    val style: StateFlow<NotesStyle> = _style.asStateFlow()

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
        } catch (e: IllegalArgumentException) {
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

    // ------------------------------------------------------------------ Gemini keys

    fun refreshKeys() {
        _keys.value = gemini.geminiKeyStatus()
    }

    /** Returns an error text, or null when the key was saved. */
    fun addKey(raw: String): String? {
        val key = raw.trim()
        if (key.length < 20 || key.contains(" ")) return "Ye Gemini API key jaisi nahi lag rahi. Poori key copy karke paste karein."
        val pool = gemini.getGeminiKeyPool()
        if (pool.contains(key)) return "Ye key pehle se saved hai."
        if (pool.size >= GeminiService.MAX_GEMINI_KEYS) return "Zyada se zyada ${GeminiService.MAX_GEMINI_KEYS} keys save ho sakti hain."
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

    // ------------------------------------------------------------------ generate

    private suspend fun fetchVideoInfo(canonical: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        try {
            val u = "https://www.youtube.com/oembed?format=json&url=" + URLEncoder.encode(canonical, "UTF-8")
            val o = JSONObject(PdfExtraEngine.fetchUrlText(u))
            val title = o.optString("title").trim()
            val channel = o.optString("author_name").trim()
            if (title.isEmpty() && channel.isEmpty()) null else Pair(title, channel)
        } catch (e: Exception) {
            null
        }
    }

    private fun isTooLong(f: AiResult.Failure): Boolean =
        f.message.contains("input token count", ignoreCase = true) && f.message.contains("exceed", ignoreCase = true)

    private fun isRateLimit(f: AiResult.Failure): Boolean =
        f.code == 429 || f.message.contains("quota", ignoreCase = true) ||
            f.message.contains("rate limit", ignoreCase = true) || f.message.contains("limit khatam", ignoreCase = true)

    private fun friendly(f: AiResult.Failure): String =
        if (isTooLong(f)) {
            "Ye video itni lambi hai ke ek hissa bhi Gemini ki limit se bada ho gaya. " +
                "'Only a part of the video' chalu karke chhota hissa (From / To) chunein, ya 'Sharper picture' band rakhein."
        } else {
            f.message
        }

    /** Total length of the video in seconds, read from the public watch page (no API key needed). */
    private suspend fun fetchDurationSeconds(videoId: String): Int? = withContext(Dispatchers.IO) {
        try {
            val html = PdfExtraEngine.fetchUrlText(
                "https://www.youtube.com/watch?v=$videoId",
                mapOf("Cookie" to "CONSENT=YES+1; SOCS=CAI", "Accept-Language" to "en-US,en;q=0.9")
            )
            val m = Regex("\"lengthSeconds\":\"(\\d+)\"").find(html)
            m?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
        } catch (e: Exception) {
            null
        }
    }

    /** Calls Gemini; when every key hits its per-minute limit it waits and tries again (twice). */
    private suspend fun callWithRetry(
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
                _phase.value = NotesPhase.Working(prefix + "Gemini key $i / $n se notes ban rahe hain...")
            }
            if (r is AiResult.Failure && attempt < 2 && isRateLimit(r) && !isTooLong(r)) {
                attempt++
                _phase.value = NotesPhase.Working(prefix + "Gemini ki limit puri hai. 70 second ruk kar dobara try ho raha hai ($attempt/2)...")
                delay(70_000L)
                continue
            }
            return r
        }
    }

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
        if (gemini.getGeminiKeyPool().isEmpty()) {
            _phase.value = NotesPhase.Failed("Pehle kam az kam ek Gemini API key add karein (neeche 'Gemini API keys' me).")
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
            _phase.value = NotesPhase.Working("Video ki jaankari le raha hoon...")
            val info = fetchVideoInfo(canonical)
            val duration = fetchDurationSeconds(id)

            val lowRes = !sharp
            // A slice must stay small enough for Gemini's input limit and the free per-minute limit.
            val segLen = if (sharp) 720 else 1800
            val tokensPerSecond = if (sharp) 290 else 98
            val rangeStart = start ?: 0
            val rangeEnd: Int? = end ?: duration
            val total: Int? = rangeEnd?.let { it - rangeStart }
            var failure: String? = null

            suspend fun runSegments(from: Int, to: Int, lastOpen: Boolean): String? {
                val parts = Math.ceil((to - from).toDouble() / segLen).toInt().coerceAtLeast(1)
                if (parts > 14) {
                    failure = "Video bahut lambi hai (lagbhag ${(to - from) / 3600 + 1} ghante). 'Only a part of the video' se hissa chunein."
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
                        NotesParser.timeLabel(s0), if (e0 != null) NotesParser.timeLabel(e0) else "the end of the video"
                    )
                    val r = callWithRetry(canonical, p, s0, e0, lowRes, label)
                    when (r) {
                        is AiResult.Failure -> {
                            failure = friendly(r)
                            return null
                        }
                        is AiResult.Success -> {
                            val cleaned = r.text.lines().filter { line ->
                                val u = line.trim().uppercase()
                                i == 0 || !(u.startsWith("TOPIC:") || u.startsWith("TITLE:"))
                            }.joinToString("\n")
                            sb.append(cleaned.trim()).append("\n\n")
                        }
                    }
                }
                _phase.value = NotesPhase.Working("Key terms aur summary ban rahi hai...")
                val closing = gemini.generateGeminiTextResult(NotesParser.buildClosingPrompt(language, sb.toString(), quiz))
                if (closing is AiResult.Success) sb.append(closing.text.trim()).append("\n")
                return sb.toString()
            }

            var text: String? = null
            if (total != null && total > segLen) {
                text = runSegments(rangeStart, rangeEnd ?: (rangeStart + total), lastOpen = false)
            } else {
                _phase.value = NotesPhase.Working("Gemini video dekh kar notes bana raha hai. Isme 1 se 5 minute lag sakte hain...")
                val prompt = NotesParser.buildPrompt(language, kind, quiz)
                val r = callWithRetry(canonical, prompt, start, end, lowRes, "")
                when (r) {
                    is AiResult.Success -> text = r.text
                    is AiResult.Failure -> {
                        val n = Regex("input token count[^0-9]*(\\d+)", RegexOption.IGNORE_CASE).find(r.message)
                            ?.groupValues?.get(1)?.toIntOrNull()
                        if (isTooLong(r) && total == null && n != null) {
                            // duration was unknown: work it out from the token count in the error
                            val estSeconds = rangeStart + Math.ceil(n.toDouble() / tokensPerSecond).toInt()
                            text = runSegments(rangeStart, estSeconds, lastOpen = true)
                        } else {
                            failure = friendly(r)
                        }
                    }
                }
            }

            val finalText = text
            if (finalText == null) {
                _phase.value = NotesPhase.Failed(failure ?: "Notes nahi ban sake. Dobara try karein.")
            } else {
                val videoTitle = info?.first?.takeIf { it.isNotBlank() } ?: "YouTube lecture"
                val channel = info?.second?.takeIf { it.isNotBlank() } ?: "YouTube"
                val cover = NotesCover(channel, videoTitle, videoTitle, canonical, language, NotesParser.todayText())
                val doc = NotesParser.build(cover, finalText)
                if (doc.blocks.size < 2) {
                    _phase.value = NotesPhase.Failed("Gemini ne sahi notes nahi diye. Dobara try karein.")
                } else {
                    _current.value = doc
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
