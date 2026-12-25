package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.data.ai.AiProvider
import com.example.data.ai.AiResult
import com.example.data.ai.GeminiService
import com.example.ui.NotesPipelineConfig
import com.example.ui.NotesSourceMode
import com.example.ui.YoutubeNotesJobBus
import com.example.util.NotesCover
import com.example.util.NotesHistoryItem
import com.example.util.NotesParser
import com.example.util.NotesStore
import com.example.util.PdfExtraEngine
import com.example.util.TranscriptResult
import com.example.util.YoutubeTranscriptHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.ceil
import kotlin.math.max

/**
 * Foreground Service that generates YouTube Notes even when the user closes the app.
 * Shows a live elapsed timer + estimated time remaining (ETA) in both the app and
 * notification bar, saves finished notes to NotesStore, and fires a completion notification.
 */
class YoutubeNotesService : Service() {

    companion object {
        const val ACTION_START = "com.example.action.YT_NOTES_START"
        const val ACTION_CANCEL = "com.example.action.YT_NOTES_CANCEL"

        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_VIDEO_ID = "extra_video_id"
        private const val EXTRA_LANGUAGE = "extra_language"
        private const val EXTRA_KIND = "extra_kind"
        private const val EXTRA_QUIZ = "extra_quiz"
        private const val EXTRA_START_SEC = "extra_start_sec"
        private const val EXTRA_END_SEC = "extra_end_sec"
        private const val EXTRA_SHARP = "extra_sharp"
        private const val EXTRA_SOURCE_MODE = "extra_source_mode"
        private const val EXTRA_WRITER_PROVIDER = "extra_writer_provider"
        private const val EXTRA_WRITER_MODEL = "extra_writer_model"
        private const val EXTRA_REVIEWER_PROVIDER = "extra_reviewer_provider"
        private const val EXTRA_REVIEWER_MODEL = "extra_reviewer_model"
        private const val EXTRA_VISUAL_GEMINI = "extra_visual_gemini"
        private const val EXTRA_AUTO_FALLBACK = "extra_auto_fallback"

        private const val CHANNEL_PROGRESS = "yt_notes_progress"
        private const val CHANNEL_DONE = "yt_notes_done"
        private const val NOTIF_ID_PROGRESS = 4401
        private const val NOTIF_ID_RESULT = 4402

        fun start(
            context: Context,
            canonicalUrl: String,
            videoId: String,
            language: String,
            kind: Int,
            quiz: Boolean,
            startSec: Int?,
            endSec: Int?,
            sharp: Boolean,
            pipeline: NotesPipelineConfig
        ) {
            val intent = Intent(context, YoutubeNotesService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_URL, canonicalUrl)
                putExtra(EXTRA_VIDEO_ID, videoId)
                putExtra(EXTRA_LANGUAGE, language)
                putExtra(EXTRA_KIND, kind)
                putExtra(EXTRA_QUIZ, quiz)
                putExtra(EXTRA_START_SEC, startSec ?: -1)
                putExtra(EXTRA_END_SEC, endSec ?: -1)
                putExtra(EXTRA_SHARP, sharp)
                putExtra(EXTRA_SOURCE_MODE, pipeline.sourceMode.name)
                putExtra(EXTRA_WRITER_PROVIDER, pipeline.writerProvider.name)
                putExtra(EXTRA_WRITER_MODEL, pipeline.writerModel)
                putExtra(EXTRA_REVIEWER_PROVIDER, pipeline.reviewerProvider?.name ?: "NONE")
                putExtra(EXTRA_REVIEWER_MODEL, pipeline.reviewerModel)
                putExtra(EXTRA_VISUAL_GEMINI, pipeline.includeVisualGemini)
                putExtra(EXTRA_AUTO_FALLBACK, pipeline.autoFallback)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancelJob(context: Context) {
            val intent = Intent(context, YoutubeNotesService::class.java).apply {
                action = ACTION_CANCEL
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var workJob: Job? = null
    private var timerJob: Job? = null
    private lateinit var gemini: GeminiService
    private lateinit var store: NotesStore
    private lateinit var notifManager: NotificationManager

    @Volatile
    private var estimatedTotalSec: Int = 60

    override fun onCreate() {
        super.onCreate()
        gemini = GeminiService().apply { init(applicationContext) }
        store = NotesStore(applicationContext)
        notifManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createChannels()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelEverything()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val url = intent.getStringExtra(EXTRA_URL).orEmpty()
                val videoId = intent.getStringExtra(EXTRA_VIDEO_ID).orEmpty()
                if (url.isBlank() || videoId.isBlank()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val language = intent.getStringExtra(EXTRA_LANGUAGE) ?: "English"
                val kind = intent.getIntExtra(EXTRA_KIND, 1)
                val quiz = intent.getBooleanExtra(EXTRA_QUIZ, false)
                val startSec = intent.getIntExtra(EXTRA_START_SEC, -1).takeIf { it >= 0 }
                val endSec = intent.getIntExtra(EXTRA_END_SEC, -1).takeIf { it >= 0 }
                val sharp = intent.getBooleanExtra(EXTRA_SHARP, false)
                val sourceMode = runCatching {
                    NotesSourceMode.valueOf(intent.getStringExtra(EXTRA_SOURCE_MODE) ?: NotesSourceMode.AUTO_TRANSCRIPT.name)
                }.getOrDefault(NotesSourceMode.AUTO_TRANSCRIPT)
                val writer = runCatching {
                    AiProvider.valueOf(intent.getStringExtra(EXTRA_WRITER_PROVIDER) ?: AiProvider.GROQ.name)
                }.getOrDefault(AiProvider.GROQ)
                val writerModel = intent.getStringExtra(EXTRA_WRITER_MODEL).orEmpty()
                val revRaw = intent.getStringExtra(EXTRA_REVIEWER_PROVIDER).orEmpty()
                val reviewer = if (revRaw == "NONE" || revRaw.isBlank()) null else {
                    runCatching { AiProvider.valueOf(revRaw) }.getOrNull()
                }
                val reviewerModel = intent.getStringExtra(EXTRA_REVIEWER_MODEL).orEmpty()
                val visualGemini = intent.getBooleanExtra(EXTRA_VISUAL_GEMINI, false)
                val autoFallback = intent.getBooleanExtra(EXTRA_AUTO_FALLBACK, true)

                val pipe = NotesPipelineConfig(
                    sourceMode = sourceMode,
                    writerProvider = writer,
                    writerModel = writerModel,
                    reviewerProvider = reviewer,
                    reviewerModel = reviewerModel,
                    includeVisualGemini = visualGemini,
                    autoFallback = autoFallback
                )

                estimatedTotalSec = initialEstimateSeconds(pipe, kind, quiz, sharp)
                YoutubeNotesJobBus.start(
                    videoTitle = "YouTube lecture",
                    initialStatus = "Background me notes shuru ho rahe hain...",
                    estimatedTotalSec = estimatedTotalSec
                )

                startAsForeground(buildProgressNotification("Preparing YouTube notes...", 0, estimatedTotalSec, 4))
                startTimerTicker()

                workJob?.cancel()
                workJob = serviceScope.launch {
                    try {
                        runNotesPipeline(url, videoId, language, kind, quiz, startSec, endSec, sharp, pipe)
                    } catch (_: CancellationException) {
                        // cancelled by user
                    } catch (e: Throwable) {
                        finishWithError(e.message ?: "Notes nahi ban sake. Dobara try karein.")
                    }
                }
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        timerJob?.cancel()
        workJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ notifications & timer

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val progressChannel = NotificationChannel(
                CHANNEL_PROGRESS,
                "YouTube Notes Progress",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live timer and progress while generating YouTube notes"
                setShowBadge(false)
            }
            val doneChannel = NotificationChannel(
                CHANNEL_DONE,
                "YouTube Notes Ready",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when your YouTube notes are ready or failed"
                enableVibration(true)
            }
            notifManager.createNotificationChannel(progressChannel)
            notifManager.createNotificationChannel(doneChannel)
        }
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this, 101, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelPendingIntent(): PendingIntent {
        val intent = Intent(this, YoutubeNotesService::class.java).apply {
            action = ACTION_CANCEL
        }
        return PendingIntent.getService(
            this, 102, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun startAsForeground(notification: Notification) {
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else 0
        ServiceCompat.startForeground(this, NOTIF_ID_PROGRESS, notification, fgType)
    }

    private fun buildProgressNotification(
        statusText: String,
        elapsedSec: Int,
        etaSec: Int,
        progressPercent: Int
    ): Notification {
        val elapsedStr = YoutubeNotesJobBus.formatDuration(elapsedSec)
        val etaStr = if (etaSec > 0) "~${YoutubeNotesJobBus.formatDuration(etaSec)} left" else "Finishing..."
        return NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("ScanPro AI • Notes ban rahe hain ($elapsedStr)")
            .setContentText("$statusText  •  $etaStr")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$statusText\nElapsed: $elapsedStr  •  ETA: $etaStr"))
            .setProgress(100, progressPercent.coerceIn(2, 99), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPendingIntent())
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPendingIntent())
            .build()
    }

    private fun showResultNotification(title: String, body: String, success: Boolean) {
        val icon = if (success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error
        val notif = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppPendingIntent())
            .build()
        runCatching { notifManager.notify(NOTIF_ID_RESULT, notif) }
    }

    private fun startTimerTicker() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                val snap = YoutubeNotesJobBus.snapshot.value
                if (snap.startedAtMs <= 0L) continue
                val elapsed = ((System.currentTimeMillis() - snap.startedAtMs) / 1000L).toInt().coerceAtLeast(1)
                val dynamicEta = computeEtaSeconds(elapsed, snap.progress, estimatedTotalSec)
                YoutubeNotesJobBus.update {
                    it.copy(elapsedSec = elapsed, etaSec = dynamicEta)
                }
                val pct = (snap.progress * 100f).toInt().coerceIn(2, 98)
                runCatching {
                    notifManager.notify(
                        NOTIF_ID_PROGRESS,
                        buildProgressNotification(snap.statusText, elapsed, dynamicEta, pct)
                    )
                }
            }
        }
    }

    private fun initialEstimateSeconds(
        pipe: NotesPipelineConfig,
        kind: Int,
        quiz: Boolean,
        sharp: Boolean
    ): Int {
        var est = when (pipe.sourceMode) {
            NotesSourceMode.GEMINI_VIDEO -> if (sharp) 180 else 130
            else -> 45
        }
        if (kind == 1) est += 20 // detailed notes
        if (quiz) est += 15
        if (pipe.includeVisualGemini && pipe.sourceMode != NotesSourceMode.GEMINI_VIDEO) est += 55
        if (pipe.reviewerProvider != null) est += 25
        return est
    }

    private fun computeEtaSeconds(elapsedSec: Int, progress: Float, baselineTotalSec: Int): Int {
        val baseLeft = baselineTotalSec - elapsedSec
        val paceLeft = if (progress >= 0.22f && elapsedSec >= 10) {
            ((elapsedSec / progress) - elapsedSec).toInt()
        } else {
            baseLeft
        }
        val blended = if (progress >= 0.22f && elapsedSec >= 10) {
            (paceLeft * 0.65f + max(baseLeft, 10) * 0.35f).toInt()
        } else {
            baseLeft
        }
        return if (blended > 3) blended else 0 // 0 shows "Finishing..."
    }

    private fun setStep(text: String, progress: Float) {
        YoutubeNotesJobBus.update { prev ->
            val p = progress.coerceIn(prev.progress, 0.96f)
            prev.copy(statusText = text, progress = p)
        }
    }

    private fun finishWithError(message: String) {
        timerJob?.cancel()
        YoutubeNotesJobBus.markFailed(message)
        showResultNotification("YouTube Notes fail ho gaye", message.take(180), success = false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cancelEverything() {
        timerJob?.cancel()
        workJob?.cancel()
        YoutubeNotesJobBus.resetToIdle()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ------------------------------------------------------------------ pipeline logic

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

    private fun isTooLong(f: AiResult.Failure): Boolean =
        f.message.contains("input token count", ignoreCase = true) &&
            f.message.contains("exceed", ignoreCase = true)

    private fun isRateLimit(f: AiResult.Failure): Boolean =
        f.code == 429 || f.message.contains("quota", ignoreCase = true) ||
            f.message.contains("rate limit", ignoreCase = true) ||
            f.message.contains("limit khatam", ignoreCase = true)

    private fun friendly(f: AiResult.Failure): String =
        if (isTooLong(f)) {
            "Ye video bahut lambi hai. 'Auto (Transcript → Video)' mode use karein ya 'Only a part of the video' chalu karein."
        } else f.message

    private suspend fun callGeminiVideoWithRetry(
        url: String,
        prompt: String,
        startSec: Int?,
        endSec: Int?,
        lowRes: Boolean,
        label: String,
        progressVal: Float
    ): AiResult {
        var attempt = 0
        val prefix = if (label.isNotEmpty()) "$label: " else ""
        while (true) {
            val r = gemini.generateYoutubeNotesResult(url, prompt, startSec, endSec, lowRes) { i, n ->
                setStep(prefix + "Gemini key $i / $n se video padh raha hoon...", progressVal)
            }
            if (r is AiResult.Failure && attempt < 2 && isRateLimit(r) && !isTooLong(r)) {
                attempt++
                estimatedTotalSec += 70
                setStep(prefix + "Gemini limit puri hai. 70s baad retry ($attempt/2)...", progressVal)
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
        stepLabel: String,
        progressVal: Float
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
                if (p in saved && p != primary) candidates.add(p to null)
            }
        }

        var lastFail: AiResult.Failure = AiResult.Failure("Koi API key configured nahi hai.")
        val savedNow = gemini.getConfiguredProviders().toSet()
        for ((idx, pair) in candidates.withIndex()) {
            val (prov, mdl) = pair
            if (prov !in savedNow) continue
            val shownModel = mdl ?: gemini.getSavedModelFor(prov)
            val tag = if (idx > 0) " [fallback]" else ""
            setStep("$stepLabel: ${prov.displayName} (${shownModel.substringAfterLast('/')})$tag...", progressVal)

            val res = gemini.generateTextWithProviderResult(prov, mdl, prompt) { ki, kn ->
                setStep("$stepLabel: Gemini key $ki/$kn...", progressVal)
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
            if (para.length > maxChars) para.chunked(maxChars).forEach { out.add(it) }
            else {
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

    private suspend fun runNotesPipeline(
        canonical: String,
        id: String,
        language: String,
        kind: Int,
        quiz: Boolean,
        start: Int?,
        end: Int?,
        sharp: Boolean,
        pipe: NotesPipelineConfig
    ) {
        val stepsUsed = ArrayList<String>()
        var videoTitle = ""
        var channel = ""
        var duration: Int? = null
        var finalMarkup: String? = null
        var failureMsg: String? = null

        val tryTranscript = pipe.sourceMode != NotesSourceMode.GEMINI_VIDEO
        var transcriptData: TranscriptResult.Success? = null

        if (tryTranscript) {
            setStep("Step 1: YouTube captions nikaal raha hoon...", 0.10f)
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
                        finishWithError("${tr.reason} Mode ko 'Auto (Transcript → Video)' karein.")
                        return
                    }
                    if (gemini.getGeminiKeyPool().isEmpty()) {
                        finishWithError("${tr.reason} Fallback ke liye Gemini API key add karein.")
                        return
                    }
                    estimatedTotalSec += 95 // Gemini video takes longer than transcript
                    stepsUsed.add("No captions → Gemini Video")
                }
            }
        }

        if (videoTitle.isBlank() || channel.isBlank()) {
            fetchVideoInfo(canonical)?.let { info ->
                if (videoTitle.isBlank()) videoTitle = info.first
                if (channel.isBlank()) channel = info.second
            }
        }
        if (videoTitle.isNotBlank()) {
            YoutubeNotesJobBus.update { it.copy(videoTitle = videoTitle) }
        }

        val tr = transcriptData
        val hasReviewer = pipe.reviewerProvider != null &&
            pipe.reviewerProvider in gemini.getConfiguredProviders()

        if (tr != null) {
            var visualNotes: String? = null
            if (pipe.includeVisualGemini && gemini.getGeminiKeyPool().isNotEmpty()) {
                setStep("Step 2: Gemini se slides/board padh raha hoon...", 0.24f)
                val vr = gemini.generateYoutubeNotesResult(
                    youtubeUrl = canonical,
                    prompt = NotesParser.buildVisualHighlightsPrompt(language),
                    startSec = start,
                    endSec = end,
                    lowRes = true
                ) { i, n ->
                    setStep("Slides (Gemini key $i/$n)...", 0.28f)
                }
                if (vr is AiResult.Success && vr.text.isNotBlank()) {
                    visualNotes = vr.text
                    stepsUsed.add("Slides: Gemini")
                } else {
                    stepsUsed.add("Slides: skipped")
                }
            }

            val chunks = chunkTranscript(tr.text, maxChars = 24000)
            if (chunks.size > 1) estimatedTotalSec += (chunks.size - 1) * 28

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
                    pipe.writerProvider, pipe.writerModel, prompt, pipe.autoFallback,
                    "Notes Writer", if (hasReviewer) 0.55f else 0.72f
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
                    val frac = 0.28f + 0.45f * (ci.toFloat() / chunks.size)
                    val p = NotesParser.buildTranscriptPartPrompt(language, kind, ci + 1, chunks.size, chunks[ci])
                    val (res, used) = callTextAiWithFallback(
                        pipe.writerProvider, pipe.writerModel, p, pipe.autoFallback,
                        "Writer Part ${ci + 1}/${chunks.size}", frac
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
                            pipe.writerProvider, pipe.writerModel, closingPrompt, pipe.autoFallback,
                            "Summary & Key Terms", 0.85f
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
                        "Reviewer & Quiz AI",
                        0.85f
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
            // Gemini Direct Video URL path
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
                    failureMsg = "Video bahut lambi hai. 'Only a part of the video' se chhota hissa chunein."
                    return null
                }
                estimatedTotalSec = max(estimatedTotalSec, parts * (if (sharp) 85 else 65) + 25)
                val sb = StringBuilder()
                for (i in 0 until parts) {
                    val s0 = from + i * segLen
                    val e0: Int? = if (i == parts - 1) (if (lastOpen) null else to) else s0 + segLen
                    val frac = 0.16f + 0.65f * (i.toFloat() / parts)
                    val label = "Part ${i + 1}/$parts"
                    val p = NotesParser.buildPartPrompt(
                        language, kind, i + 1, parts,
                        NotesParser.timeLabel(s0),
                        if (e0 != null) NotesParser.timeLabel(e0) else "the end of the video"
                    )
                    val r = callGeminiVideoWithRetry(canonical, p, s0, e0, lowRes, label, frac)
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
                val closingModel = if (pipe.reviewerProvider != null) pipe.reviewerModel.takeIf { it.isNotBlank() } else pipe.writerModel.takeIf { it.isNotBlank() }
                val closingPrompt = NotesParser.buildClosingPrompt(language, sb.toString(), quiz)
                val (closing, closingUsed) = callTextAiWithFallback(
                    closingProv, closingModel, closingPrompt, allowFallback = true,
                    stepLabel = "Key Terms & Summary", progressVal = 0.88f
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
                setStep("Gemini video dekh kar notes bana raha hai...", 0.35f)
                val prompt = NotesParser.buildPrompt(language, kind, quiz)
                val r = callGeminiVideoWithRetry(canonical, prompt, start, end, lowRes, "", 0.45f)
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
                        "Reviewer & Quiz AI",
                        0.90f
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

        val textOut = finalMarkup
        if (textOut == null) {
            finishWithError(failureMsg ?: "Notes nahi ban sake. Dobara try karein.")
            return
        }

        setStep("Notes save ho rahe hain...", 0.96f)
        val safeTitle = videoTitle.ifBlank { "YouTube lecture" }
        val safeChannel = channel.ifBlank { "YouTube" }
        val cover = NotesCover(safeChannel, safeTitle, safeTitle, canonical, language, NotesParser.todayText())
        val doc = NotesParser.build(cover, textOut)
        if (doc.blocks.size < 2) {
            finishWithError("AI ne sahi format me notes nahi diye. Dobara try karein ya doosra model chunein.")
            return
        }

        val item = NotesHistoryItem(System.currentTimeMillis(), doc.cover, doc.title, doc.markup, System.currentTimeMillis())
        store.save(item)

        val pipeSummary = stepsUsed.joinToString("  →  ")
        timerJob?.cancel()
        YoutubeNotesJobBus.markCompleted(doc, pipeSummary)

        val elapsedStr = YoutubeNotesJobBus.formatDuration(YoutubeNotesJobBus.snapshot.value.elapsedSec)
        showResultNotification(
            title = "YouTube Notes Ready! ($elapsedStr)",
            body = "${NotesParser.plain(doc.title)} — Tap karke PDF, Word ya PPTX download karein.",
            success = true
        )

        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}
