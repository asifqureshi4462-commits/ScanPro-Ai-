package com.example.util

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** Keeps unsaved editor text in a private draft file. The original document is never touched. */
class DraftHandle(private val file: File) {
    var baseline: String? = null

    fun read(originalPath: String): String? = runCatching {
        val original = File(originalPath)
        if (file.exists() && (!original.exists() || file.lastModified() >= original.lastModified())) file.readText() else null
    }.getOrNull()

    @Synchronized
    fun store(text: String) {
        val base = baseline ?: return
        runCatching {
            if (text == base) {
                file.delete()
            } else {
                file.parentFile?.mkdirs()
                file.writeText(text)
            }
        }
    }

    fun markSaved(text: String) {
        baseline = text
        runCatching { file.delete() }
    }
}

/** True when the editor can only load part of this file, so saving would cut off the rest. */
fun isTooLargeToEdit(path: String, limit: Int): Boolean {
    val file = File(path)
    if (!file.exists() || file.extension.lowercase() in setOf("docx", "pdf") || file.length() <= limit) return false
    return file.readText().length > limit
}

@Composable
fun rememberDraftAutoSave(
    docKey: String,
    originalPath: String,
    text: String,
    ready: Boolean,
    onRestore: (String) -> Unit
): DraftHandle {
    val context = LocalContext.current
    val handle = remember(docKey) {
        DraftHandle(File(File(context.filesDir, "drafts"), "${docKey.hashCode()}.txt"))
    }
    val latest = rememberUpdatedState(text)

    LaunchedEffect(handle, ready) {
        if (ready && handle.baseline == null) {
            val current = latest.value
            val draft = withContext(Dispatchers.IO) { handle.read(originalPath) }
            handle.baseline = current
            if (draft != null && draft != current) {
                onRestore(draft)
                Toast.makeText(context, "Unsaved draft restored. Tap Save to keep it.", Toast.LENGTH_LONG).show()
            }
        }
    }
    LaunchedEffect(handle, text) {
        delay(1500)
        withContext(Dispatchers.IO) { handle.store(text) }
    }
    DisposableEffect(handle) {
        onDispose { handle.store(latest.value) }
    }
    return handle
}
