package com.example.ui

import com.example.util.NotesDoc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class NotesJobStatus {
    IDLE,
    RUNNING,
    DONE,
    FAILED
}

data class NotesJobSnapshot(
    val status: NotesJobStatus = NotesJobStatus.IDLE,
    val statusText: String = "",
    val videoTitle: String = "",
    val startedAtMs: Long = 0L,
    val elapsedSec: Int = 0,
    val etaSec: Int = 0,
    val progress: Float = 0f,
    val pipelineInfo: String = "",
    val completedDoc: NotesDoc? = null,
    val errorMessage: String? = null
)

/**
 * Process-wide live state holder shared between YoutubeNotesService (background)
 * and YoutubeNotesViewModel (UI), so closing/reopening the app never loses progress.
 */
object YoutubeNotesJobBus {

    private val _snapshot = MutableStateFlow(NotesJobSnapshot())
    val snapshot: StateFlow<NotesJobSnapshot> = _snapshot.asStateFlow()

    fun update(transform: (NotesJobSnapshot) -> NotesJobSnapshot) {
        _snapshot.value = transform(_snapshot.value)
    }

    fun start(videoTitle: String, initialStatus: String, estimatedTotalSec: Int) {
        _snapshot.value = NotesJobSnapshot(
            status = NotesJobStatus.RUNNING,
            statusText = initialStatus,
            videoTitle = videoTitle,
            startedAtMs = System.currentTimeMillis(),
            elapsedSec = 0,
            etaSec = estimatedTotalSec.coerceAtLeast(15),
            progress = 0.04f,
            pipelineInfo = "",
            completedDoc = null,
            errorMessage = null
        )
    }

    fun markCompleted(doc: NotesDoc, pipelineInfo: String) {
        val prev = _snapshot.value
        val totalElapsed = if (prev.startedAtMs > 0L) {
            ((System.currentTimeMillis() - prev.startedAtMs) / 1000L).toInt().coerceAtLeast(1)
        } else prev.elapsedSec
        _snapshot.value = prev.copy(
            status = NotesJobStatus.DONE,
            statusText = "Notes are ready!",
            videoTitle = doc.cover.videoTitle,
            elapsedSec = totalElapsed,
            etaSec = 0,
            progress = 1f,
            pipelineInfo = pipelineInfo,
            completedDoc = doc,
            errorMessage = null
        )
    }

    fun markFailed(message: String) {
        val prev = _snapshot.value
        _snapshot.value = prev.copy(
            status = NotesJobStatus.FAILED,
            statusText = "Could not create notes",
            etaSec = 0,
            errorMessage = message
        )
    }

    fun clearError() {
        val prev = _snapshot.value
        if (prev.status == NotesJobStatus.FAILED) {
            _snapshot.value = prev.copy(status = NotesJobStatus.IDLE, errorMessage = null, statusText = "")
        }
    }

    fun resetToIdle() {
        _snapshot.value = NotesJobSnapshot()
    }

    fun formatDuration(totalSeconds: Int): String {
        val s = totalSeconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", m, sec)
        }
    }
}
